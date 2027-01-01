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
 * 专注管控核心（同时支持 Root 黑砖模式 与 无 Root 强效守护模式）：
 * - Root 模式：pm suspend 冻结非白名单应用 + 勿扰静音 + 震动关闭 + 前台强拉回 + 收起状态栏；
 * - 无 Root 模式：通过标准系统权限开启勿扰静音（有 DND 权限时），配合 FocusService 的
 *   UsageStats 前台监测 + 全屏拦截悬浮罩，在无 Root 条件下争取最大专注保障。
 *
 * 所有系统改动均持久化在 SessionStore，结束、解锁、重启、崩溃后都能原样恢复。
 */
object Lockdown {
    private const val TAG = "Lockdown"

    /** 无论如何都不暂停、并且允许出现在前台的通用系统组件（电话、输入法、权限弹窗等） */
    private val BASE_SYSTEM_ALLOWED = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.incallui",
        "com.android.contacts",
        "com.google.android.dialer",
        "com.android.dialer",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.intentresolver",
        "com.android.documentsui",
        "com.google.android.documentsui",
        "com.android.providers.media.module",
        "com.google.android.providers.media.module",
        "com.android.emergency",
        "com.google.android.apps.safetyhub",
        "com.android.cellbroadcastreceiver",
        "com.google.android.cellbroadcastreceiver",
    )

    private val SYSTEM_ALLOWED: Set<String> by lazy {
        BASE_SYSTEM_ALLOWED + DeviceCompat.oemSystemAllowed
    }

    /** 小米 / 红米 / POCO */
    val isXiaomi: Boolean get() = DeviceCompat.oem == DeviceCompat.Oem.XIAOMI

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
    fun grantDescription(): String = when (DeviceCompat.oem) {
        DeviceCompat.Oem.XIAOMI -> "已授予全部权限，并放行小米自启动与后台弹窗"
        else -> "已为 ${DeviceCompat.oem.displayName} 授予全部权限并解除电池优化限制"
    }

    /** 进入 Root 黑砖模式。返回给用户看的结果说明。 */
    fun apply(ctx: Context): String {
        val store = SessionStore(ctx)
        val prefs = Prefs(ctx)
        val report = StringBuilder()
        grantSelf(ctx)

        // —— 1. 勿扰 + 静音 ——
        report.appendLine(applyQuiet(ctx, store, useRoot = true))

        // —— 2. 暂停应用 ——
        val targets = packagesToSuspend(ctx, prefs.whitelist).toList()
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

    /** 无 Root 模式：若用户已授予勿扰权限，自动开启专注勿扰并在结束时原样恢复 */
    fun applyNonRootQuiet(ctx: Context): Boolean {
        val store = SessionStore(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) return false
        applyQuiet(ctx, store, useRoot = false)
        store.lockApplied = true
        return true
    }

    private fun applyQuiet(ctx: Context, store: SessionStore, useRoot: Boolean): String {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val am = ctx.getSystemService(AudioManager::class.java)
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
            if (useRoot) {
                val out = RootShell.run(VIBRATION_KEYS.map { "echo \"$it=\$(settings get system $it)\"" }).out
                store.savedSystemSettings = out.lines().filter { it.contains('=') }.joinToString(";")
            } else {
                store.savedSystemSettings = ""
            }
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
        if (!dndOk && useRoot) RootShell.run("cmd notification set_dnd priority 2>&1; true")

        runCatching { am.ringerMode = AudioManager.RINGER_MODE_SILENT }
        if (useRoot) {
            RootShell.run(VIBRATION_KEYS.map { "settings put system $it 0 2>&1; true" })
        }
        return if (dndOk) "勿扰已开启：只显示来电，静音不打扰" else "勿扰已通过命令开启"
    }

    /** 退出黑砖或无 Root 守护模式，恢复所有改动。可以重复调用。 */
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
            if (!restored && filter == NotificationManager.INTERRUPTION_FILTER_ALL && store.rootMode) {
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
            store.savedSystemSettings = ""
        }
        store.lockApplied = false
        return if (pkgs.isNotEmpty()) "已恢复 ${pkgs.size} 个应用和通知设置" else "已恢复通知与勿扰设置"
    }

    /** 把通知栏/控制中心收起来（仅 Root 模式有效） */
    fun collapseStatusBar() {
        RootShell.run("cmd statusbar collapse 2>&1; true", timeoutSec = 5)
    }
}
