package com.brickstudy.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 作业本配色：纸面底色、钢笔蓝墨水、红笔批改、绿色对勾 */
val Paper = Color(0xFFF3F5F4)
val Ink = Color(0xFF1E2A32)
val PenBlue = Color(0xFF24506B)
val RedPen = Color(0xFFC8372D)
val CheckGreen = Color(0xFF2F7D5B)
val Lamp = Color(0xFFF0B54A)

private val Light = lightColorScheme(
    primary = PenBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E4EC),
    onPrimaryContainer = Color(0xFF0D2A3A),
    secondary = RedPen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF6DAD6),
    onSecondaryContainer = Color(0xFF4A0F09),
    tertiary = CheckGreen,
    tertiaryContainer = Color(0xFFD3EBDF),
    background = Paper,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFE4E9E7),
    onSurfaceVariant = Color(0xFF55636B),
    outline = Color(0xFFB9C3C0),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9CC3D9),
    onPrimary = Color(0xFF0D2A3A),
    primaryContainer = Color(0xFF1E3D50),
    secondary = Color(0xFFF08B80),
    secondaryContainer = Color(0xFF5A1D17),
    tertiary = Color(0xFF8DCFB0),
    tertiaryContainer = Color(0xFF1C4A36),
    background = Color(0xFF121619),
    surface = Color(0xFF1A2024),
    surfaceVariant = Color(0xFF2A3236),
)

@Composable
fun BrickTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
