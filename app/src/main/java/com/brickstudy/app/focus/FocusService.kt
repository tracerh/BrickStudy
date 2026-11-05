package com.brickstudy.app.focus

import android.app.AppOpsManager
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
import android.os.Process
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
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
 * - 每秒检查倒计时；
 * - Root 模式下监控前台应用，离开白名单就拉回自习界面；
 * - 打开白名单应用时，在右上角悬浮显示剩余时间。
 */
class FocusService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false
    private var overlay: TextView? = null

    @Volatile private var foreground: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel(this)
        ServiceCompat.startForeground(
            this, NOTIFY_ID, buildNotification("自习进行中"),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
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
        }
        return START_STICKY
    }

    /** 按设置启动背景音和音乐 */
    private fun startSound() {
        val prefs = Prefs(this)
        val scene = com.brickstudy.app.scene.Scenes.get(SessionStore(this).sceneId)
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
                    else -> "第 ${phase.round}/${phase.rounds} 轮，剩余 ${fmt(phase.phaseRemaining)}"
                }
                runCatching {
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFY_ID, buildNotification(text))
                }
            }
            updateOverlay(store)
            delay(1000)
        }
        withContext(Dispatchers.Main) { removeOverlay() }
        stopSelf()
    }

    private suspend fun lockLoop() {
        val store = SessionStore(this)
        if (!store.lockApplied) {
            FocusController.setStatus("正在进入黑砖模式……")
            Lockdown.apply(this)
            FocusController.setStatus("")
        } else {
            // 重启或服务被杀后回来：权限和勿扰重新确认一遍
            Lockdown.grantSelf(this)
        }
        val allowed = Lockdown.allowedForeground(this, Prefs(this).whitelist)
        val usm = getSystemService(UsageStatsManager::class.java)
        var lastBounce = 0L
        while (scope.isActive && store.active) {
            val fg = currentForeground(usm)
            if (fg != null) foreground = fg
            val now = System.currentTimeMillis()
            if (fg != null && fg !in allowed && now - lastBounce > 800) {
                lastBounce = now
                bringBack()
            }
            delay(400)
        }
    }

    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private val resumedRegex = Regex("""u\d+\s+([\w.]+)/""")

    /** 取最近 3 秒内最后一个进入前台的应用；拿不到使用情况权限时退回用 dumpsys */
    private fun currentForeground(usm: UsageStatsManager): String? {
        if (hasUsageAccess()) {
            val now = System.currentTimeMillis()
            val events = usm.queryEvents(now - 3000, now)
            val e = UsageEvents.Event()
            var last: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                // 1 = ACTIVITY_RESUMED / MOVE_TO_FOREGROUND
                if (e.eventType == 1) last = e.packageName
            }
            return last ?: foreground
        }
        val out = RootShell.run(
            "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -n 1",
            timeoutSec = 5
        ).out
        return resumedRegex.find(out)?.groupValues?.get(1)
    }

    private fun bringBack() {
        val cmp = "$packageName/${FocusActivity::class.java.name}"
        RootShell.run(
            "am start -n $cmp -f 0x10020000 2>&1; true",  // NEW_TASK | REORDER_TO_FRONT
            timeoutSec = 5
        )
        foreground = packageName
    }

    // —— 悬浮倒计时 ——
    private suspend fun updateOverlay(store: SessionStore) {
        val fg = foreground
        val show = store.rootMode && store.active && fg != null && fg != packageName &&
            Settings.canDrawOverlays(this)
        val ph = FocusController.phaseOf(store)
        val text = (if (store.paused) "暂停 " else if (ph.isBreak) "休息 " else "") + fmt(ph.phaseRemaining)
        withContext(Dispatchers.Main) {
            if (show) {
                if (overlay == null) addOverlay()
                overlay?.text = text
            } else removeOverlay()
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
            PixelFormat.TRANSLUCENT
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
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        .build()

    override fun onDestroy() {
        scope.cancel()
        SoundEngine.stopAmbient()
        MusicPlayer.stop()
        removeOverlay()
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
