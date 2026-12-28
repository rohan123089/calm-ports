package com.rohan.calmports.apps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Swiping a page down to leave it. It follows the finger, then either goes or springs back. */
@Stable
internal class SwipeAwayState(private val scope: CoroutineScope, private val far: Float, private val go: () -> Unit) {
    /** How far the finger has pulled the page down, in pixels. */
    var pull by mutableFloatStateOf(0f)
        private set
    private var moving: Job? = null
    private var gone = false

    /** Moves with the finger; returns how much of [dy] it used. */
    fun drag(dy: Float): Float {
        if (gone) return dy
        moving?.cancel()
        val before = pull
        pull = (pull + dy).coerceAtLeast(0f)
        return pull - before
    }

    fun release(velocity: Float) {
        if (gone || pull <= 0f) return
        if (leaves(pull, velocity, far)) {
            gone = true
            go()
            return
        }
        moving?.cancel()
        moving = scope.launch {
            Animatable(pull).animateTo(0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), velocity) { pull = value.coerceAtLeast(0f) }
        }
    }

    val shown: Float get() = 1f - (pull / (far * 4f)).coerceIn(0f, 0.7f)

    /** For a list: only what it could not use, so a list scrolled partway goes back to its top first. */
    val scroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (source == NestedScrollSource.UserInput && available.y < 0f && pull > 0f) Offset(0f, drag(available.y)) else Offset.Zero

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (source == NestedScrollSource.UserInput && available.y > 0f) Offset(0f, drag(available.y)) else Offset.Zero

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (pull <= 0f) return Velocity.Zero
            release(available.y)
            return available
        }
    }

    companion object {
        /** Far enough, or a flick down. A flick back up always stays. */
        fun leaves(pull: Float, velocity: Float, far: Float): Boolean =
            velocity > -PullShelf.FLICK && (pull >= far || velocity > PullShelf.FLICK && pull >= far / 4)
    }
}

@Composable
internal fun rememberSwipeAway(go: () -> Unit): SwipeAwayState {
    val scope = rememberCoroutineScope()
    val far = with(LocalDensity.current) { 96.dp.toPx() }
    val current by rememberUpdatedState(go)
    return remember(far) { SwipeAwayState(scope, far) { current() } }
}

/** The whole page: slides and fades with the finger, and can be pulled from any part that does not scroll. */
@Composable
internal fun Modifier.swipesAway(state: SwipeAwayState): Modifier = graphicsLayer {
    // Half speed, so it feels held rather than loose.
    translationY = state.pull / 2f
    alpha = state.shown
}.nestedScroll(state.scroll).draggable(rememberDraggableState { state.drag(it) }, Orientation.Vertical, onDragStopped = { state.release(it) })
