package com.brickstudy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.Mistake
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.ReviewLog
import com.brickstudy.app.data.imageNames
import com.brickstudy.app.review.Scheduler
import com.brickstudy.app.ui.theme.CheckGreen
import com.brickstudy.app.ui.theme.PenBlue
import com.brickstudy.app.ui.theme.RedPen
import kotlinx.coroutines.launch

@Composable
fun ReviewScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.get(ctx) }
    val prefs = remember { Prefs(ctx) }
    var queue by remember { mutableStateOf<List<Mistake>?>(null) }
    var index by remember { mutableIntStateOf(0) }
    var revealed by remember { mutableStateOf(false) }
    var extra by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var doneCount by remember { mutableIntStateOf(0) }
    var masteredCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) { queue = db.mistakes().due(System.currentTimeMillis()) }

    val list = queue
    Screen(
        title = if (extra) "加练" else "今日复习",
        onBack = { nav.popBackStack() },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            when {
                list == null -> Text("加载中……")
                index >= list.size -> {
                    Gap(40.dp)
                    Text(
                        if (list.isEmpty()) "今天没有到期的错题" else "这一轮复习完了",
                        fontSize = 22.sp, fontWeight = FontWeight.Medium
                    )
                    if (list.isNotEmpty()) {
                        Text("复习 $doneCount 题，其中 $masteredCount 题打钩掌握",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                    Gap(24.dp)
                    OutlinedButton(onClick = {
                        scope.launch {
                            // 从未掌握的题里随机抽 5 道提前复习
                            val pool = db.mistakes().allUnmastered().filter { it.inReview }.shuffled().take(5)
                            index = 0; revealed = false; extra = true
                            queue = pool
                        }
                    }) { Text("再随机抽 5 道未掌握的题") }
                    Gap(8.dp)
                    Button(onClick = { nav.popBackStack() }) { Text("返回") }
                }
                else -> {
                    val m = list[index]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1} / ${list.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("  ${m.subject}", fontWeight = FontWeight.Medium)
                        if (m.careless) Text("  低级错误", color = RedPen)
                    }
                    Gap(8.dp)
                    m.imageNames().forEach { name ->
                        MistakeImage(
                            name, crop = false,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(10.dp)).clickable { viewing = name }
                        )
                    }
                    if (m.imageNames().isEmpty()) {
                        Text(m.reasonNote.ifBlank { "（这条没有照片）" }, fontSize = 18.sp)
                    }

                    if (!revealed) {
                        Text("先在脑子里过一遍这道题，再看自己当时写的要点。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                            modifier = Modifier.padding(vertical = 8.dp))
                        Button(
                            onClick = { revealed = true }, modifier = Modifier.fillMaxWidth().height(48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = PenBlue)
                        ) { Text("看我的错因和要点") }
                    } else {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface).padding(14.dp)
                        ) {
                            Text("错因：${m.reasonType}" + if (m.careless) "（${m.carelessType}）" else "",
                                fontWeight = FontWeight.Medium)
                            if (m.reasonNote.isNotBlank()) Text(m.reasonNote, modifier = Modifier.padding(top = 4.dp))
                            if (m.keyPoints.isNotBlank()) {
                                Text("要点", fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 10.dp))
                                Text(m.keyPoints, lineHeight = 22.sp)
                            }
                            if (m.aiSummary.isNotBlank()) {
                                Text("AI 要点", fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 10.dp))
                                Text(m.aiSummary, lineHeight = 22.sp)
                            }
                        }
                        Gap()
                        Text("这次你记得多少？", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                        Gap(6.dp)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val colors = listOf(RedPen, Color(0xFFB7791F), PenBlue, CheckGreen)
                            Scheduler.RATING_LABELS.forEachIndexed { r, label ->
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val now = System.currentTimeMillis()
                                            db.mistakes().update(Scheduler.review(m, r, prefs.algorithm, now))
                                            db.mistakes().insertLog(ReviewLog(mistakeId = m.id, reviewedAt = now, rating = r))
                                            doneCount++
                                            index++; revealed = false
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = colors[r]),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                                ) { Text(label) }
                            }
                        }
                        Gap()
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                scope.launch {
                                    val now = System.currentTimeMillis()
                                    val reviewed = Scheduler.review(m, Scheduler.EASY, prefs.algorithm, now)
                                    db.mistakes().update(reviewed.copy(mastered = true, masteredAt = now, nextReviewAt = null))
                                    db.mistakes().insertLog(ReviewLog(mistakeId = m.id, reviewedAt = now, rating = Scheduler.EASY))
                                    doneCount++; masteredCount++
                                    index++; revealed = false
                                }
                            }
                        ) { Text("✓ 已经熟了，以后不再推送", color = CheckGreen) }
                    }
                    Gap(32.dp)
                }
            }
        }
    }
    viewing?.let { ImageViewer(it) { viewing = null } }
}
