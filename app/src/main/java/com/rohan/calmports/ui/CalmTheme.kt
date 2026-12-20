package com.rohan.calmports.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Pure black, two greys, no accent colour: nothing here is meant to pull the eye. */
object Calm {
    val Black = Color(0xFF000000)
    val Text = Color(0xFFE6E6E6)
    val Quiet = Color(0xFF8A8A8A)
    val Line = Color(0xFF1F1F1F)
}

@Composable
fun CalmTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Calm.Black,
            surface = Calm.Black,
            onBackground = Calm.Text,
            onSurface = Calm.Text,
            primary = Calm.Text,
            onPrimary = Calm.Black,
            secondary = Calm.Quiet,
            outline = Calm.Line,
        ),
        content = content,
    )
}
