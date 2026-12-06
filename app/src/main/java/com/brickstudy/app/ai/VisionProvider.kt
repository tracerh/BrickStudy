package com.brickstudy.app.ai

import android.util.Base64
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

object VisionProvider : SummaryProvider {
    @Volatile var token = ""
    override val name = "MiniMax"
    override val available get() = token.isNotBlank()

    override suspend fun summarize(request: SummaryRequest) = ask(request.images, AiRegistry.buildPrompt(request))

    suspend fun ask(images: List<java.io.File>, prompt: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(available) { "请先在设置填写 API Key" }
            require(images.sumOf { it.length() } <= 8_000_000) { "请将本题图片缩小至合计 8 MB 以内" }
            val parts = JSONArray().put(JSONObject().put("type", "text").put("text", prompt +
                " 图片看不清或缺少作答时说明缺少什么，不要猜测学生的错误。"))
            for (file in images) {
                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "image/jpeg"
                val encoded = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                parts.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:$mime;base64,$encoded")))
            }
            val body = JSONObject().put("model", "MiniMax-M4").put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", parts)))
            val conn = URL("https://api.minimaxi.com/v1/text/chatcompletion_v2").openConnection() as HttpsURLConnection
            try {
                conn.requestMethod = "POST"
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15000
                conn.readTimeout = 90000
                conn.doOutput = true
                conn.setRequestProperty("Authorization", "Bearer $token")
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
                check(conn.responseCode in 200..299) { "分析失败（HTTP ${conn.responseCode}），请检查密钥、额度和网络" }
                val result = conn.inputStream.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
                val status = result.optJSONObject("base_resp")?.optInt("status_code") ?: 0
                check(status == 0) { "MiniMax 请求失败（服务代码 $status）" }
                result.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim().also {
                    check(it.isNotBlank()) { "模型返回空结果，请重试" }
                }
            } finally { conn.disconnect() }
        }
    }
}
