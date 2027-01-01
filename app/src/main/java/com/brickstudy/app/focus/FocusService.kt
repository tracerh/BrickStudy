package com.brickstudy.app.focus

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.brickstudy.app.R
import com.brickstudy.app.audio.MusicPlayer
import com.brickstudy.app.audio.SoundEngine
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 自习期间常驻的前台服务：
 * - 每秒检查倒计时与阶段切换；
 * - Root 模式：pm suspend 冻结非白名单应用 + 前台监控强拉回；
 * - 无 Root 强效守护模式：通过 UsageStats 监测前台 + 全屏悬浮拦截罩拦截分心应用 + 勿扰静音；
 * - 打开白名单应用时，在右上角悬浮显示剩余时间（Root 与无 Root 通用）。
 */
class FocusService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false
    private var overlay: TextView? = null
    private var shieldView: View? = null
    private var shieldTimerView: TextView? = null
    private var shieldReasonView: TextView? = null

    @Volatile private var foreground: String? = null
    @Volatile private var allowedSet: Set<String> = emptySet()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel(this)
        ServiceCompat.startForeground(
            this, NOTIFY_ID, buildNotification("自习进行中"),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        val store = SessionStore(this)
        if (!store.active) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            startSound()
            scope.launch { tickLoop() }
            if (store.rootMode) scope.launch { lockLoop() }
            else scope.launch { nonRootGuardLoop() }
        }
        return START_STICKY
    }

    /** 按设置启动背景音和音乐 */
    private fun startSound() {
        val prefs = Prefs(this)
        val scene = com.brickstudy.app.scene.Scenes.black
        val ambient = prefs.ambient.ifBlank { scene.ambient }
        SoundEngine.setAmbient(ambient, prefs.ambientVolume)
        if (prefs.musicOn) MusicPlayer.play(this, prefs.musicUris, prefs.musicVolume)
    }

    private suspend fun tickLoop() {
        val store = SessionStore(this)
        var lastNotify = 0L
        while (scope.isActive && store.active) {
            FocusController.tick(this)
            if (!store.active) break
            // 专注 ↔ 休息 切换时响一声
            val phase = FocusController.phaseOf(store)
            if (phase.key != store.lastPhase) {
                store.lastPhase = phase.key
                SoundEngine.chime()
            }
            val now = System.currentTimeMillis()
            if (now - lastNotify > 15_000) {
                lastNotify = now
                val text = when {
                    store.paused -> "暂停中，全部剩余 ${fmt(store.remainingMs(now))}"
                    phase.isBreak -> "休息中，${fmt(phase.phaseRemaining)} 后开始第 ${phase.round + 1} 轮"
                    else -> "自习剩余 ${fmt(phase.phaseRemaining)}"
                }
                runCatching {
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFY_ID, buildNotification(text))
                }
            }
            updateOverlay(store)
            delay(1000)
        }
        withContext(Dispatchers.Main) {
            removeOverlay()
            removeShield()
        }
        stopSelf()
    }

    private suspend fun lockLoop() {
        val store = SessionStore(this)
        if (!store.lockApplied) {
            FocusController.setStatus("正在进入黑砖模式……")
            Lockdown.apply(this)
            FocusController.setStatus("")
        } else {
            Lockdown.grantSelf(this)
        }
        val allowed = Lockdown.allowedForeground(this, Prefs(this).whitelist)
        allowedSet = allowed
        val usm = getSystemService(UsageStatsManager::class.java)
        var lastBounce = 0L
        while (scope.isActive && store.active) {
            val fg = currentForeground(usm, allowRootFallback = true)
            if (fg != null) foreground = fg
            val now = System.currentTimeMillis()
            if (fg != null && fg !in allowed && now - lastBounce > 800) {
                lastBounce = now
                bringBackRoot()
            }
            delay(400)
        }
    }

    /**
     * 无 Root 强效守护循环：
     * 1. 若授予勿扰权限，自动开启专注勿扰；
     * 2. 若授予使用情况访问权限，每 450ms 监测前台应用；
     * 3. 切到非白名单应用时，立即弹出全屏黑砖拦截罩，并尝试直接拉回自习界面。
     */
    private suspend fun nonRootGuardLoop() {
        val store = SessionStore(this)
        if (!store.lockApplied) {
            Lockdown.applyNonRootQuiet(this)
        }
        val allowed = Lockdown.allowedForeground(this, Prefs(this).whitelist)
        allowedSet = allowed
        val launchers = Lockdown.launcherPackages(this)
        val usm = getSystemService(UsageStatsManager::class.java)
        var lastBounce = 0L

        while (scope.isActive && store.active) {
            if (DeviceCompat.hasUsageAccess(this)) {
                val fg = currentForeground(usm, allowRootFallback = false)
                if (fg != null) foreground = fg
                if (fg != null && fg !in allowed) {
                    val appLabel = if (fg in launchers) "桌面" else resolveAppLabel(fg)
                    val ph = FocusController.phaseOf(store)
                    val remText = fmt(ph.phaseRemaining)
                    withContext(Dispatchers.Main) {
                        if (Settings.canDrawOverlays(this@FocusService)) {
                            showOrUpdateShield(appLabel, remText)
                        }
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastBounce > 1800) {
                        lastBounce = now
                        runCatching { FocusController.openFocusScreen(this) }
                    }
                } else {
                    withContext(Dispatchers.Main) { removeShield() }
                }
            }
            delay(450)
        }
        withContext(Dispatchers.Main) { removeShield() }
    }

    private fun resolveAppLabel(pkg: String): String = runCatching {
        val ai = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(ai).toString()
    }.getOrDefault("非学习应用")

    private val resumedRegex = Regex("""u\d+\s+([\w.]+)/""")

    /** 取最近 3 秒内最后一个进入前台的应用；Root 模式下拿不到使用情况权限时退回用 dumpsys */
    private fun currentForeground(usm: UsageStatsManager, allowRootFallback: Boolean): String? {
        if (DeviceCompat.hasUsageAccess(this)) {
            val now = System.currentTimeMillis()
            val events = usm.queryEvents(now - 3000, now)
            val e = UsageEvents.Event()
            var last: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) last = e.packageName
            }
            return last ?: foreground
        }
        if (!allowRootFallback) return null
        val out = RootShell.run(
            "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -n 1",
            timeoutSec = 5,
        ).out
        return resumedRegex.find(out)?.groupValues?.get(1)
    }

    private fun bringBackRoot() {
        val cmp = "$packageName/${FocusActivity::class.java.name}"
        RootShell.run(
            "am start -n $cmp -f 0x10020000 2>&1; true",
            timeoutSec = 5,
        )
        foreground = packageName
    }

    // —— 白名单悬浮倒计时（Root 与无 Root 通用） ——
    private suspend fun updateOverlay(store: SessionStore) {
        val fg = foreground
        val ph = FocusController.phaseOf(store)
        val rem = fmt(ph.phaseRemaining)
        val showPill = store.active && fg != null && fg != packageName && fg in allowedSet &&
            shieldView == null && Settings.canDrawOverlays(this)
        val pillText = (if (store.paused) "暂停 " else if (ph.isBreak) "休息 " else "") + rem
        withContext(Dispatchers.Main) {
            shieldTimerView?.text = rem
            if (showPill) {
                if (overlay == null) addOverlay()
                overlay?.text = pillText
            } else {
                removeOverlay()
            }
        }
    }

    private fun addOverlay() {
        val wm = getSystemService(WindowManager::class.java)
        val dp = resources.displayMetrics.density
        val tv = TextView(this).apply {
            setTextColor(0xFFF0B54A.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((10 * dp).toInt(), (4 * dp).toInt(), (10 * dp).toInt(), (4 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(0xCC000000.toInt())
                cornerRadius = 14 * dp
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (12 * dp).toInt()
            y = (36 * dp).toInt()
        }
        runCatching { wm.addView(tv, lp); overlay = tv }
    }

    private fun removeOverlay() {
        overlay?.let { v -> runCatching { getSystemService(WindowManager::class.java).removeView(v) } }
        overlay = null
    }

    // —— 无 Root 全屏防走神拦截罩 ——
    private fun showOrUpdateShield(appLabel: String, remText: String) {
        if (shieldView != null) {
            shieldTimerView?.text = remText
            shieldReasonView?.text = "「$appLabel」不在本次学习白名单中"
            return
        }
        removeOverlay()
        val wm = getSystemService(WindowManager::class.java)
        val dp = resources.displayMetrics.density

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xF5080A0C.toInt())
            setPadding((32 * dp).toInt(), (32 * dp).toInt(), (32 * dp).toInt(), (32 * dp).toInt())
        }

        val badge = TextView(this).apply {
            text = "黑砖自习室 · 无 Root 强效守护"
            setTextColor(0xFFF0B54A.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
        }

        val timerTv = TextView(this).apply {
            text = remText
            setTextColor(0xFFF4F1EC.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 52f)
            typeface = Typeface.SERIF
            gravity = Gravity.CENTER
            setPadding(0, (12 * dp).toInt(), 0, (12 * dp).toInt())
        }

        val reasonTv = TextView(this).apply {
            text = "「$appLabel」不在本次学习白名单中"
            setTextColor(0xE6FFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val hintTv = TextView(this).apply {
            text = "稳住节奏，先完成这一轮专注再处理其他事"
            setTextColor(0x99FFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            gravity = Gravity.CENTER
            setPadding(0, (8 * dp).toInt(), 0, (28 * dp).toInt())
        }

        val backBtn = TextView(this).apply {
            text = "回到自习室"
            setTextColor(0xFF181612.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding((32 * dp).toInt(), (13 * dp).toInt(), (32 * dp).toInt(), (13 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(0xFFF0B54A.toInt())
                cornerRadius = 24 * dp
            }
            setOnClickListener {
                runCatching { FocusController.openFocusScreen(this@FocusService) }
                removeShield()
            }
        }

        container.addView(badge)
        container.addView(timerTv)
        container.addView(reasonTv)
        container.addView(hintTv)
        container.addView(backBtn)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_FULLSCREEN,
            PixelFormat.TRANSLUCENT,
        )
        runCatching {
            wm.addView(container, lp)
            shieldView = container
            shieldTimerView = timerTv
            shieldReasonView = reasonTv
        }
    }

    private fun removeShield() {
        shieldView?.let { v -> runCatching { getSystemService(WindowManager::class.java).removeView(v) } }
        shieldView = null
        shieldTimerView = null
        shieldReasonView = null
    }

    private fun buildNotification(text: String) = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat)
        .setContentTitle("黑砖自习室")
        .setContentText(text)
        .setOngoing(true)
        .setSilent(true)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0, Intent(this, FocusActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        )
        .build()

    override fun onDestroy() {
        scope.cancel()
        SoundEngine.stopAmbient()
        MusicPlayer.stop()
        removeOverlay()
        removeShield()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "focus"
        private const val NOTIFY_ID = 2002

        fun createChannel(ctx: Context) {
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "自习进行中", NotificationManager.IMPORTANCE_LOW)
            )
        }

        fun fmt(ms: Long): String {
            val s = (ms + 999) / 1000
            val h = s / 3600
            val m = (s % 3600) / 60
            val sec = s % 60
            return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
        }
    }
}
