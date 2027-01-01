package com.brickstudy.app.review

import com.brickstudy.app.data.Mistake
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * 两套遗忘曲线算法。每次复习两套状态都更新，
 * 只有「当前选用的算法」决定 nextReviewAt，所以随时可以切换。
 */
object Scheduler {
    /** 固定艾宾浩斯间隔（天）：第 n 轮复习后，隔 EB[n] 天再复习 */
    val EB_INTERVALS = intArrayOf(1, 2, 4, 7, 15, 30)

    const val FORGOT = 0
    const val FUZZY = 1
    const val GOOD = 2
    const val EASY = 3
    val RATING_LABELS = listOf("忘了", "模糊", "记得", "很熟")

    private const val DAY = 24L * 60 * 60 * 1000

    /** 把「几天后」换算成那一天的凌晨 4 点，这样当天任何时候打开都算到期 */
    fun dayStart(base: Long, plusDays: Int): Long {
        val c = Calendar.getInstance().apply {
            timeInMillis = base
            // 凌晨 4 点前算前一天
            if (get(Calendar.HOUR_OF_DAY) < 4) add(Calendar.DAY_OF_YEAR, -1)
            set(Calendar.HOUR_OF_DAY, 4)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, plusDays)
        }
        return c.timeInMillis
    }

    private fun ebNext(base: Long, stage: Int): Long? =
        if (stage >= EB_INTERVALS.size) null else dayStart(base, EB_INTERVALS[stage])

    private fun smNext(base: Long, reps: Int, interval: Double): Long =
        dayStart(base, if (reps == 0) 1 else interval.roundToInt().coerceIn(1, 365))

    /** 新录入的错题 */
    fun initial(m: Mistake, algorithm: String, now: Long = System.currentTimeMillis()): Mistake =
        m.copy(
            ebStage = 0, smReps = 0, smInterval = 0.0, smEase = 2.5,
            nextReviewAt = if (m.inReview && !m.mastered) dayStart(now, 1) else null,
        )

    /** 一次复习打分后的新状态 */
    fun review(m: Mistake, rating: Int, algorithm: String, now: Long = System.currentTimeMillis()): Mistake {
        // —— 艾宾浩斯 ——
        val ebStage = when (rating) {
            FORGOT -> 0
            FUZZY -> m.ebStage
            GOOD -> m.ebStage + 1
            else -> m.ebStage + 2
        }.coerceAtMost(EB_INTERVALS.size)

        // —— SM-2 ——
        val q = when (rating) { FORGOT -> 1; FUZZY -> 3; GOOD -> 4; else -> 5 }
        var reps = m.smReps
        var interval = m.smInterval
        if (q < 3) {
            reps = 0
            interval = 1.0
        } else {
            reps += 1
            interval = when (reps) {
                1 -> 1.0
                2 -> 6.0
                else -> (interval * m.smEase).coerceAtMost(365.0)
            }
        }
        val ease = (m.smEase + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02))).coerceAtLeast(1.3)

        val next = if (algorithm == "SM2") smNext(now, reps, interval) else ebNext(now, ebStage)
        return m.copy(
            ebStage = ebStage, smReps = reps, smInterval = interval, smEase = ease,
            lastReviewAt = now, reviewCount = m.reviewCount + 1, nextReviewAt = next,
        )
    }

    /** 切换算法或取消「已掌握」时，按当前算法重新计算下次复习时间 */
    fun recompute(m: Mistake, algorithm: String, now: Long = System.currentTimeMillis()): Mistake {
        if (m.mastered || !m.inReview) return m.copy(nextReviewAt = null)
        val base = m.lastReviewAt ?: m.createdAt
        val next = if (algorithm == "SM2") smNext(base, m.smReps, m.smInterval)
        else ebNext(base, m.ebStage)
        // 已经过期很久的，最早安排到今天
        return m.copy(nextReviewAt = next?.let { maxOf(it, dayStart(now, 0)) })
    }

    /** 预览打某个分后，下次大概多久再复习（给按钮副标题用） */
    fun previewIntervalLabel(m: Mistake, rating: Int, algorithm: String, now: Long = System.currentTimeMillis()): String {
        val next = review(m, rating, algorithm, now).nextReviewAt ?: return "已结轮"
        val days = ((next - dayStart(now, 0)) / DAY).toInt().coerceAtLeast(1)
        return when {
            days <= 1 -> "明天"
            else -> "${days}天后"
        }
    }

    /** 给 UI 用的状态描述 */
    fun describe(m: Mistake, now: Long = System.currentTimeMillis()): String = when {
        m.mastered -> "已掌握"
        !m.inReview -> "不参与复习"
        m.nextReviewAt == null -> "复习轮次已完成，可以打钩"
        m.nextReviewAt <= now -> "今天待复习"
        else -> {
            val days = ((m.nextReviewAt - dayStart(now, 0)) / DAY).toInt()
            if (days <= 1) "明天复习" else "${days} 天后复习"
        }
    }
}
