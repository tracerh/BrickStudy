package com.brickstudy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.Mistake
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.SessionStore
import com.brickstudy.app.focus.FocusController
import com.brickstudy.app.focus.FocusService
import com.brickstudy.app.review.Scheduler
import com.brickstudy.app.switchTab
import com.brickstudy.app.ui.theme.CheckGreen
import com.brickstudy.app.ui.theme.Lamp
import com.brickstudy.app.ui.theme.PenBlue
import com.brickstudy.app.ui.theme.RedPen
import com.brickstudy.app.ui.theme.StarGold
import com.brickstudy.app.ui.theme.StarGoldBg
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val db = remember { AppDatabase.get(ctx) }
    val prefs = remember { Prefs(ctx) }
    val resumeTick = rememberResumeTick()
    val now = remember(resumeTick) { System.currentTimeMillis() }
    val todayStart = remember(resumeTick) { Scheduler.dayStart(now, 0) }
    val streakSince = remember(resumeTick) { Scheduler.dayStart(now, -30) }

    val dueCount by remember(now) { db.mistakes().observeDueCount(now) }.collectAsState(initial = 0)
    val all by remember { db.mistakes().observeAll() }.collectAsState(initial = emptyList())
    val recentSessions by remember(streakSince) { db.focus().observeSince(streakSince) }.collectAsState(initial = emptyList())
    val reviewTimestamps by remember(streakSince) { db.mistakes().reviewTimestampsSince(streakSince) }.collectAsState(initial = emptyList())

    var recentCareless by remember { mutableStateOf(emptyList<Mistake>()) }
    LaunchedEffect(all.size, resumeTick) { recentCareless = db.mistakes().recentCareless(3) }

    val todaySessions = remember(recentSessions, todayStart) { recentSessions.filter { it.startAt >= todayStart } }
    val focusedMin = todaySessions.sumOf { it.focusedMs } / 60_000
    val store = remember { SessionStore(ctx) }
    val active = remember(resumeTick) { store.active }
    val activeRemaining = remember(resumeTick, active) { if (active) store.remainingMs() else 0L }

    // 计算连续学习天数（有专注记录或复习记录即算打卡）
    val streakDays = remember(recentSessions, reviewTimestamps, todayStart) {
        val activeDays = mutableSetOf<Long>()
        recentSessions.filter { it.focusedMs >= 60_000L || it.status == "DONE" }
            .forEach { activeDays.add(Scheduler.dayStart(it.startAt, 0)) }
        reviewTimestamps.forEach { activeDays.add(Scheduler.dayStart(it, 0)) }
        var streak = 0
        var cursor = if (todayStart in activeDays) 0 else -1
        while (cursor >= -30) {
            val d = Scheduler.dayStart(now, cursor)
            if (d in activeDays) {
                streak++
                cursor--
            } else break
        }
        streak
    }

    val masteredCount = all.count { it.mastered }
    val starredCount = all.count { it.starred }
    val masteryRatio = if (all.isEmpty()) 0f else masteredCount.toFloat() / all.size.toFloat()

    Screen(
        title = SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(Date(now)),
        subtitle = "黑砖自习室",
        isTab = true,
        actions = {
            IconButton(onClick = { nav.navigate("settings") }) {
                Icon(Icons.Filled.Settings, "设置")
            }
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // —— 考试倒计时横幅卡片 ——
            if (prefs.examDate > 0 && prefs.examName.isNotBlank()) {
                val days = ((prefs.examDate - todayStart) / 86_400_000L).coerceAtLeast(0)
                SurfaceCard(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                    padding = 16.dp,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "距离 ${prefs.examName}",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                            Text(
                                if (days == 0L) "就在今天，沉着应战" else "每天踏实砌好一块砖",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.65f),
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                "$days",
                                fontSize = 38.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                " 天",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                    }
                }
            }

            // —— 今日核心数据概览 ——
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    label = "今日待复习",
                    value = "$dueCount",
                    unit = "题",
                    accent = if (dueCount > 0) RedPen else CheckGreen,
                    modifier = Modifier.weight(1f),
                    onClick = { nav.navigate("review") },
                )
                StatTile(
                    label = "今日专注",
                    value = "$focusedMin",
                    unit = "分",
                    accent = PenBlue,
                    modifier = Modifier.weight(1f),
                    onClick = { if (active) FocusController.openFocusScreen(ctx) else nav.switchTab("focus") },
                )
                StatTile(
                    label = "连续学习",
                    value = "$streakDays",
                    unit = "天",
                    accent = StarGold,
                    modifier = Modifier.weight(1f),
                )
            }

            // —— 自习进行中高亮横幅 / 今日自习卡片 ——
            if (active) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFF14171A), Color(0xFF232018))))
                        .border(1.dp, Lamp.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        .clickable { FocusController.openFocusScreen(ctx) }
                        .padding(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("自习进行中", color = Lamp, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "剩余 ${FocusService.fmt(activeRemaining)} · 点此回到自习室",
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        Icon(AppIcons.Timer, null, tint = Lamp, modifier = Modifier.size(28.dp))
                    }
                }
            } else {
                SurfaceCard(
                    onClick = { nav.switchTab("focus") },
                    padding = 16.dp,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (focusedMin > 0) "今天已专注 $focusedMin 分钟" else "准备开始今天的第一场自习",
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "完成 ${todaySessions.count { it.status == "DONE" }} 次 · 中途解锁 ${todaySessions.count { it.status == "UNLOCKED" }} 次",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        Text(
                            "去自习 →",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // —— 今日错题复习卡片 ——
            SurfaceCard(
                containerColor = if (dueCount > 0) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
                else MaterialTheme.colorScheme.surface,
                borderColor = if (dueCount > 0) RedPen.copy(alpha = 0.28f) else MaterialTheme.colorScheme.outlineVariant,
                padding = 16.dp,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (dueCount > 0) "今天有 $dueCount 道错题待复习" else "今日复习任务已清空",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (starredCount > 0) {
                        TagPill("★ $starredCount", StarGoldBg, StarGold)
                    }
                }
                Text(
                    "错题本共 ${all.size} 题 · 已掌握 $masteredCount 题",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (all.isNotEmpty()) {
                    Gap(10.dp)
                    LinearProgressIndicator(
                        progress = { masteryRatio },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        color = CheckGreen,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
                Gap(14.dp)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { nav.navigate("review") },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = RedPen),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    ) { Text(if (dueCount > 0) "开始复习" else "随机加练") }
                    OutlinedButton(
                        onClick = { nav.navigate("edit") },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    ) { Text("拍错题") }
                    if (starredCount > 0) {
                        OutlinedButton(
                            onClick = { nav.navigate("review?mode=starred") },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(AppIcons.StarFilled, null, tint = StarGold, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("星标", color = StarGold)
                        }
                    }
                }
            }

            // —— 今日待办卡片 ——
            SurfaceCard(padding = 16.dp) {
                TodoList(
                    textColor = MaterialTheme.colorScheme.onSurface,
                    dimColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    accent = MaterialTheme.colorScheme.primary,
                    lineColor = MaterialTheme.colorScheme.outline,
                )
            }

            // —— 最近低级错误提醒 ——
            if (recentCareless.isNotEmpty()) {
                SurfaceCard(padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "最近的低级错误 · 别再踩坑",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "全部 →",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { nav.switchTab("careless") },
                        )
                    }
                    Gap(8.dp)
                    recentCareless.forEach { m ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { nav.navigate("detail/${m.id}") }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TagPill(
                                m.carelessType.ifBlank { "低级错误" },
                                MaterialTheme.colorScheme.secondaryContainer,
                                RedPen,
                            )
                            Text(
                                m.reasonNote.ifBlank { m.keyPoints.ifBlank { m.subject } },
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    unit: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    SurfaceCard(
        modifier = modifier,
        padding = 12.dp,
        onClick = onClick,
    ) {
        Text(label, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Gap(4.dp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = accent)
            Text(
                " $unit",
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
    }
}
