package com.rohan.calmports.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Pure black, two greys, no accent colour: nothing here is meant to pull the eye. */
object Calm {
    val Black = Color(0xFF000000)
    val Text = Color(0xFFE6E6E6)
    val Quiet = Color(0xFF8A8A8A)
    val Line = Color(0xFF1F1F1F)
    /** Something that is there but cannot be used just now. */
    val Dim = Color(0xFF4A4A4A)
    /** Only the day dots use it, for an hour lost to a distracting app. */
    val Red = Color(0xFFD64545)
}

/** The one type scale. Colour is chosen where the text is drawn. */
object Type {
    val Clock = TextStyle(fontSize = 56.sp, fontWeight = FontWeight.Light, lineHeight = 60.sp)
    val Title = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, lineHeight = 28.sp)
    val Row = TextStyle(fontSize = 18.sp, lineHeight = 24.sp)
    val Detail = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)
    val Label = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 1.sp)
}

object Space {
    /** Left and right margin of every screen. */
    val Side = 24.dp
    /** Smallest height of anything you can tap. */
    val Touch = 48.dp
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
    ) {
        CompositionLocalProvider(LocalTextStyle provides Type.Row.copy(color = Calm.Text), content = content)
    }
}
