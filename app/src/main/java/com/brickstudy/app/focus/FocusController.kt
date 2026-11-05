package com.brickstudy.app.focus

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import com.brickstudy.app.audio.MusicPlayer
import com.brickstudy.app.audio.SoundEngine
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.FocusSession
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.SessionStore
import com.brickstudy.app.data.UnlockLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 自习会话的开始、暂停、结束、紧急解锁都在这里。状态全部持久化在 SessionStore。 */
object FocusController {
    /** 最长一次自习（含休息），防止出 bug 时长时间锁死 */
    const val MAX_MINUTES = 180

    data class Finished(val minutes: Int, val unlocked: Boolean)

    /** 番茄钟节奏：专注 focus 分钟、休息 rest 分钟，共 rounds 轮；最后一轮后不休息 */
    data class Plan(val focusMin: Int, val breakMin: Int, val rounds: Int) {
        val totalMin: Int get() = focusMin * rounds + breakMin * (rounds - 1).coerceAtLeast(0)
        val focusTotalMin: Int get() = focusMin * rounds

        companion object {
            /** 把轮数压到总时长不超过上限 */
            fun clamp(focus: Int, brk: Int, rounds: Int): Plan {
                val f = focus.coerceIn(5, MAX_MINUTES)
                val b = brk.coerceIn(0, 30)
                var r = rounds.coerceIn(1, 8)
                while (r > 1 && f * r + b * (r - 1) > MAX_MINUTES) r--
                return Plan(f, b, r)
            }
        }
    }

    /** 当前处于哪个阶段 */
    data class Phase(
        val isBreak: Boolean,
        val round: Int,
        val rounds: Int,
        val phaseRemaining: Long,
        val phaseTotal: Long,
    ) {
        val key: String get() = (if (isBreak) "B" else "F") + round
    }

    fun phaseOf(store: SessionStore, now: Long = System.currentTimeMillis()): Phase {
        val f = store.focusMs.takeIf { it > 0 } ?: store.plannedMs
        val b = store.breakMs
        val rounds = store.rounds.coerceAtLeast(1)
        val elapsed = (store.plannedMs - store.remainingMs(now)).coerceAtLeast(0)
        val cycle = f + b
        val idx = (elapsed / cycle).toInt().coerceAtMost(rounds - 1)
        val within = elapsed - idx * cycle
        return if (within < f || idx >= rounds - 1) {
            Phase(false, idx + 1, rounds, (f - within).coerceAtLeast(0), f)
        } else {
            Phase(true, idx + 1, rounds, (cycle - within).coerceAtLeast(0), b)
        }
    }

    /** 已经专注的时间（不算休息和暂停） */
    fun focusedMsOf(store: SessionStore, now: Long = System.currentTimeMillis()): Long {
        val f = store.focusMs.takeIf { it > 0 } ?: store.plannedMs
        val b = store.breakMs
        val rounds = store.rounds.coerceAtLeast(1)
        val elapsed = (store.plannedMs - store.remainingMs(now)).coerceAtLeast(0)
        val cycle = f + b
        val full = (elapsed / cycle).coerceAtMost(rounds.toLong())
        val rem = elapsed - full * cycle
        return (full * f + if (full < rounds) minOf(rem, f) else 0L).coerceAtMost(f * rounds)
    }

    private val _finished = MutableStateFlow<Finished?>(null)
    /** 刚结束的会话，FocusActivity 用来显示结束页 */
    val finished: StateFlow<Finished?> = _finished

    private val _status = MutableStateFlow("")
    /** 正在锁定/恢复时的提示文字 */
    val status: StateFlow<String> = _status

    private val mutex = Mutex()

    fun clearFinished() { _finished.value = null }
    fun setStatus(s: String) { _status.value = s }

    suspend fun start(ctx: Context, plan: Plan, label: String, sceneId: String): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val store = SessionStore(ctx)
            val prefs = Prefs(ctx)
            if (store.active) return@withLock Result.failure<Unit>(IllegalStateException("已经在自习中"))
            val p = Plan.clamp(plan.focusMin, plan.breakMin, plan.rounds)
            val m = p.totalMin
            val rootMode = prefs.rootLockdown && RootShell.isRooted(force = true)
            val now = System.currentTimeMillis()
            val id = AppDatabase.get(ctx).focus().insert(
                FocusSession(label = label, startAt = now, plannedMinutes = p.focusTotalMin)
            )
            store.sessionId = id
            store.label = label
            store.startAt = now
            store.focusMs = p.focusMin * 60_000L
            store.breakMs = p.breakMin * 60_000L
            store.rounds = p.rounds
            store.sceneId = sceneId
            store.lastPhase = "F1"
            store.plannedMs = m * 60_000L
            store.endAt = now + store.plannedMs
            store.paused = false
            store.pausesUsed = 0
            store.rootMode = rootMode
            store.active = true
            prefs.lastFocusMinutes = m
            _finished.value = null
            scheduleEndAlarm(ctx, store.endAt)
            ContextCompat.startForegroundService(ctx, Intent(ctx, FocusService::class.java))
            openFocusScreen(ctx)
            Result.success(Unit)
        }
    }

    fun openFocusScreen(ctx: Context) {
        ctx.startActivity(
            Intent(ctx, FocusActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        )
    }

    /** 暂停（比如上厕所）。返回失败原因，成功返回 null */
    suspend fun pause(ctx: Context): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val store = SessionStore(ctx)
            val prefs = Prefs(ctx)
            if (!store.active || store.paused) return@withLock "当前不能暂停"
            if (prefs.pausesLeft() <= 0) return@withLock "今天的暂停次数已经用完了"
            val now = System.currentTimeMillis()
            store.remainingAtPause = (store.endAt - now).coerceAtLeast(0)
            store.pauseEndsAt = now + prefs.pauseMinutes * 60_000L
            store.paused = true
            store.pausesUsed = store.pausesUsed + 1
            prefs.usePause()
            scheduleEndAlarm(ctx, store.pauseEndsAt + store.remainingAtPause)
            null
        }
    }

    suspend fun resume(ctx: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val store = SessionStore(ctx)
            if (!store.active || !store.paused) return@withLock
            val now = System.currentTimeMillis()
            store.endAt = now + store.remainingAtPause
            store.paused = false
            scheduleEndAlarm(ctx, store.endAt)
        }
    }

    /** 每秒调用：处理暂停自动结束、倒计时结束 */
    suspend fun tick(ctx: Context) {
        val store = SessionStore(ctx)
        if (!store.active) return
        val now = System.currentTimeMillis()
        if (store.paused && now >= store.pauseEndsAt) {
            mutex.withLock {
                if (store.paused) {
                    store.endAt = store.pauseEndsAt + store.remainingAtPause
                    store.paused = false
                }
            }
        }
        if (!store.paused && now >= store.endAt) finish(ctx, unlocked = false)
    }

    /** 紧急解锁：回答完三个问题后才能调用 */
    suspend fun emergencyUnlock(ctx: Context, a1: String, a2: String, a3: String): String? {
        val prefs = Prefs(ctx)
        val store = SessionStore(ctx)
        if (!store.active) return "当前没有在自习"
        if (prefs.unlocksLeft() <= 0) return "今天的解锁额度已经用完了"
        withContext(Dispatchers.IO) {
            AppDatabase.get(ctx).focus().insertUnlock(
                UnlockLog(
                    sessionId = store.sessionId, time = System.currentTimeMillis(),
                    answer1 = a1, answer2 = a2, answer3 = a3, remainingMs = store.remainingMs(),
                )
            )
        }
        prefs.useUnlock()
        finish(ctx, unlocked = true)
        return null
    }

    suspend fun finish(ctx: Context, unlocked: Boolean) = withContext(NonCancellable + Dispatchers.IO) {
        // NonCancellable：这里可能是从 FocusService 内部调用的，停服务会取消它的协程，恢复流程不能被打断
        var done = false
        mutex.withLock {
            val store = SessionStore(ctx)
            if (!store.active) return@withLock
            val now = System.currentTimeMillis()
            val focusedMs = focusedMsOf(store, now)
            val wasRoot = store.rootMode
            // 先标记结束，前台监控会自己停下
            store.active = false
            cancelEndAlarm(ctx)
            if (wasRoot || store.lockApplied) {
                _status.value = "正在恢复手机……"
                Lockdown.restore(ctx)
                _status.value = ""
            }
            val dao = AppDatabase.get(ctx).focus()
            dao.get(store.sessionId)?.let {
                dao.update(
                    it.copy(
                        endAt = now, focusedMs = focusedMs,
                        status = if (unlocked) "UNLOCKED" else "DONE",
                        pausesUsed = store.pausesUsed,
                    )
                )
            }
            store.clearSession()
            _finished.value = Finished((focusedMs / 60_000L).toInt(), unlocked)
            done = true
        }
        if (done) {
            ctx.stopService(Intent(ctx, FocusService::class.java))
            SoundEngine.stopAmbient()
            MusicPlayer.stop()
            // 正常完成时响一声，并把结束页亮出来
            if (!unlocked) {
                SoundEngine.chime()
                runCatching { openFocusScreen(ctx) }
            }
        }
    }

    /** App 启动 / 开机时调用：没有进行中的会话却还残留锁定，就恢复 */
    suspend fun recoverIfNeeded(ctx: Context) = withContext(Dispatchers.IO) {
        val store = SessionStore(ctx)
        if (store.active) {
            if (!store.paused && System.currentTimeMillis() >= store.endAt) {
                finish(ctx, unlocked = false)
            } else {
                ContextCompat.startForegroundService(ctx, Intent(ctx, FocusService::class.java))
            }
        } else if (store.lockApplied || store.suspendedPackages.isNotEmpty()) {
            Lockdown.restore(ctx)
        }
    }

    // —— 结束闹钟：即使服务被杀，到点也能自动解锁 ——
    private fun endIntent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 3001, Intent(ctx, SessionEndReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun scheduleEndAlarm(ctx: Context, at: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, endIntent(ctx))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, endIntent(ctx))
    }

    private fun cancelEndAlarm(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(endIntent(ctx))
    }
}

class SessionEndReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                FocusController.tick(app)
                // 还没到点（比如中途暂停过），确保服务在跑
                if (SessionStore(app).active) {
                    runCatching {
                        ContextCompat.startForegroundService(app, Intent(app, FocusService::class.java))
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
