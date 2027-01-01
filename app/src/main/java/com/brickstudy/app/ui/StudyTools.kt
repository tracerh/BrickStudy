package com.brickstudy.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brickstudy.app.ai.VisionProvider
import com.brickstudy.app.data.*
import com.brickstudy.app.review.Scheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private fun jsonOnly(text: String) = text.substringAfterLast("</think>").trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()

@Composable
internal fun VariantExercise(m: Mistake) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var exercise by remember(m.id) { mutableStateOf<Pair<String,String>?>(null) }
    var answer by remember(m.id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    OutlinedButton(enabled = !busy && VisionProvider.available, onClick = {
        busy = true; error = ""; answer = false
        scope.launch {
            try {
                val prompt = "为这道${m.subject}错题出一道同知识点但条件不同的新题。仅返回 JSON 对象，question 是题干，answer 是答案和简析。原题：${m.question}，知识点：${m.topic}，错因：${m.reasonNote}"
                val obj = JSONObject(jsonOnly(VisionProvider.ask(m.imageNames().map { ImageStore.file(ctx,it) }, prompt).getOrThrow()))
                exercise = obj.getString("question") to obj.getString("answer")
            } catch (e: Exception) { error = e.localizedMessage ?: "生成失败，请重试" }
            finally { busy = false }
        }
    }) { Text(if (busy) "正在出题…" else if (VisionProvider.available) "生成一道同类变式" else "填写 AI 密钥后可生成变式") }
    exercise?.let { (q, a) ->
        Gap(8.dp)
        Text(q, fontSize = 14.sp, lineHeight = 22.sp)
        TextButton(onClick = { answer = !answer }) { Text(if (answer) "收起答案" else "查看答案与简析") }
        if (answer) Text(a, fontSize = 14.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (error.isNotBlank()) Text(error, color = com.brickstudy.app.ui.theme.RedPen, fontSize = 13.sp)
}

private data class Part(val question: String, val topic: String, val box: List<Double>)

@Composable
internal fun PageImport(name: String, subject: String, folder: String, prefs: Prefs, db: AppDatabase, done: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var parts by remember(name) { mutableStateOf(emptyList<Part>()) }
    var chosen by remember(name) { mutableStateOf(emptySet<Int>()) }
    var busy by remember(name) { mutableStateOf(false) }
    var error by remember(name) { mutableStateOf("") }
    val source = ImageStore.file(ctx,name)
    OutlinedButton(enabled = VisionProvider.available && !busy, onClick = {
        busy = true; error = ""
        scope.launch {
            try {
                val result = VisionProvider.ask(listOf(source), "识别整页各道题。仅返回 JSON 数组，每项含 question（完整题干）、topic（一个具体知识点）、box（相对整张图从左到右、从上到下的 [左,上,右,下] 坐标，范围0到1，包含图形）。").getOrThrow()
                val array = JSONArray(jsonOnly(result))
                require(array.length() in 1..80) { "未识别到有效的题目列表" }
                parts = (0 until array.length()).map { i ->
                    val row = array.getJSONObject(i)
                    val box = row.getJSONArray("box")
                    val coords = (0..3).map { box.getDouble(it) }
                    require(coords.all { it in 0.0..1.0 } && coords[2]>coords[0] && coords[3]>coords[1]) { "题目边界无效，请重新识别" }
                    Part(row.getString("question"),row.optString("topic"),coords)
                }
                chosen = parts.indices.toSet()
            } catch (e: Exception) { error = e.localizedMessage ?: "识别失败" }
            finally { busy = false }
        }
    }) { Text(if (busy) "处理中…" else "发送整页并识别各题") }
    parts.forEachIndexed { i, part ->
        TextButton(enabled = !busy, onClick = { chosen = if (i in chosen) chosen - i else chosen + i }) {
            Text("${if (i in chosen) "☑" else "□"} ${part.question}")
        }
    }
    if (parts.isNotEmpty()) Button(enabled = chosen.isNotEmpty() && !busy, onClick = {
        val rows = chosen.sorted().map(parts::get)
        busy = true; error = ""
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val page = requireNotNull(BitmapFactory.decodeFile(source.path)) { "原图无法读取" }
                    val created = mutableListOf<String>()
                    try {
                        val mistakes = rows.map { part ->
                            val (l,t,r,b) = part.box
                            val x = (l*page.width).toInt().coerceIn(0,page.width-1)
                            val y = (t*page.height).toInt().coerceIn(0,page.height-1)
                            val tile = Bitmap.createBitmap(page,x,y,((r*page.width).toInt()-x).coerceIn(1,page.width-x),((b*page.height).toInt()-y).coerceIn(1,page.height-y))
                            val file = "${UUID.randomUUID()}.jpg"
                            created.add(file)
                            try { ImageStore.file(ctx,file).outputStream().use { check(tile.compress(Bitmap.CompressFormat.JPEG,90,it)) } }
                            finally { if (tile !== page) tile.recycle() }
                            Scheduler.initial(Mistake(subject=subject,folder=folder,images=file,question=part.question,topic=part.topic,reasonType="待整理",reasonNote="",careless=false,carelessType="",keyPoints=""), prefs.algorithm)
                        }
                        db.mistakes().insertBatch(mistakes)
                    } catch (e: Exception) { ImageStore.delete(ctx,created); throw e }
                    finally { page.recycle() }
                }
                done()
            } catch(e: Exception) { error = e.localizedMessage ?: "保存失败" }
            finally { busy = false }
        }
    }) { Text("将选中的 ${chosen.size} 道题分别存入错题本") }
    if (error.isNotEmpty()) Text(error)
}
