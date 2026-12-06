package com.brickstudy.app.scene

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

data class Scene(val id: String, val name: String, val desc: String, val ambient: String, val accent: Color)

object Scenes {
    val black = Scene("brick", "纯黑", "纯黑背景 · 专注计时", "none", Color(0xFFF0B54A))
}

@Composable
fun SceneBackground(modifier: Modifier) = Box(modifier.background(Color.Black))
