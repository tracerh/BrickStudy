package com.brickstudy.app.focus

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.telecom.TelecomManager
import android.util.Log
import android.view.inputmethod.InputMethodManager
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.SessionStore

/**
 * 「黑砖模式」的核心：
 * 1. 用 `pm suspend` 暂停所有不在白名单里的应用（图标变灰、点了打不开、通知也不显示）；
 * 2. 开启勿扰：只放行来电，其余通知全部隐藏；铃声和震动全部关掉；
 * 3. 前台监控（在 FocusService 里）：一旦跑到白名单以外的界面（桌面、最近任务等）立刻拉回。
 *
 * 所有改动都会记在 SessionStore 里，结束、解锁、重启、崩溃后都能原样恢复。
 */
object Lockdown {
    private const val TAG = "Lockdown"

    /** 无论如何都不暂停、并且允许出现在前台的系统组件（电话、输入法、权限弹窗等） */
    private val SYSTEM_ALLOWED = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.incallui",
        "com.android.contacts",            // 小米的拨号盘在这个包里
        "com.google.android.dialer",
        "com.android.dialer",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.lbe.security.miui",           // 小米权限弹窗
        "com.android.intentresolver",      // 系统分享面板
        "com.android.documentsui",         // 文件选择器
        "com.google.android.documentsui",
        "com.android.providers.media.module",
        "com.google.android.providers.media.module",
        "com.miui.voip",
        // 紧急情况相关（Pixel / 原生）
        "com.android.emergency",
        "com.google.android.apps.safetyhub",
        "com.android.cellbroadcastreceiver",
        "com.google.android.cellbroadcastreceiver",
    )

    /** 小米 / 红米 / POCO */
    val isXiaomi: Boolean by lazy {
        listOf(Build.MANUFACTURER, Build.BRAND).any {
            it.equals("Xiaomi", true) || it.equals("Redmi", true) || it.equals("POCO", true)
        }
    }

    /** 来电震动相关的系统设置：原生 Android 13+ 用 ring_vibration_intensity，小米多一个 vibrate_in_silent */
    private val VIBRATION_KEYS = listOf("vibrate_when_ringing", "ring_vibration_intensity", "vibrate_in_silent")

    private const val SUSPEND_MSG = "自习中，这个应用已被暂时锁定"

    fun pkg(ctx: Context) = ctx.packageName

    private fun inputMethodPackages(ctx: Context): Set<String> = runCatching {
        ctx.getSystemService(InputMethodManager::class.java)
            .enabledInputMethodList.map { it.packageName }.toSet()
    }.getOrDefault(emptySet())

    private fun defaultDialer(ctx: Context): Set<String> = runCatching {
        setOfNotNull(ctx.getSystemService(TelecomManager::class.java).defaultDialerPackage)
    }.getOrDefault(emptySet())

    fun launcherPackages(ctx: Context): Set<String> = runCatching {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        ctx.packageManager.queryIntentActivities(i, 0).map { it.activityInfo.packageName }.toSet()
    }.getOrDefault(emptySet())

    fun launchablePackages(ctx: Context): Set<String> = runCatching {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        ctx.packageManager.queryIntentActivities(i, 0).map { it.activityInfo.packageName }.toSet()
    }.getOrDefault(emptySet())

    /** 自习时允许出现在前台的包 */
    fun allowedForeground(ctx: Context, whitelist: Set<String>): Set<String> =
        SYSTEM_ALLOWED + whitelist + pkg(ctx) + inputMethodPackages(ctx) + defaultDialer(ctx)

    /** 需要暂停的包：所有带桌面图标的应用 − 白名单 − 系统必需 − 桌面本身 */
    fun packagesToSuspend(ctx: Context, whitelist: Set<String>): Set<String> =
        launchablePackages(ctx) - allowedForeground(ctx, whitelist) - launcherPackages(ctx)

    /** 用 Root 给自己授予需要的权限，并解除系统对本应用的后台限制 */
    fun grantSelf(ctx: Context): RootShell.Result {
        val p = pkg(ctx)
        val cmds = mutableListOf(
            "appops set $p GET_USAGE_STATS allow",
            "appops set $p SYSTEM_ALERT_WINDOW allow",
            "cmd notification allow_dnd $p",
            "cmd deviceidle whitelist +$p",
            "appops set $p RUN_IN_BACKGROUND allow",
            "appops set $p RUN_ANY_IN_BACKGROUND allow",
            "appops set $p SCHEDULE_EXACT_ALARM allow",
            // 原生 Android（Pixel）：放进「活跃」待机分组，不被自适应电池限制
            "am set-standby-bucket $p active",
        )
        if (isXiaomi) {
            // 小米专用：10008 自启动，10021 后台弹出界面
            cmds += "appops set $p 10008 allow"
            cmds += "appops set $p 10021 allow"
        }
        if (Build.VERSION.SDK_INT >= 33) cmds += "pm grant $p android.permission.POST_NOTIFICATIONS"
        return RootShell.run(cmds.map { "$it 2>&1; true" })
    }

    /** 给设置页显示的说明 */
    fun grantDescription(): String =
        if (isXiaomi) "已授予权限，并关闭了小米的自启动和后台弹窗限制"
        else "已授予权限，并把本应用设为不受电池优化限制"

    /** 进入黑砖模式。返回给用户看的结果说明。 */
    fun apply(ctx: Context): String {
        val store = SessionStore(ctx)
        val prefs = Prefs(ctx)
        val report = StringBuilder()
        grantSelf(ctx)

        // —— 1. 勿扰 + 静音 ——
        report.appendLine(applyQuiet(ctx, store))

        // —— 2. 暂停应用 ——
        val targets = packagesToSuspend(ctx, prefs.whitelist).toList()
        // 先把之前没恢复的也记上，避免丢失
        val already = store.suspendedPackages
        if (targets.isNotEmpty()) {
            val first = targets.first()
            val probe = RootShell.run(
                "cmd package suspend --user 0 --dialogMessage ${RootShell.quote(SUSPEND_MSG)} $first 2>&1"
            )
            val msgSupported = probe.ok && !probe.out.contains("Unknown", true) &&
                !probe.out.contains("Error", true)
            val prefix = if (msgSupported)
                "cmd package suspend --user 0 --dialogMessage ${RootShell.quote(SUSPEND_MSG)}"
            else "cmd package suspend --user 0"
            val rest = if (msgSupported) targets.drop(1) else targets
            RootShell.run(rest.map { "$prefix $it 2>&1; true" }, timeoutSec = 120)
        }
        store.suspendedPackages = already + targets
        store.lockApplied = true
        report.appendLine("已锁定 ${targets.size} 个应用")
        Log.i(TAG, report.toString())
        return report.toString().trim()
    }

    private fun applyQuiet(ctx: Context, store: SessionStore): String {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val am = ctx.getSystemService(AudioManager::class.java)
        // 记录原始设置（只在第一次记录，防止重复进入时把锁定状态当成原始状态）
        if (!store.lockApplied) {
            store.savedInterruptionFilter = nm.currentInterruptionFilter
            runCatching {
                val p = nm.notificationPolicy
                store.savedPolicy = listOf(
                    p.priorityCategories, p.priorityCallSenders,
                    p.priorityMessageSenders, p.suppressedVisualEffects
                ).joinToString(",")
            }
            store.savedRingerMode = am.ringerMode
            store.savedRingVolume = am.getStreamVolume(AudioManager.STREAM_RING)
            val out = RootShell.run(VIBRATION_KEYS.map { "echo \"$it=\$(settings get system $it)\"" }).out
            store.savedSystemSettings = out.lines().filter { it.contains('=') }.joinToString(";")
        }

        var dndOk = false
        if (nm.isNotificationPolicyAccessGranted) {
            runCatching {
                val effects = if (Build.VERSION.SDK_INT >= 28) {
                    NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK or
                        NotificationManager.Policy.SUPPRESSED_EFFECT_STATUS_BAR or
                        NotificationManager.Policy.SUPPRESSED_EFFECT_BADGE or
                        NotificationManager.Policy.SUPPRESSED_EFFECT_AMBIENT or
                        NotificationManager.Policy.SUPPRESSED_EFFECT_NOTIFICATION_LIST or
                        NotificationManager.Policy.SUPPRESSED_EFFECT_LIGHTS
                } else {
                    @Suppress("DEPRECATION")
                    (NotificationManager.Policy.SUPPRESSED_EFFECT_SCREEN_ON or
                        NotificationManager.Policy.SUPPRESSED_EFFECT_SCREEN_OFF)
                }
                // 只放行来电（任何人）和媒体声音，短信、提醒、闹钟全部静默
                // 媒体要放行，否则背景音和音乐会被勿扰静音
                val media = if (Build.VERSION.SDK_INT >= 28) NotificationManager.Policy.PRIORITY_CATEGORY_MEDIA else 0
                nm.notificationPolicy = NotificationManager.Policy(
                    NotificationManager.Policy.PRIORITY_CATEGORY_CALLS or
                        NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS or media,
                    NotificationManager.Policy.PRIORITY_SENDERS_ANY,
                    NotificationManager.Policy.PRIORITY_SENDERS_ANY,
                    effects
                )
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                dndOk = true
            }
        }
        if (!dndOk) RootShell.run("cmd notification set_dnd priority 2>&1; true")

        // 来电只显示不出声不震动
        runCatching { am.ringerMode = AudioManager.RINGER_MODE_SILENT }
        RootShell.run(VIBRATION_KEYS.map { "settings put system $it 0 2>&1; true" })
        return if (dndOk) "勿扰已开启：只显示来电，静音不震动" else "勿扰已通过命令开启"
    }

    /** 退出黑砖模式，恢复所有改动。可以重复调用。 */
    fun restore(ctx: Context): String {
        val store = SessionStore(ctx)
        val pkgs = store.suspendedPackages
        if (pkgs.isNotEmpty()) {
            RootShell.run(pkgs.map { "cmd package unsuspend --user 0 $it 2>&1; true" }, timeoutSec = 120)
        }
        store.suspendedPackages = emptySet()

        val nm = ctx.getSystemService(NotificationManager::class.java)
        val am = ctx.getSystemService(AudioManager::class.java)
        if (store.lockApplied) {
            // 先恢复勿扰，再恢复铃声模式（顺序反了可能会被系统联动改掉）
            runCatching {
                val parts = store.savedPolicy.split(',').mapNotNull { it.toIntOrNull() }
                if (parts.size == 4 && nm.isNotificationPolicyAccessGranted) {
                    nm.notificationPolicy = NotificationManager.Policy(parts[0], parts[1], parts[2], parts[3])
                }
            }
            val filter = store.savedInterruptionFilter
            var restored = false
            if (filter > 0 && nm.isNotificationPolicyAccessGranted) {
                restored = runCatching { nm.setInterruptionFilter(filter) }.isSuccess
            }
            if (!restored && filter == NotificationManager.INTERRUPTION_FILTER_ALL) {
                RootShell.run("cmd notification set_dnd off 2>&1; true")
            }
            runCatching { if (store.savedRingerMode >= 0) am.ringerMode = store.savedRingerMode }
            runCatching {
                if (store.savedRingVolume > 0) am.setStreamVolume(AudioManager.STREAM_RING, store.savedRingVolume, 0)
            }
            val settingCmds = store.savedSystemSettings.split(';').mapNotNull { kv ->
                val i = kv.indexOf('=')
                if (i <= 0) return@mapNotNull null
                val k = kv.substring(0, i).trim()
                val v = kv.substring(i + 1).trim()
                if (v.isEmpty() || v == "null") "settings delete system $k" else "settings put system $k $v"
            }
            if (settingCmds.isNotEmpty()) RootShell.run(settingCmds.map { "$it 2>&1; true" })
        }
        store.lockApplied = false
        return "已恢复 ${pkgs.size} 个应用和通知设置"
    }

    /** 把通知栏/控制中心收起来 */
    fun collapseStatusBar() {
        RootShell.run("cmd statusbar collapse 2>&1; true", timeoutSec = 5)
    }
}
