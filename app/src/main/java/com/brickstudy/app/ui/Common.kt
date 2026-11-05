package com.brickstudy.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.brickstudy.app.data.ImageStore
import com.brickstudy.app.data.Mistake
import com.brickstudy.app.data.imageNames
import com.brickstudy.app.review.Scheduler
import com.brickstudy.app.ui.theme.CheckGreen
import com.brickstudy.app.ui.theme.RedPen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun fmtDate(ms: Long): String = SimpleDateFormat("M月d日", Locale.CHINA).format(Date(ms))
fun fmtDateTime(ms: Long): String = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(ms))

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 20.dp, bottom = 8.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChoiceChips(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(o) })
        }
    }
}

@Composable
fun MistakeImage(name: String, modifier: Modifier = Modifier, crop: Boolean = true) {
    val ctx = LocalContext.current
    AsyncImage(
        model = ImageStore.file(ctx, name),
        contentDescription = null,
        contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
        modifier = modifier,
    )
}

/** 错题列表的一行 */
@Composable
fun MistakeRow(m: Mistake, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val img = m.imageNames().firstOrNull()
        if (img != null) {
            MistakeImage(img, Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)))
        } else {
            Box(
                Modifier.size(64.dp).clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) { Text("无图", color = MaterialTheme.colorScheme.onSecondaryContainer, fontSize = 12.sp) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.subject, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (m.careless) m.carelessType.ifBlank { "低级错误" } else m.reasonType,
                    color = if (m.careless) RedPen else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
            val note = m.keyPoints.ifBlank { m.reasonNote }
            if (note.isNotBlank()) {
                Text(note, maxLines = 1, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                "${fmtDate(m.createdAt)}录入，${Scheduler.describe(m)}",
                fontSize = 12.sp,
                color = if (m.mastered) CheckGreen else MaterialTheme.colorScheme.outline
            )
        }
        if (m.mastered) Text("✓", color = CheckGreen, fontSize = 22.sp, modifier = Modifier.padding(start = 8.dp))
    }
}

/** 全屏看图，双指缩放 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageViewer(name: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 6f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }
                .clickable { onDismiss() }
        ) {
            MistakeImage(
                name, crop = false,
                modifier = Modifier.fillMaxSize().graphicsLayer(
                    scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y
                )
            )
        }
    }
}

/** 「－ 3 ＋」数字调节 */
@Composable
fun Stepper(label: String, value: Int, range: IntRange, enabled: Boolean = true, unit: String = "", onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        OutlinedButton(
            onClick = { onChange((value - 1).coerceIn(range)) }, enabled = enabled && value > range.first,
            modifier = Modifier.size(40.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
        ) { Text("－") }
        Text("$value$unit", Modifier.width(64.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        OutlinedButton(
            onClick = { onChange((value + 1).coerceIn(range)) }, enabled = enabled && value < range.last,
            modifier = Modifier.size(40.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
        ) { Text("＋") }
    }
}

@Composable
fun Gap(h: Dp = 12.dp) = Spacer(Modifier.size(h))

/** 统一的页面骨架：tab 页不再额外留底部导航栏的空白 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun Screen(
    title: String,
    onBack: (() -> Unit)? = null,
    isTab: Boolean = false,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    fab: @Composable () -> Unit = {},
    content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit,
) {
    androidx.compose.material3.Scaffold(
        contentWindowInsets = if (isTab) androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
        else androidx.compose.material3.ScaffoldDefaults.contentWindowInsets,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (onBack != null) {
                        androidx.compose.material3.IconButton(onClick = onBack) {
                            androidx.compose.material3.Icon(
                                Icons.AutoMirrored.Filled.ArrowBack, "返回"
                            )
                        }
                    }
                },
                actions = actions,
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
            )
        },
        floatingActionButton = fab,
        content = content,
    )
}
