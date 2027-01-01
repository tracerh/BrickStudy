package com.brickstudy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.brickstudy.app.review.Scheduler
import com.brickstudy.app.ui.theme.RedPen
import kotlinx.coroutines.launch

/** 低级错误专栏：按类型统计，看看自己最常在哪里翻车 */
@Composable
fun CarelessScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val db = remember { AppDatabase.get(ctx) }
    val scope = rememberCoroutineScope()
    val resumeTick = rememberResumeTick()
    val all by remember { db.mistakes().observeCareless() }.collectAsState(initial = emptyList())
    var filter by remember { mutableStateOf<String?>(null) }

    val byType = all.groupingBy { it.carelessType.ifBlank { "其他" } }.eachCount()
        .entries.sortedByDescending { it.value }
    val maxCount = byType.maxOfOrNull { it.value } ?: 1
    val weekAgo = remember(resumeTick) { Scheduler.dayStart(System.currentTimeMillis(), -6) }
    val thisWeek = all.count { it.createdAt >= weekAgo }
    val topType = byType.firstOrNull()
    val shown = all.filter { filter == null || it.carelessType.ifBlank { "其他" } == filter }

    Screen(
        title = "低级错误",
        subtitle = "把白丢的分全部捡回来",
        isTab = true,
        fab = {
            ExtendedFloatingActionButton(
                onClick = { nav.navigate("edit?careless=true") },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("记一笔") },
                containerColor = RedPen,
                contentColor = Color.White,
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                SurfaceCard(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                    borderColor = RedPen.copy(alpha = 0.25f),
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${all.size}", fontSize = 40.sp, fontWeight = FontWeight.SemiBold, color = RedPen)
                        Text(
                            " 次累计 · 最近 7 天 $thisWeek 次",
                            modifier = Modifier.padding(bottom = 8.dp, start = 6.dp),
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        if (topType != null) "最高频坑点：「${topType.key}」（共 ${topType.value} 次）。自习前会自动提醒你留意。"
                        else "会丢的分，其实都是能拿到的分。每次犯了都记一笔，比多刷十道题有用。",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 19.sp,
                    )
                }
            }

            if (byType.isNotEmpty()) {
                item {
                    SurfaceCard(padding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("类型分布（点击可筛选）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            if (filter != null) {
                                Text(
                                    "清除筛选",
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { filter = null },
                                )
                            }
                        }
                        Gap(8.dp)
                        byType.forEach { (type, count) ->
                            val selected = filter == type
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { filter = if (selected) null else type }
                                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                                    .padding(vertical = 6.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(type, Modifier.width(106.dp), fontSize = 13.5.sp, maxLines = 1)
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth(count.toFloat() / maxCount)
                                            .height(10.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(RedPen.copy(alpha = if (selected) 1f else 0.72f)),
                                    )
                                }
                                Text(
                                    "$count",
                                    Modifier.width(34.dp).padding(start = 8.dp),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }

            if (all.isEmpty()) {
                item {
                    SurfaceCard(padding = 24.dp) {
                        Text("还没有低级错误记录", fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                        Gap(6.dp)
                        Text(
                            "抄错数字、漏看条件、单位写错、答题卡涂错……随时点右下角记一笔，考前和自习前翻一翻。",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 20.sp,
                        )
                    }
                }
            }

            items(shown, key = { it.id }) { m ->
                MistakeRow(
                    m = m,
                    onToggleStar = { scope.launch { db.mistakes().setStarred(m.id, !m.starred) } },
                    onClick = { nav.navigate("detail/${m.id}") },
                )
            }
            item { Spacer(Modifier.height(88.dp)) }
        }
    }
}
