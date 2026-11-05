package com.brickstudy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.brickstudy.app.data.AppDatabase
import com.brickstudy.app.data.Mistake
import com.brickstudy.app.data.Prefs
import com.brickstudy.app.data.SessionStore
import com.brickstudy.app.focus.FocusController
import com.brickstudy.app.review.Scheduler
import com.brickstudy.app.switchTab
import com.brickstudy.app.ui.theme.RedPen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val db = remember { AppDatabase.get(ctx) }
    val prefs = remember { Prefs(ctx) }
    val now = remember { System.currentTimeMillis() }
    val dueCount by remember { db.mistakes().observeDueCount(now) }.collectAsState(initial = 0)
    val all by remember { db.mistakes().observeAll() }.collectAsState(initial = emptyList())
    val todayStart = remember { Scheduler.dayStart(now, 0) }
    val sessions by remember { db.focus().observeSince(todayStart) }.collectAsState(initial = emptyList())
    var recentCareless by remember { mutableStateOf(emptyList<Mistake>()) }
    LaunchedEffect(all.size) { recentCareless = db.mistakes().recentCareless(3) }

    val focusedMin = sessions.sumOf { it.focusedMs } / 60_000
    val active = SessionStore(ctx).active

    Screen(
        title = SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(Date(now)),
        isTab = true,
        actions = { IconButton(onClick = { nav.navigate("settings") }) { Icon(Icons.Filled.Settings, "设置") } },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            if (prefs.examDate > 0 && prefs.examName.isNotBlank()) {
                val days = ((prefs.examDate - Scheduler.dayStart(now, 0)) / 86_400_000L).coerceAtLeast(0)
                Text("距离${prefs.examName}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row {
                    Text("$days", fontSize = 48.sp, fontWeight = FontWeight.Light,
                        color = MaterialTheme.colorScheme.primary)
                    Text(" 天", fontSize = 18.sp, modifier = Modifier.padding(top = 26.dp))
                }
                Gap()
            }

            // —— 今日复习 ——
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(if (dueCount > 0) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surface)
                    .padding(18.dp)
            ) {
                Text(
                    if (dueCount > 0) "今天有 $dueCount 道错题该复习了" else "今天的复习都完成了",
                    fontSize = 20.sp, fontWeight = FontWeight.Medium
                )
                Text(
                    "错题本共 ${all.size} 题，已掌握 ${all.count { it.mastered }} 题",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Gap()
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { nav.navigate("review") },
                        colors = ButtonDefaults.buttonColors(containerColor = RedPen)
                    ) { Text(if (dueCount > 0) "开始复习" else "加练几道") }
                    OutlinedButton(onClick = { nav.navigate("edit") }) { Text("拍错题") }
                }
            }
            Gap(16.dp)

            // —— 今日自习 ——
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable {
                        if (active) FocusController.openFocusScreen(ctx) else nav.switchTab("focus")
                    }
                    .padding(18.dp)
            ) {
                Text(if (active) "自习进行中，点这里回去" else "今天已专注 $focusedMin 分钟",
                    fontSize = 18.sp, fontWeight = FontWeight.Medium)
                Text("完成 ${sessions.count { it.status == "DONE" }} 次，中途解锁 ${sessions.count { it.status == "UNLOCKED" }} 次",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                    modifier = Modifier.padding(top = 4.dp))
            }

            Gap(16.dp)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface).padding(18.dp)
            ) {
                TodoList(
                    textColor = MaterialTheme.colorScheme.onSurface,
                    dimColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    accent = MaterialTheme.colorScheme.primary,
                    lineColor = MaterialTheme.colorScheme.outline,
                )
            }

            if (recentCareless.isNotEmpty()) {
                SectionTitle("最近的低级错误，别再犯")
                recentCareless.forEach { m ->
                    Row(Modifier.fillMaxWidth().clickable { nav.navigate("detail/${m.id}") }.padding(vertical = 6.dp)) {
                        Text(m.carelessType.ifBlank { "低级错误" }, color = RedPen, fontSize = 14.sp,
                            modifier = Modifier.padding(end = 10.dp))
                        Text(m.reasonNote.ifBlank { m.subject }, fontSize = 14.sp, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.padding(bottom = 24.dp))
        }
    }
}
