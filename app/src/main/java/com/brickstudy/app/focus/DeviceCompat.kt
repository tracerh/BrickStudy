package com.brickstudy.app.focus

import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings

/**
 * 多机型 / 多系统 ROM 适配与无 Root 最大权限守护检测工具。
 * 覆盖：Pixel/原生 Android、小米 HyperOS/MIUI、OPPO/一加/realme ColorOS、
 * vivo/iQOO OriginOS、华为 HarmonyOS/EMUI、荣耀 MagicOS、三星 One UI、魅族 Flyme。
 */
object DeviceCompat {

    enum class Oem(val displayName: String) {
        XIAOMI("小米 / HyperOS"),
        OPPO("OPPO / 一加 / realme · ColorOS"),
        VIVO("vivo / iQOO · OriginOS"),
        HUAWEI("华为 · HarmonyOS / EMUI"),
        HONOR("荣耀 · MagicOS"),
        SAMSUNG("三星 · One UI"),
        MEIZU("魅族 · Flyme"),
        PIXEL("原生 Android / Pixel"),
    }

    val oem: Oem by lazy {
        val m = Build.MANUFACTURER.lowercase()
        val b = Build.BRAND.lowercase()
        val all = "$m $b"
        when {
            "xiaomi" in all || "redmi" in all || "poco" in all -> Oem.XIAOMI
            "oppo" in all || "oneplus" in all || "realme" in all -> Oem.OPPO
            "vivo" in all || "iqoo" in all -> Oem.VIVO
            "honor" in all -> Oem.HONOR
            "huawei" in all -> Oem.HUAWEI
            "samsung" in all -> Oem.SAMSUNG
            "meizu" in all -> Oem.MEIZU
            else -> Oem.PIXEL
        }
    }

    /** 各品牌必须放行的系统组件（电话、权限弹窗、输入法相关、紧急呼叫），防止黑砖或守护误拦 */
    val oemSystemAllowed: Set<String> = setOf(
        // 小米 HyperOS / MIUI
        "com.lbe.security.miui",
        "com.miui.voip",
        // OPPO / 一加 / realme ColorOS
        "com.oplus.securitypermission",
        "com.coloros.securitypermission",
        "com.oplus.exserviceui",
        "com.oneplus.dialer",
        "com.oplus.dialer",
        // vivo / iQOO OriginOS
        "com.vivo.permissionmanager",
        "com.vivo.incallui",
        // 华为 HarmonyOS / EMUI & 荣耀 MagicOS
        "com.huawei.contacts",
        "com.huawei.android.telecom",
        "com.huawei.permissioncontroller",
        "com.hihonor.contacts",
        "com.hihonor.android.telecom",
        "com.hihonor.permissioncontroller",
        // 三星 One UI
        "com.samsung.android.incallui",
        "com.samsung.android.dialer",
        "com.samsung.android.app.contacts",
        "com.samsung.android.permissioncontroller",
    )

    enum class GuardLevel(val label: String) {
        ROOT_BRICK("黑砖强控（Root）"),
        STRICT_GUARD("强效守护（无 Root）"),
        PARTIAL_GUARD("基础守护（无 Root）"),
        TIMER_ONLY("纯计时模式"),
    }

    data class GuardStatus(
        val usageStats: Boolean,
        val overlay: Boolean,
        val dnd: Boolean,
        val batteryUnrestricted: Boolean,
        val exactAlarm: Boolean,
    ) {
        val readyCount: Int
            get() = listOf(usageStats, overlay, dnd, batteryUnrestricted, exactAlarm).count { it }
        val totalCount: Int get() = 5

        /** 核心防走神能力（前台检测 + 悬浮窗拦截罩）是否就绪 */
        val canBlockApps: Boolean get() = usageStats && overlay

        fun level(rooted: Boolean, rootLockdownEnabled: Boolean): GuardLevel = when {
            rooted && rootLockdownEnabled -> GuardLevel.ROOT_BRICK
            canBlockApps -> GuardLevel.STRICT_GUARD
            dnd || overlay || usageStats -> GuardLevel.PARTIAL_GUARD
            else -> GuardLevel.TIMER_ONLY
        }
    }

    fun hasUsageAccess(ctx: Context): Boolean = runCatching {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun hasOverlay(ctx: Context): Boolean = runCatching {
        Settings.canDrawOverlays(ctx)
    }.getOrDefault(false)

    fun hasDndAccess(ctx: Context): Boolean = runCatching {
        ctx.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
    }.getOrDefault(false)

    fun isBatteryUnrestricted(ctx: Context): Boolean = runCatching {
        ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    }.getOrDefault(false)

    fun hasExactAlarm(ctx: Context): Boolean = runCatching {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }.getOrDefault(true)

    fun guardStatus(ctx: Context): GuardStatus = GuardStatus(
        usageStats = hasUsageAccess(ctx),
        overlay = hasOverlay(ctx),
        dnd = hasDndAccess(ctx),
        batteryUnrestricted = isBatteryUnrestricted(ctx),
        exactAlarm = hasExactAlarm(ctx),
    )

    fun oemGuideTip(): String = when (oem) {
        Oem.XIAOMI -> "小米/HyperOS 建议在「应用详情 → 权限管理」开启「后台弹出界面」与「自启动」，并把省电策略设为「无限制」。"
        Oem.OPPO -> "OPPO/一加/realme 建议在「应用详情 → 耗电管理」开启「允许完全后台行为」与「允许自启动」，并在多任务界面给本应用加锁。"
        Oem.VIVO -> "vivo/iQOO 建议在「i管家 → 权限管理」开启「自启动」「后台弹出界面」与「悬浮窗」，并将后台耗电设为「允许后台高耗电」。"
        Oem.HUAWEI -> "华为 HarmonyOS/EMUI 建议在「应用启动管理」关闭自动管理，手动开启「允许自启动」「允许后台活动」与「悬浮窗」。"
        Oem.HONOR -> "荣耀 MagicOS 建议在「应用启动管理」改为手动管理，开启「允许自启动」「允许后台活动」与「悬浮窗」。"
        Oem.SAMSUNG -> "三星 One UI 建议在「电池 → 后台使用限制」将本应用加入「永不休眠」，并将电池模式设为「不受限制」。"
        Oem.MEIZU -> "魅族 Flyme 建议在「手机管家 → 权限管理」允许后台运行与悬浮窗显示。"
        Oem.PIXEL -> "原生 Android / Pixel 建议开启上方 5 项权限，并将电池用量设为「不受限制」以保证长时间专注不被系统休眠。"
    }

    // ---------- 各项系统权限直达跳转 ----------

    private fun startSafe(ctx: Context, vararg intents: Intent): Boolean {
        for (i in intents) {
            val ok = runCatching {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (ok) return true
        }
        return runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
    }

    fun openUsageStatsSettings(ctx: Context) {
        startSafe(
            ctx,
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${ctx.packageName}")),
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
        )
    }

    fun openOverlaySettings(ctx: Context) {
        startSafe(
            ctx,
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
        )
    }

    fun openDndSettings(ctx: Context) {
        startSafe(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    }

    fun openBatteryOptimizationSettings(ctx: Context) {
        startSafe(
            ctx,
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        )
    }

    fun openExactAlarmSettings(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            startSafe(
                ctx,
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")),
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM),
            )
        }
    }

    /** 跳转到各品牌专属的「自启动 / 后台弹窗 / 后台保活」设置页 */
    fun openOemBackgroundSettings(ctx: Context) {
        val candidates = when (oem) {
            Oem.XIAOMI -> listOf(
                Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
                Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", ctx.packageName),
            )
            Oem.OPPO -> listOf(
                Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")),
                Intent().setComponent(ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity")),
                Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity")),
                Intent().setComponent(ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity")),
            )
            Oem.VIVO -> listOf(
                Intent().setComponent(ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager")),
                Intent().setComponent(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")),
                Intent().setComponent(ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")),
            )
            Oem.HUAWEI -> listOf(
                Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
                Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")),
            )
            Oem.HONOR -> listOf(
                Intent().setComponent(ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
                Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
            )
            Oem.SAMSUNG -> listOf(
                Intent().setComponent(ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")),
                Intent().setComponent(ComponentName("com.samsung.android.sm_cn", "com.samsung.android.sm.battery.ui.BatteryActivity")),
            )
            Oem.MEIZU -> listOf(
                Intent("com.meizu.safe.security.SHOW_APPSEC").putExtra("packageName", ctx.packageName),
            )
            Oem.PIXEL -> emptyList()
        }
        startSafe(ctx, *candidates.toTypedArray())
    }
}
