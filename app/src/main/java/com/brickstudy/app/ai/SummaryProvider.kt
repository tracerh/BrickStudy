package com.brickstudy.app.ai

import java.io.File

/**
 * AI 要点总结的预留接口。
 *
 * 以后要接入时：
 * 1. 新建一个类实现 [SummaryProvider]（例如调用 OpenAI 兼容接口、Claude API 等支持识图的模型）；
 * 2. 在 [AiRegistry.provider] 里换成你的实现；
 * 3. 设置页会自动显示为「已接入」，错题编辑页的「AI 总结要点」按钮就能用了。
 *
 * 注意：要做的是「针对这道题的要点总结」，不是讲解题目——提示词里写清楚
 * 「学生已经订正完毕，只需提炼考点、易错点和这道题给出的提醒」。
 */
interface SummaryProvider {
    val name: String
    val available: Boolean

    suspend fun summarize(request: SummaryRequest): Result<String>
}

data class SummaryRequest(
    val images: List<File>,
    val subject: String,
    val reasonType: String,
    val reasonNote: String,
    val careless: Boolean,
)

/** 默认实现：未接入 */
object NoSummaryProvider : SummaryProvider {
    override val name = "未接入"
    override val available = false
    override suspend fun summarize(request: SummaryRequest): Result<String> =
        Result.failure(UnsupportedOperationException("还没有接入 AI 模型"))
}

object AiRegistry {
    /** 接入 AI 时只改这一行 */
    var provider: SummaryProvider = NoSummaryProvider

    /** 推荐的提示词，接入时可以直接用 */
    fun buildPrompt(r: SummaryRequest): String = buildString {
        appendLine("下面的图片是一道${r.subject}错题，学生已经自己订正完毕，不需要你讲解解题过程。")
        appendLine("学生标记的错因：${r.reasonType}。${r.reasonNote}")
        if (r.careless) appendLine("学生认为这是一次低级错误。")
        appendLine("请用不超过 120 字，分条给出：1. 这道题考查的核心要点；2. 容易出错的地方；3. 下次遇到同类题的一句提醒。")
    }
}
