package com.brickstudy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.LinearProgressIndicator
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
import com.brickstudy.app.ui.theme.StarGold
import com.brickstudy.app.ui.theme.StarGoldBg
import kotlinx.coroutines.launch

@Composable
fun ReviewScreen(nav: NavHostController, mode: String = "due") {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.get(ctx) }
    val prefs = remember { Prefs(ctx) }
    var queue by remember { mutableStateOf<List<Mistake>?>(null) }
    var index by remember { mutableIntStateOf(0) }
    var revealed by remember { mutableStateOf(false) }
    var activeMode by remember { mutableStateOf(mode) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var doneCount by remember { mutableIntStateOf(0) }
    var masteredCount by remember { mutableIntStateOf(0) }
    var starredTotal by remember { mutableIntStateOf(0) }

    LaunchedEffect(mode) {
        starredTotal = db.mistakes().allStarred().size
        queue = when (mode) {
            "starred" -> db.mistakes().allStarred()
            else -> db.mistakes().due(System.currentTimeMillis())
        }
    }

    val list = queue
    val currentMistake = if (list != null && index < list.size) list[index] else null

    val title = when (activeMode) {
        "starred" -> "星标专练"
        "extra" -> "随机加练"
        else -> "今日复习"
    }

    Screen(
        title = title,
        subtitle = if (list != null && list.isNotEmpty() && index < list.size) "进度 ${index + 1} / ${list.size}" else null,
        onBack = { nav.popBackStack() },
        actions = {
            if (currentMistake != null) {
                StarButton(
                    starred = currentMistake.starred,
                    onClick = {
                        val toggled = !currentMistake.starred
                        scope.launch {
                            db.mistakes().setStarred(currentMistake.id, toggled)
                            queue = list?.mapIndexed { i, item ->
                                if (i == index) item.copy(starred = toggled) else item
                            }
                            starredTotal = (starredTotal + if (toggled) 1 else -1).coerceAtLeast(0)
                        }
                    },
                )
            }
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            when {
                list == null -> {
                    Gap(40.dp)
                    Text("正在准备复习题目……", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                index >= list.size -> {
                    Gap(24.dp)
                    SurfaceCard(padding = 24.dp) {
                        Text(
                            when {
                                list.isEmpty() && activeMode == "starred" -> "还没有星标错题"
                                list.isEmpty() -> "今天没有到期的错题"
                                else -> "这一轮复习完成！"
                            },
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Gap(8.dp)
                        Text(
                            if (list.isNotEmpty()) "本轮共复习 $doneCount 题，其中 $masteredCount 题已打钩掌握。"
                            else "今天的记忆任务已经清空，可以去自习室专注，或者随机抽几道巩固一下。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                        Gap(20.dp)
                        Button(
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            onClick = { nav.popBackStack() },
                        ) { Text("返回") }
                        Gap(8.dp)
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            onClick = {
                                scope.launch {
                                    val pool = db.mistakes().allUnmastered().filter { it.inReview }.shuffled().take(5)
                                    index = 0; revealed = false; activeMode = "extra"; doneCount = 0; masteredCount = 0
                                    queue = pool
                                }
                            },
                        ) { Text("随机加练 5 道未掌握的题") }
                        if (starredTotal > 0 && activeMode != "starred") {
                            Gap(8.dp)
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                                onClick = {
                                    scope.launch {
                                        val pool = db.mistakes().allStarred()
                                        index = 0; revealed = false; activeMode = "starred"; doneCount = 0; masteredCount = 0
                                        queue = pool
                                    }
                                },
                            ) { Text("★ 专练星标错题（$starredTotal 题）", color = StarGold) }
                        }
                    }
                }
                else -> {
                    val m = list[index]
                    LinearProgressIndicator(
                        progress = { (index + 1).toFloat() / list.size.toFloat() },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        color = if (activeMode == "starred") StarGold else RedPen,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Gap(12.dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TagPill(m.subject, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        if (m.starred) TagPill("★ 星标", StarGoldBg, StarGold)
                        if (m.careless) TagPill("低级错误", MaterialTheme.colorScheme.secondaryContainer, RedPen)
                        if (m.topic.isNotBlank()) TagPill(m.topic)
                    }
                    Gap(10.dp)

                    m.imageNames().forEach { name ->
                        MistakeImage(
                            name,
                            crop = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 440.dp)
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                                .clickable { viewing = name },
                        )
                    }
                    if (m.question.isNotBlank()) {
                        SurfaceCard(padding = 14.dp) {
                            Text(m.question, fontSize = 15.sp, lineHeight = 22.sp)
                        }
                        Gap(8.dp)
                    } else if (m.imageNames().isEmpty()) {
                        SurfaceCard(padding = 16.dp) {
                            Text(m.reasonNote.ifBlank { "（这道题没有照片）" }, fontSize = 16.sp, lineHeight = 24.sp)
                        }
                        Gap(8.dp)
                    }

                    if (!revealed) {
                        Text(
                            "先在脑海里复盘一遍解题思路与易错点，再翻开答案核对。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.5.sp,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                        Button(
                            onClick = { revealed = true },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = PenBlue),
                        ) { Text("查看我的错因与要点", fontSize = 15.sp) }
                    } else {
                        SurfaceCard(padding = 16.dp) {
                            Text(
                                "错因：${m.reasonType}" + if (m.careless) "（${m.carelessType}）" else "",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                            )
                            if (m.reasonNote.isNotBlank()) {
                                Gap(6.dp)
                                Text(m.reasonNote, fontSize = 14.sp, lineHeight = 21.sp)
                            }
                            if (m.keyPoints.isNotBlank()) {
                                Gap(12.dp)
                                Text("要点总结", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = PenBlue)
                                Gap(4.dp)
                                Text(m.keyPoints, fontSize = 14.sp, lineHeight = 22.sp)
                            }
                            if (m.aiSummary.isNotBlank()) {
                                Gap(12.dp)
                                Text("AI 要点", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = PenBlue)
                                Gap(4.dp)
                                Text(m.aiSummary, fontSize = 13.5.sp, lineHeight = 21.sp)
                            }
                        }
                        Gap(14.dp)
                        Text("这次回忆得怎么样？", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp)
                        Gap(8.dp)
                        val now = remember(index, revealed) { System.currentTimeMillis() }
                        val colors = listOf(RedPen, Color(0xFFB7791F), PenBlue, CheckGreen)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Scheduler.RATING_LABELS.forEachIndexed { r, label ->
                                val preview = remember(m.id, r, now) {
                                    Scheduler.previewIntervalLabel(m, r, prefs.algorithm, now)
                                }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val ts = System.currentTimeMillis()
                                            db.mistakes().update(Scheduler.review(m, r, prefs.algorithm, ts))
                                            db.mistakes().insertLog(ReviewLog(mistakeId = m.id, reviewedAt = ts, rating = r))
                                            doneCount++
                                            index++; revealed = false
                                        }
                                    },
                                    modifier = Modifier.weight(1f).height(54.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = colors[r]),
                                    contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp),
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text(preview, fontSize = 10.5.sp, color = Color(0xDDFFFFFF))
                                    }
                                }
                            }
                        }
                        Gap(10.dp)
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            onClick = {
                                scope.launch {
                                    val ts = System.currentTimeMillis()
                                    val reviewed = Scheduler.review(m, Scheduler.EASY, prefs.algorithm, ts)
                                    db.mistakes().update(reviewed.copy(mastered = true, masteredAt = ts, nextReviewAt = null))
                                    db.mistakes().insertLog(ReviewLog(mistakeId = m.id, reviewedAt = ts, rating = Scheduler.EASY))
                                    doneCount++; masteredCount++
                                    index++; revealed = false
                                }
                            },
                        ) { Text("✓ 已经彻底掌握，不再推送", color = CheckGreen, fontWeight = FontWeight.Medium) }
                    }
                    Gap(32.dp)
                }
            }
        }
    }
    viewing?.let { ImageViewer(it) { viewing = null } }
}
