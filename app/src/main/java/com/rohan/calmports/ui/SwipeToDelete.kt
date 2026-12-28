package com.rohan.calmports.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Swiping left takes a row off the list: it follows the finger, and "Delete" brightens until letting go would do it. */
@Composable
fun SwipeToDelete(onDelete: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val x = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(0) }
    val delete by rememberUpdatedState(onDelete)
    fun far() = width * FAR
    Box(
        modifier.fillMaxWidth().clipToBounds().onSizeChanged { width = it.width }.draggable(
            rememberDraggableState { d -> scope.launch { x.snapTo((x.value + d).coerceIn(-width.toFloat(), 0f)) } },
            Orientation.Horizontal, enabled = enabled,
            onDragStopped = { speed ->
                if (width > 0 && (x.value <= -far() && speed < FLICK || speed < -FLICK && x.value < -far() / 3)) {
                    x.animateTo(-width.toFloat(), tween(140, easing = FastOutLinearInEasing))
                    delete()
                    // Still here a moment later means it could not be deleted, so the row comes back.
                    delay(1500)
                }
                x.animateTo(0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow))
            },
        ),
    ) {
        Text(
            "Delete", style = Type.Row, color = Calm.Text,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = Space.Side).graphicsLayer { alpha = if (width == 0) 0f else (-x.value / far()).coerceIn(0f, 1f).let { it * it } },
        )
        Box(Modifier.fillMaxWidth().graphicsLayer { translationX = x.value }.background(Calm.Black)) { content() }
    }
}

private const val FAR = 0.35f
private const val FLICK = 1200f
