package com.brickstudy.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 作业本配色：纸面底色、钢笔蓝墨水、红笔批改、绿色对勾、暖金星标 */
val Paper = Color(0xFFF7F4EC)
val PaperCard = Color(0xFFFFFFFF)
val PaperElevated = Color(0xFFF1ECE1)
val Ink = Color(0xFF1A252C)
val PenBlue = Color(0xFF1F5D63)
val RedPen = Color(0xFFC83A30)
val CheckGreen = Color(0xFF2B7A57)
val Lamp = Color(0xFFF0B54A)
val StarGold = Color(0xFFE09F24)
val StarGoldBg = Color(0x22E09F24)
val WarmAmber = Color(0xFFD67E26)

private val Light = lightColorScheme(
    primary = PenBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD4EAE6),
    onPrimaryContainer = Color(0xFF0E2F34),
    secondary = RedPen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF8DDD9),
    onSecondaryContainer = Color(0xFF4E120C),
    tertiary = CheckGreen,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD4EDE1),
    onTertiaryContainer = Color(0xFF0D3825),
    background = Paper,
    onBackground = Ink,
    surface = PaperCard,
    onSurface = Ink,
    surfaceVariant = PaperElevated,
    onSurfaceVariant = Color(0xFF56656E),
    outline = Color(0xFFD8D2C5),
    outlineVariant = Color(0xFFE7E2D7),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8CC5CC),
    onPrimary = Color(0xFF0B2A2E),
    primaryContainer = Color(0xFF1B3F44),
    onPrimaryContainer = Color(0xFFD0ECEF),
    secondary = Color(0xFFF08B80),
    onSecondary = Color(0xFF4B110B),
    secondaryContainer = Color(0xFF54201A),
    onSecondaryContainer = Color(0xFFFFDAD5),
    tertiary = Color(0xFF8AD1B0),
    onTertiary = Color(0xFF0B3523),
    tertiaryContainer = Color(0xFF1A4733),
    onTertiaryContainer = Color(0xFFCFF3E2),
    background = Color(0xFF101417),
    onBackground = Color(0xFFECEAE4),
    surface = Color(0xFF181E22),
    onSurface = Color(0xFFECEAE4),
    surfaceVariant = Color(0xFF232B30),
    onSurfaceVariant = Color(0xFF9EAAB0),
    outline = Color(0xFF343E44),
    outlineVariant = Color(0xFF283136),
)

@Composable
fun BrickTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
