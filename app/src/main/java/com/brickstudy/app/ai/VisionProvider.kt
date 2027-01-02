package com.brickstudy.app.ai

import android.util.Base64
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 通用 OpenAI 兼容多模态接口（/v1/chat/completions）。
 * 兼容 OpenAI、Gemini、阿里云百炼、硅基流动、智谱、OpenRouter、MiniMax、One-API / New-API 等。
 */
object VisionProvider : SummaryProvider {
    const val DEFAULT_BASE_URL = "https://api.openai.com/v1"
    const val DEFAULT_MODEL = "gpt-4o-mini"

    data class Preset(val label: String, val baseUrl: String, val model: String)

    val PRESETS = listOf(
        Preset("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
        Preset("Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash"),
        Preset("阿里云百炼", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-vl-plus"),
        Preset("硅基流动", "https://api.siliconflow.cn/v1", "Qwen/Qwen2.5-VL-72B-Instruct"),
        Preset("智谱", "https://open.bigmodel.cn/api/paas/v4", "glm-4v-flash"),
        Preset("OpenRouter", "https://openrouter.ai/api/v1", "google/gemini-2.5-flash"),
        Preset("MiniMax", "https://api.minimaxi.com/v1/text/chatcompletion_v2", "MiniMax-M4"),
    )

    @Volatile var baseUrl: String = DEFAULT_BASE_URL
    @Volatile var model: String = DEFAULT_MODEL
    @Volatile var token: String = ""

    override val name: String get() = model.ifBlank { "AI" }
    override val available: Boolean get() = token.isNotBlank() && baseUrl.isNotBlank() && model.isNotBlank()

    /** 把用户填写的 Base URL 智能规范为完整的 chat completions 请求地址 */
    fun resolveEndpoint(raw: String): String {
        val clean = raw.trim().trimEnd('/')
        if (clean.isEmpty()) return ""
        val lower = clean.lowercase()
        if (lower.endsWith("/chat/completions") || lower.endsWith("/chatcompletion_v2") || lower.contains("/chat/completions?")) {
            return clean
        }
        val versionSuffix = Regex("""/v\d+[a-z0-9_-]*$""", RegexOption.IGNORE_CASE)
        return when {
            versionSuffix.containsMatchIn(clean) || lower.endsWith("/openai") -> "$clean/chat/completions"
            else -> "$clean/v1/chat/completions"
        }
    }

    override suspend fun summarize(request: SummaryRequest): Result<String> =
        ask(request.images, AiRegistry.buildPrompt(request))

    /** 测试当前接口地址、模型与密钥是否可用 */
    suspend fun testConnection(): Result<String> =
        ask(emptyList(), "请只回复两个字：连接正常")

    suspend fun ask(images: List<File>, prompt: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(baseUrl.isNotBlank()) { "请先在设置填写接口地址（Base URL）" }
            require(model.isNotBlank()) { "请先在设置填写模型名称" }
            require(token.isNotBlank()) { "请先在设置填写 API Key" }
            val endpoint = resolveEndpoint(baseUrl)
            require(endpoint.startsWith("https://", true) || endpoint.startsWith("http://", true)) {
                "接口地址必须以 https:// 或 http:// 开头"
            }
            require(images.sumOf { it.length() } <= 8_000_000) { "请将本题图片缩小至合计 8 MB 以内" }

            val userContent: Any = if (images.isEmpty()) {
                prompt
            } else {
                val parts = JSONArray().put(
                    JSONObject()
                        .put("type", "text")
                        .put("text", prompt + " 图片看不清或缺少作答时说明缺少什么，不要猜测学生的错误。")
                )
                for (file in images) {
                    val mime = MimeTypeMap.getSingleton()
                        .getMimeTypeFromExtension(file.extension.lowercase()) ?: "image/jpeg"
                    val encoded = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                    parts.put(
                        JSONObject()
                            .put("type", "image_url")
                            .put("image_url", JSONObject().put("url", "data:$mime;base64,$encoded"))
                    )
                }
                parts
            }

            val body = JSONObject()
                .put("model", model.trim())
                .put(
                    "messages",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("content", userContent)
                    )
                )

            val conn = (URL(endpoint).openConnection() as HttpURLConnection)
            try {
                conn.requestMethod = "POST"
                conn.instanceFollowRedirects = true
                conn.connectTimeout = 15_000
                conn.readTimeout = 90_000
                conn.doOutput = true
                conn.setRequestProperty("Authorization", "Bearer ${token.trim()}")
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("Accept", "application/json")
                conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }

                val code = conn.responseCode
                val rawResp = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

                if (code !in 200..299) {
                    val detail = extractErrorMessage(rawResp)
                    error(if (detail.isNotBlank()) "请求失败（HTTP $code）：$detail" else "请求失败（HTTP $code），请检查接口地址、模型名、密钥或余额")
                }

                val result = JSONObject(rawResp)
                val baseStatus = result.optJSONObject("base_resp")?.optInt("status_code") ?: 0
                if (baseStatus != 0) {
                    val msg = result.optJSONObject("base_resp")?.optString("status_msg").orEmpty()
                    error("服务返回错误（$baseStatus）${if (msg.isNotBlank()) "：$msg" else ""}")
                }
                val errObj = result.optJSONObject("error")
                if (errObj != null) {
                    error(errObj.optString("message").ifBlank { "接口返回错误" })
                }

                val msgObj = result.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                val text = extractMessageContent(msgObj).trim()
                check(text.isNotBlank()) { "模型返回空结果，请重试" }
                text
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun extractErrorMessage(raw: String): String = runCatching {
        val obj = JSONObject(raw)
        obj.optJSONObject("error")?.optString("message").orEmpty()
            .ifBlank { obj.optString("message") }
            .ifBlank { obj.optJSONObject("base_resp")?.optString("status_msg").orEmpty() }
            .take(160)
    }.getOrDefault("")

    private fun extractMessageContent(msgObj: JSONObject): String {
        val raw = msgObj.opt("content") ?: return ""
        return when (raw) {
            is String -> raw
            is JSONArray -> buildString {
                for (i in 0 until raw.length()) {
                    val item = raw.optJSONObject(i) ?: continue
                    val t = item.optString("text")
                    if (t.isNotBlank()) append(t)
                }
            }
            else -> raw.toString()
        }
    }
}
