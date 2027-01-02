package com.brickstudy.app.data

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 所有设置。用 SharedPreferences 是因为开机广播等场景需要同步读取。 */
class Prefs(ctx: Context) {
    private val sp: SharedPreferences =
        ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    // ---------- 复习 ----------
    /** "EB" 固定艾宾浩斯；"SM2" 自适应 */
    var algorithm: String
        get() = sp.getString("algorithm", "EB") ?: "EB"
        set(v) = sp.edit().putString("algorithm", v).apply()

    var reminderHour: Int
        get() = sp.getInt("reminderHour", 19)
        set(v) = sp.edit().putInt("reminderHour", v).apply()

    var reminderMinute: Int
        get() = sp.getInt("reminderMinute", 30)
        set(v) = sp.edit().putInt("reminderMinute", v).apply()

    var subjects: List<String>
        get() = (sp.getString("subjects", null) ?: DEFAULT_SUBJECTS.joinToString("|"))
            .split('|').filter { it.isNotBlank() }
        set(v) = sp.edit().putString("subjects", v.joinToString("|")).apply()

    // ---------- 考试倒计时 ----------
    var examName: String
        get() = sp.getString("examName", "") ?: ""
        set(v) = sp.edit().putString("examName", v).apply()

    /** 目标日期的毫秒时间戳，0 表示未设置 */
    var examDate: Long
        get() = sp.getLong("examDate", 0L)
        set(v) = sp.edit().putLong("examDate", v).apply()

    // ---------- 自习室 ----------
    var whitelist: Set<String>
        get() = sp.getStringSet("whitelist", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("whitelist", v).apply()

    var rootLockdown: Boolean
        get() = sp.getBoolean("rootLockdown", true)
        set(v) = sp.edit().putBoolean("rootLockdown", v).apply()

    var dailyUnlockQuota: Int
        get() = sp.getInt("dailyUnlockQuota", 2)
        set(v) = sp.edit().putInt("dailyUnlockQuota", v).apply()

    var dailyPauseQuota: Int
        get() = sp.getInt("dailyPauseQuota", 3)
        set(v) = sp.edit().putInt("dailyPauseQuota", v).apply()

    var pauseMinutes: Int
        get() = sp.getInt("pauseMinutes", 5)
        set(v) = sp.edit().putInt("pauseMinutes", v).apply()

    /** 反思问题每题至少要写多少个字 */
    var reflectMinChars: Int
        get() = sp.getInt("reflectMinChars", 8)
        set(v) = sp.edit().putInt("reflectMinChars", v).apply()

    var lastFocusMinutes: Int
        get() = sp.getInt("lastFocusMinutes", 45)
        set(v) = sp.edit().putInt("lastFocusMinutes", v).apply()

    var showCarelessBeforeFocus: Boolean
        get() = sp.getBoolean("showCarelessBeforeFocus", true)
        set(v) = sp.edit().putBoolean("showCarelessBeforeFocus", v).apply()

    // ---------- 场景 / 节奏 / 声音 ----------
    var sceneId: String
        get() = sp.getString("sceneId", "rain") ?: "rain"
        set(v) = sp.edit().putString("sceneId", v).apply()

    var focusMin: Int
        get() = sp.getInt("focusMin", 45)
        set(v) = sp.edit().putInt("focusMin", v).apply()

    var breakMin: Int
        get() = sp.getInt("breakMin", 10)
        set(v) = sp.edit().putInt("breakMin", v).apply()

    var rounds: Int
        get() = sp.getInt("rounds", 3)
        set(v) = sp.edit().putInt("rounds", v).apply()

    /** 背景音类型；空字符串 = 跟随场景 */
    var ambient: String
        get() = sp.getString("ambient", "") ?: ""
        set(v) = sp.edit().putString("ambient", v).apply()

    var ambientVolume: Float
        get() = sp.getFloat("ambientVolume", 0.6f)
        set(v) = sp.edit().putFloat("ambientVolume", v).apply()

    var musicOn: Boolean
        get() = sp.getBoolean("musicOn", false)
        set(v) = sp.edit().putBoolean("musicOn", v).apply()

    var musicVolume: Float
        get() = sp.getFloat("musicVolume", 0.45f)
        set(v) = sp.edit().putFloat("musicVolume", v).apply()

    /** 本地音乐的 content:// Uri */
    var musicUris: List<String>
        get() = (sp.getString("musicUris", "") ?: "").split('\n').filter { it.isNotBlank() }
        set(v) = sp.edit().putString("musicUris", v.joinToString("\n")).apply()

    /** 场景动画（关掉更省电） */
    var animatedScene: Boolean
        get() = sp.getBoolean("animatedScene", true)
        set(v) = sp.edit().putBoolean("animatedScene", v).apply()

    /** 是否启用多轮番茄钟模式 */
    var pomodoroEnabled: Boolean
        get() = sp.getBoolean("pomodoroEnabled", false)
        set(v) = sp.edit().putBoolean("pomodoroEnabled", v).apply()

    /** 错题本排序偏好：DUE / STARRED / NEWEST / LEAST_REVIEWED */
    var mistakeSort: String
        get() = sp.getString("mistakeSort", "DUE") ?: "DUE"
        set(v) = sp.edit().putString("mistakeSort", v).apply()

    /** 自习鼓励文案历史记录（防重复轮换） */
    var recentQuoteIds: List<String>
        get() = (sp.getString("recentQuoteIds", "") ?: "").split(',').filter { it.isNotBlank() }
        set(v) = sp.edit().putString("recentQuoteIds", v.takeLast(60).joinToString(",")).apply()

    /** 是否在本机记住 AI API Key */
    var rememberApiKey: Boolean
        get() = sp.getBoolean("rememberApiKey", false)
        set(v) = sp.edit().putBoolean("rememberApiKey", v).apply()

    var savedApiKey: String
        get() = sp.getString("savedApiKey", "") ?: ""
        set(v) = sp.edit().putString("savedApiKey", v).apply()

    /** 通用 OpenAI 兼容接口 Base URL */
    var aiBaseUrl: String
        get() = sp.getString("aiBaseUrl", com.brickstudy.app.ai.VisionProvider.DEFAULT_BASE_URL)
            ?: com.brickstudy.app.ai.VisionProvider.DEFAULT_BASE_URL
        set(v) = sp.edit().putString("aiBaseUrl", v).apply()

    /** 通用接口模型名（需支持多模态识图） */
    var aiModel: String
        get() = sp.getString("aiModel", com.brickstudy.app.ai.VisionProvider.DEFAULT_MODEL)
            ?: com.brickstudy.app.ai.VisionProvider.DEFAULT_MODEL
        set(v) = sp.edit().putString("aiModel", v).apply()

    // ---------- 每日额度 ----------
    private fun today(): String = SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(Date())

    private fun usedToday(key: String): Int =
        if (sp.getString("${key}Date", "") == today()) sp.getInt(key, 0) else 0

    private fun incToday(key: String) {
        val n = usedToday(key) + 1
        sp.edit().putString("${key}Date", today()).putInt(key, n).apply()
    }

    fun unlocksLeft(): Int = (dailyUnlockQuota - usedToday("unlocksUsed")).coerceAtLeast(0)
    fun useUnlock() = incToday("unlocksUsed")
    fun pausesLeft(): Int = (dailyPauseQuota - usedToday("pausesUsed")).coerceAtLeast(0)
    fun usePause() = incToday("pausesUsed")

    companion object {
        val DEFAULT_SUBJECTS = listOf("语文", "数学", "英语", "物理", "化学", "生物", "政治", "历史", "地理")
        val REASON_TYPES = listOf("概念不清", "方法没想到", "知识点遗忘", "审题偏差", "步骤不规范", "时间不够", "其他")
        val CARELESS_TYPES = listOf("计算失误", "抄错数字/符号", "看错题目", "漏看条件", "单位/符号遗漏", "答题卡涂错", "写错字词", "其他")
    }
}

/**
 * 自习会话的运行状态。进程被杀、手机重启后都靠它恢复。
 * 时间全部用墙上时钟（System.currentTimeMillis）。
 */
class SessionStore(ctx: Context) {
    private val sp: SharedPreferences =
        ctx.applicationContext.getSharedPreferences("session", Context.MODE_PRIVATE)

    var active: Boolean
        get() = sp.getBoolean("active", false)
        set(v) = sp.edit().putBoolean("active", v).commit().let { }

    var sessionId: Long
        get() = sp.getLong("sessionId", 0)
        set(v) = sp.edit().putLong("sessionId", v).commit().let { }

    var label: String
        get() = sp.getString("label", "") ?: ""
        set(v) = sp.edit().putString("label", v).commit().let { }

    var startAt: Long
        get() = sp.getLong("startAt", 0)
        set(v) = sp.edit().putLong("startAt", v).commit().let { }

    var plannedMs: Long
        get() = sp.getLong("plannedMs", 0)
        set(v) = sp.edit().putLong("plannedMs", v).commit().let { }

    /** 运行中时：倒计时结束的时刻 */
    var endAt: Long
        get() = sp.getLong("endAt", 0)
        set(v) = sp.edit().putLong("endAt", v).commit().let { }

    var paused: Boolean
        get() = sp.getBoolean("paused", false)
        set(v) = sp.edit().putBoolean("paused", v).commit().let { }

    /** 暂停时剩余的毫秒数 */
    var remainingAtPause: Long
        get() = sp.getLong("remainingAtPause", 0)
        set(v) = sp.edit().putLong("remainingAtPause", v).commit().let { }

    /** 暂停自动结束的时刻 */
    var pauseEndsAt: Long
        get() = sp.getLong("pauseEndsAt", 0)
        set(v) = sp.edit().putLong("pauseEndsAt", v).commit().let { }

    var pausesUsed: Int
        get() = sp.getInt("pausesUsed", 0)
        set(v) = sp.edit().putInt("pausesUsed", v).commit().let { }

    var focusMs: Long
        get() = sp.getLong("focusMs", 0)
        set(v) = sp.edit().putLong("focusMs", v).commit().let { }

    var breakMs: Long
        get() = sp.getLong("breakMs", 0)
        set(v) = sp.edit().putLong("breakMs", v).commit().let { }

    var rounds: Int
        get() = sp.getInt("rounds", 1)
        set(v) = sp.edit().putInt("rounds", v).commit().let { }

    var sceneId: String
        get() = sp.getString("sceneId", "rain") ?: "rain"
        set(v) = sp.edit().putString("sceneId", v).commit().let { }

    /** 上一次的阶段，例如 F1 / B1，用来判断该不该响铃 */
    var lastPhase: String
        get() = sp.getString("lastPhase", "") ?: ""
        set(v) = sp.edit().putString("lastPhase", v).apply()

    var rootMode: Boolean
        get() = sp.getBoolean("rootMode", false)
        set(v) = sp.edit().putBoolean("rootMode", v).commit().let { }

    // ---------- 锁定时改动过的系统状态，恢复时要用 ----------
    var lockApplied: Boolean
        get() = sp.getBoolean("lockApplied", false)
        set(v) = sp.edit().putBoolean("lockApplied", v).commit().let { }

    var suspendedPackages: Set<String>
        get() = sp.getStringSet("suspendedPackages", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("suspendedPackages", v).commit().let { }

    var savedInterruptionFilter: Int
        get() = sp.getInt("savedFilter", -1)
        set(v) = sp.edit().putInt("savedFilter", v).commit().let { }

    /** 保存的勿扰策略：categories,callSenders,messageSenders,effects */
    var savedPolicy: String
        get() = sp.getString("savedPolicy", "") ?: ""
        set(v) = sp.edit().putString("savedPolicy", v).commit().let { }

    var savedRingerMode: Int
        get() = sp.getInt("savedRinger", -1)
        set(v) = sp.edit().putInt("savedRinger", v).commit().let { }

    var savedRingVolume: Int
        get() = sp.getInt("savedRingVol", -1)
        set(v) = sp.edit().putInt("savedRingVol", v).commit().let { }

    /** 保存的 settings 值，格式 key=value;key=value */
    var savedSystemSettings: String
        get() = sp.getString("savedSystemSettings", "") ?: ""
        set(v) = sp.edit().putString("savedSystemSettings", v).commit().let { }

    /** 当前剩余毫秒（考虑暂停） */
    fun remainingMs(now: Long = System.currentTimeMillis()): Long =
        if (paused) remainingAtPause else (endAt - now).coerceAtLeast(0)

    fun clearSession() {
        sp.edit()
            .putBoolean("active", false)
            .putBoolean("paused", false)
            .putLong("sessionId", 0)
            .putInt("pausesUsed", 0)
            .commit()
    }
}
