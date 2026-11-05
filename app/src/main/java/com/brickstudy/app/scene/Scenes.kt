package com.brickstudy.app.scene

import android.content.Context
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.brickstudy.app.data.ImageStore
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** 一个学习场景：画面 + 默认背景音 */
data class Scene(
    val id: String,
    val name: String,
    val desc: String,
    val ambient: String,
    /** 场景的主色，用于按钮、进度环 */
    val accent: Color,
)

object Scenes {
    val ALL = listOf(
        Scene("rain", "雨天窗边", "雨落在玻璃上，远山起雾", "rain", Color(0xFFE9D7B5)),
        Scene("lamp", "深夜台灯", "月亮、星星和一盏暖灯", "night", Color(0xFFF0B54A)),
        Scene("forest", "森林小屋", "松林里有萤火虫", "forest", Color(0xFFCFE38A)),
        Scene("sea", "海边书房", "黄昏的海面慢慢起伏", "waves", Color(0xFFF6C9A0)),
        Scene("city", "城市夜景", "高楼的窗一盏盏亮着", "brown", Color(0xFFB9A6FF)),
        Scene("snow", "雪夜壁炉", "窗外下雪，屋里有火", "fire", Color(0xFFFFB27A)),
        Scene("brick", "纯黑砖", "什么都没有，最省电", "none", Color(0xFFF0B54A)),
    )

    fun get(id: String): Scene = ALL.firstOrNull { it.id == id } ?: ALL.first()

    // —— 自定义照片：每个场景可以换成自己的图 ——
    private fun photoFile(ctx: Context, id: String) =
        File(File(ctx.filesDir, "scenes").apply { mkdirs() }, "$id.jpg")

    fun photo(ctx: Context, id: String): File? = photoFile(ctx, id).takeIf { it.exists() }

    fun setPhoto(ctx: Context, id: String, uri: Uri): Boolean {
        val name = ImageStore.import(ctx, uri) ?: return false
        val src = ImageStore.file(ctx, name)
        val ok = runCatching { src.copyTo(photoFile(ctx, id), overwrite = true) }.isSuccess
        src.delete()
        return ok
    }

    fun clearPhoto(ctx: Context, id: String) { photoFile(ctx, id).delete() }
}

/** 动画时钟：约 30 帧/秒，关闭动画时停在 0 */
@Composable
fun rememberSceneTime(animated: Boolean): State<Float> {
    val t = remember { mutableFloatStateOf(0f) }
    if (animated) {
        LaunchedEffect(Unit) {
            val start = System.nanoTime()
            while (true) {
                t.floatValue = (System.nanoTime() - start) / 1_000_000_000f
                delay(33)
            }
        }
    }
    return t
}

/**
 * 场景背景。有自定义照片就用照片（慢慢推近）+ 天气层；
 * 没有就用代码画的插画。
 */
@Composable
fun SceneBackground(
    scene: Scene,
    modifier: Modifier = Modifier,
    photo: File? = null,
    animated: Boolean = true,
    photoVersion: Long = 0,
) {
    val time = rememberSceneTime(animated)
    val seeds = remember(scene.id) {
        val r = Random(scene.id.hashCode())
        List(160) { FloatArray(4) { r.nextFloat() } }
    }
    Box(modifier) {
        if (photo != null) {
            val zoom by if (animated) {
                rememberInfiniteTransition(label = "kenburns").animateFloat(
                    1f, 1.08f,
                    infiniteRepeatable(tween(40_000, easing = LinearEasing), RepeatMode.Reverse),
                    label = "zoom"
                )
            } else remember { mutableFloatStateOf(1f) }
            AsyncImage(
                model = ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                    .data(photo).memoryCacheKey("${photo.path}#$photoVersion")
                    .diskCacheKey("${photo.path}#$photoVersion").build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = zoom, scaleY = zoom),
            )
            Canvas(Modifier.fillMaxSize()) {
                val t = time.value
                when (scene.id) {
                    "rain" -> { rainStreaks(t, seeds, 0.22f); droplets(t, seeds) }
                    "snow" -> snowflakes(t, seeds)
                    "forest" -> fireflies(t, seeds)
                    "lamp" -> stars(t, seeds, 0.35f)
                }
                drawRect(Brush.verticalGradient(listOf(Color(0x22000000), Color(0x00000000), Color(0x88000000))))
            }
        } else {
            Canvas(Modifier.fillMaxSize()) {
                val t = time.value
                when (scene.id) {
                    "rain" -> drawRainWindow(t, seeds)
                    "lamp" -> drawLampNight(t, seeds)
                    "forest" -> drawForest(t, seeds)
                    "sea" -> drawSea(t, seeds)
                    "city" -> drawCity(t, seeds)
                    "snow" -> drawSnow(t, seeds)
                    else -> drawRect(Color.Black)
                }
                if (scene.id != "brick") vignette()
            }
        }
    }
}

// ==================== 绘制 ====================

private fun frac(x: Float) = x - kotlin.math.floor(x)

private fun DrawScope.vignette() {
    drawRect(
        Brush.radialGradient(
            listOf(Color.Transparent, Color(0x99000000)),
            center = Offset(size.width / 2, size.height / 2),
            radius = maxOf(size.width, size.height) * 0.75f,
        )
    )
}

private fun DrawScope.glow(center: Offset, radius: Float, color: Color) {
    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
}

/** 窗框：外框 + 一竖一横 */
private fun DrawScope.windowFrame(color: Color, vx: Float = 0.52f, hy: Float = 0.6f) {
    val w = size.width; val h = size.height
    val bar = minOf(w, h) * 0.022f
    drawRect(color, Offset(w * vx - bar / 2, 0f), Size(bar, h))
    drawRect(color, Offset(0f, h * hy - bar * 0.4f), Size(w, bar * 0.8f))
    val edge = bar * 1.4f
    drawRect(color, Offset.Zero, Size(w, edge))
    drawRect(color, Offset.Zero, Size(edge, h))
    drawRect(color, Offset(w - edge, 0f), Size(edge, h))
}

private fun DrawScope.ridge(baseY: Float, amp: Float, freq: Float, phase: Float, color: Color) {
    val p = Path()
    p.moveTo(0f, size.height)
    val steps = 48
    for (i in 0..steps) {
        val x = size.width * i / steps
        val y = size.height * (baseY - amp * (0.6f * sin(x / size.width * freq + phase) +
            0.4f * sin(x / size.width * freq * 2.7f + phase * 1.3f)))
        p.lineTo(x, y)
    }
    p.lineTo(size.width, size.height)
    p.close()
    drawPath(p, color)
}

private fun DrawScope.rainStreaks(t: Float, seeds: List<FloatArray>, alpha: Float) {
    val len = size.height * 0.035f
    for (i in 0 until 140) {
        val s = seeds[i]
        val speed = 0.55f + s[2] * 0.6f
        val y = frac(s[1] + t * speed) * (size.height + len * 2) - len
        val x = s[0] * size.width + y * 0.06f
        drawLine(
            Color.White.copy(alpha = alpha * (0.5f + s[3] * 0.5f)),
            Offset(x, y), Offset(x + len * 0.06f, y + len * (0.6f + s[3])),
            strokeWidth = 1.2f + s[3], cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.droplets(t: Float, seeds: List<FloatArray>) {
    val unit = minOf(size.width, size.height)
    for (i in 0 until 70) {
        val s = seeds[i + 80]
        val slide = if (s[2] > 0.8f) frac(s[1] + t * 0.02f * s[3]) else s[1]
        val c = Offset(s[0] * size.width, slide * size.height)
        val r = unit * (0.003f + s[3] * 0.006f)
        drawCircle(Color.White.copy(alpha = 0.22f), r, c)
        drawCircle(Color.White.copy(alpha = 0.45f), r * 0.35f, c + Offset(-r * 0.3f, -r * 0.3f))
    }
}

private fun DrawScope.stars(t: Float, seeds: List<FloatArray>, maxY: Float) {
    for (i in 0 until 80) {
        val s = seeds[i]
        val a = 0.25f + 0.75f * abs(sin(t * (0.6f + s[2] * 1.4f) + s[3] * 6f))
        drawCircle(
            Color.White.copy(alpha = a * 0.8f), 0.6f + s[3] * 1.6f,
            Offset(s[0] * size.width, s[1] * size.height * maxY)
        )
    }
}

private fun DrawScope.snowflakes(t: Float, seeds: List<FloatArray>) {
    val unit = minOf(size.width, size.height)
    for (i in 0 until 130) {
        val s = seeds[i]
        val y = frac(s[1] + t * (0.025f + s[2] * 0.05f)) * size.height
        val x = (s[0] + 0.02f * sin(t * (0.5f + s[2]) + s[3] * 6f)) * size.width
        drawCircle(Color.White.copy(alpha = 0.5f + s[3] * 0.4f), unit * (0.002f + s[3] * 0.004f), Offset(x, y))
    }
}

private fun DrawScope.fireflies(t: Float, seeds: List<FloatArray>) {
    val unit = minOf(size.width, size.height)
    for (i in 0 until 36) {
        val s = seeds[i]
        val x = (s[0] + 0.035f * sin(t * 0.35f * (0.5f + s[2]) + s[3] * 6f)) * size.width
        val y = (0.35f + s[1] * 0.6f + 0.03f * sin(t * 0.27f * (0.5f + s[3]) + s[2] * 5f)) * size.height
        val a = 0.2f + 0.8f * abs(sin(t * (0.4f + s[2]) + s[3] * 9f))
        glow(Offset(x, y), unit * 0.02f, Color(0xFFD9F27A).copy(alpha = 0.5f * a))
        drawCircle(Color(0xFFF4FFB8).copy(alpha = a), unit * 0.0035f, Offset(x, y))
    }
}

private fun DrawScope.drawRainWindow(t: Float, seeds: List<FloatArray>) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF66737B), Color(0xFF909CA2), Color(0xFF5A666C))))
    ridge(0.52f, 0.12f, 5f, 1.2f, Color(0xFF55636A).copy(alpha = 0.7f))
    drawRect(Brush.verticalGradient(
        0.3f to Color.Transparent, 0.48f to Color.White.copy(alpha = 0.22f), 0.62f to Color.Transparent
    ))
    ridge(0.66f, 0.08f, 7f, 3.1f, Color(0xFF3A464B).copy(alpha = 0.85f))
    // 湖面
    drawRect(Color(0xFF7D8B92).copy(alpha = 0.6f), Offset(0f, size.height * 0.72f), Size(size.width, size.height * 0.06f))
    ridge(0.82f, 0.05f, 11f, 0.4f, Color(0xFF253034))
    rainStreaks(t, seeds, 0.28f)
    droplets(t, seeds)
    windowFrame(Color(0xFF2A211A))
    // 窗台和台灯的暖光
    drawRect(Color(0xFF3A2A1E), Offset(0f, size.height * 0.88f), Size(size.width, size.height * 0.12f))
    glow(Offset(size.width * 0.16f, size.height * 0.78f), size.width * 0.45f, Color(0xFFFFC46B).copy(alpha = 0.45f))
}

private fun DrawScope.drawLampNight(t: Float, seeds: List<FloatArray>) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1122), Color(0xFF18203A), Color(0xFF1E2238))))
    stars(t, seeds, 0.6f)
    val unit = minOf(size.width, size.height)
    val moon = Offset(size.width * 0.74f, size.height * 0.2f)
    glow(moon, unit * 0.22f, Color(0xFFF3E9C6).copy(alpha = 0.25f))
    drawCircle(Color(0xFFF3E9C6), unit * 0.05f, moon)
    drawCircle(Color(0xFF18203A), unit * 0.045f, moon + Offset(unit * 0.022f, -unit * 0.012f))
    ridge(0.68f, 0.06f, 4f, 2f, Color(0xFF0E1426))
    windowFrame(Color(0xFF0A0C14), 0.5f, 0.55f)
    drawRect(Color(0xFF1A120C), Offset(0f, size.height * 0.8f), Size(size.width, size.height * 0.2f))
    val flick = 0.92f + 0.08f * sin(t * 1.7f)
    glow(Offset(size.width * 0.2f, size.height * 0.72f), size.width * 0.6f, Color(0xFFFFB347).copy(alpha = 0.5f * flick))
    drawCircle(Color(0xFFFFE2A8), unit * 0.018f, Offset(size.width * 0.2f, size.height * 0.68f))
}

private fun DrawScope.drawForest(t: Float, seeds: List<FloatArray>) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF1C3B34), Color(0xFF2B5446), Color(0xFF0C1A15))))
    glow(Offset(size.width * 0.6f, size.height * 0.3f), size.width * 0.5f, Color(0xFFBFE3C0).copy(alpha = 0.18f))
    val layers = listOf(
        Triple(0.55f, Color(0xFF2E5A4B), 0.09f),
        Triple(0.68f, Color(0xFF1D3E33), 0.12f),
        Triple(0.82f, Color(0xFF0E241C), 0.16f),
    )
    layers.forEachIndexed { li, (base, color, treeH) ->
        val count = 14 + li * 4
        for (i in 0..count) {
            val s = seeds[(i * 7 + li * 31) % seeds.size]
            val cx = size.width * (i + s[0] * 0.6f) / count
            val hgt = size.height * treeH * (0.7f + s[1] * 0.6f)
            val wid = hgt * 0.42f
            val baseY = size.height * base
            val p = Path().apply {
                moveTo(cx, baseY - hgt); lineTo(cx - wid / 2, baseY); lineTo(cx + wid / 2, baseY); close()
            }
            drawPath(p, color)
        }
        drawRect(color, Offset(0f, size.height * base), Size(size.width, size.height * (1 - base)))
    }
    fireflies(t, seeds)
    windowFrame(Color(0xFF15100B), 0.5f, 0.58f)
    glow(Offset(size.width * 0.85f, size.height * 0.85f), size.width * 0.35f, Color(0xFFFFB86B).copy(alpha = 0.3f))
}

private fun DrawScope.drawSea(t: Float, seeds: List<FloatArray>) {
    val horizon = 0.55f
    drawRect(Brush.verticalGradient(
        0f to Color(0xFF5F7FA8), 0.35f to Color(0xFFB7A8C2), horizon to Color(0xFFF2C29B),
        horizon + 0.001f to Color(0xFF5B7895), 1f to Color(0xFF1E3347)
    ))
    val sun = Offset(size.width * 0.62f, size.height * horizon)
    glow(sun, size.width * 0.35f, Color(0xFFFFD3A0).copy(alpha = 0.55f))
    drawCircle(Color(0xFFFFE6C4), minOf(size.width, size.height) * 0.05f, sun)
    // 海面波纹
    for (i in 0 until 14) {
        val k = i / 14f
        val y = size.height * (horizon + 0.01f + k * k * 0.42f)
        val amp = size.height * (0.002f + k * 0.006f)
        val p = Path()
        val steps = 40
        for (j in 0..steps) {
            val x = size.width * j / steps
            val yy = y + amp * sin(x / size.width * (18f - k * 10f) + t * (0.6f + k) + i)
            if (j == 0) p.moveTo(x, yy) else p.lineTo(x, yy)
        }
        drawPath(p, Color.White.copy(alpha = 0.10f + 0.08f * (1 - k)),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f + k * 2f))
    }
    // 太阳在海面的倒影
    for (i in 0 until 10) {
        val s = seeds[i]
        val y = size.height * (horizon + 0.02f + s[1] * 0.2f)
        val wob = sin(t * 1.3f + s[2] * 6f) * size.width * 0.01f
        drawLine(Color(0xFFFFE0B8).copy(alpha = 0.35f), Offset(sun.x - size.width * 0.04f * (1 - s[1]) + wob, y),
            Offset(sun.x + size.width * 0.04f * (1 - s[1]) + wob, y), strokeWidth = 2f)
    }
    windowFrame(Color(0xFF2B2018), 0.5f, 0.5f)
    drawRect(Color(0xFF3B2B1F), Offset(0f, size.height * 0.9f), Size(size.width, size.height * 0.1f))
}

private fun DrawScope.drawCity(t: Float, seeds: List<FloatArray>) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF110B28), Color(0xFF2B1D4E), Color(0xFF3A2556))))
    glow(Offset(size.width * 0.5f, size.height * 0.95f), size.width * 0.8f, Color(0xFFFF6FA8).copy(alpha = 0.18f))
    val n = 26
    val win = minOf(size.width, size.height) * 0.012f
    for (i in 0 until n) {
        val s = seeds[i]
        val bw = size.width / n * (0.8f + s[0] * 0.5f)
        val bx = size.width * i / n
        val bh = size.height * (0.2f + s[1] * 0.45f)
        val top = size.height - bh
        drawRect(Color(0xFF0A0815), Offset(bx, top), Size(bw, bh))
        var row = 0
        var y = top + win * 2
        while (y < size.height - win * 2) {
            var col = 0
            var x = bx + win
            while (x < bx + bw - win * 1.5f) {
                val h = ((i * 73 + row * 31 + col * 17) % 97) / 97f
                if (h > 0.45f) {
                    val flick = if (h > 0.93f) (0.4f + 0.6f * abs(sin(t * 0.8f + h * 20f))) else 1f
                    val c = if (h > 0.8f) Color(0xFFFFD58A) else Color(0xFFBFD7FF)
                    drawRect(c.copy(alpha = 0.55f * flick), Offset(x, y), Size(win, win * 1.3f))
                }
                x += win * 2.2f; col++
            }
            y += win * 2.6f; row++
        }
    }
    windowFrame(Color(0xFF07060C), 0.55f, 0.45f)
}

private fun DrawScope.drawSnow(t: Float, seeds: List<FloatArray>) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0E1C30), Color(0xFF253D5A), Color(0xFF3A5573))))
    ridge(0.62f, 0.07f, 4.5f, 0.7f, Color(0xFFC9D6E3).copy(alpha = 0.35f))
    ridge(0.76f, 0.05f, 7f, 2.2f, Color(0xFFE3ECF4).copy(alpha = 0.55f))
    snowflakes(t, seeds)
    windowFrame(Color(0xFF231812), 0.48f, 0.56f)
    drawRect(Color(0xFF2A1C14), Offset(0f, size.height * 0.86f), Size(size.width, size.height * 0.14f))
    val flick = 0.85f + 0.15f * sin(t * 3.1f) * sin(t * 1.7f)
    glow(Offset(size.width * 0.86f, size.height * 0.9f), size.width * 0.5f, Color(0xFFFF8E3C).copy(alpha = 0.45f * flick))
}
