package com.rohan.calmports.apps

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Swiping a page down to leave it. It stays under the finger, and on letting go it carries on off the screen at the speed
 * it was thrown, or springs back. [begin] runs once it is clear the page is being pulled, [go] when it is out of sight.
 */
@Stable
internal class SwipeAwayState(private val scope: CoroutineScope, private val far: Float, private val begin: () -> Unit, private val go: () -> Unit) {
    /** How far the page is down, in pixels. Read only while drawing, so moving it never lays anything out again. */
    var pull by mutableFloatStateOf(0f)
        private set
    var height = 0f
    private var moving: Job? = null
    private var gone = false
    private var begun = false

    // Timed here: the list moves with the page, so the speed it reports for itself is close to none.
    private val speed = VelocityTracker()
    private var lastMove = 0L

    /** Moves with the finger; returns how much of [dy] it used. */
    fun drag(dy: Float): Float {
        if (gone) return dy
        moving?.cancel()
        val before = pull
        if (before == 0f) speed.resetTracking()
        pull = (pull + dy).coerceIn(0f, height.coerceAtLeast(far))
        lastMove = SystemClock.uptimeMillis()
        speed.addPosition(lastMove, Offset(0f, pull))
        if (!begun && pull > far / 6) { begun = true; begin() }
        return pull - before
    }

    fun release() {
        begun = false
        if (gone || pull <= 0f) return
        // Held still before letting go is not a throw.
        val velocity = if (SystemClock.uptimeMillis() - lastMove > 60) 0f else speed.calculateVelocity().y
        gone = leaves(pull, velocity, far)
        moving?.cancel()
        moving = scope.launch {
            val page = Animatable(pull)
            if (gone) {
                // Aimed past the edge, so it is still moving when it leaves instead of slowing to a stop there.
                page.updateBounds(0f, height.coerceAtLeast(pull))
                page.animateTo(height * 1.15f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), velocity.coerceAtLeast(0f)) { pull = value }
                go()
            } else {
                page.animateTo(0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), velocity) { pull = value.coerceAtLeast(0f) }
            }
        }
    }

    /** How much of what is behind shows, 0 to 1. */
    val uncovered: Float get() = if (height <= 0f) 0f else (pull / height * 1.5f).coerceIn(0f, 1f)

    /** For a list: only what it could not use, so a list scrolled partway goes back to its top first. */
    val scroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (source == NestedScrollSource.UserInput && available.y < 0f && pull > 0f) Offset(0f, drag(available.y)) else Offset.Zero

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (source == NestedScrollSource.UserInput && available.y > 0f) Offset(0f, drag(available.y)) else Offset.Zero

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (pull <= 0f) return Velocity.Zero
            release()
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
internal fun rememberSwipeAway(begin: () -> Unit, go: () -> Unit): SwipeAwayState {
    val scope = rememberCoroutineScope()
    val far = with(LocalDensity.current) { 96.dp.toPx() }
    val nowBegin by rememberUpdatedState(begin)
    val nowGo by rememberUpdatedState(go)
    return remember(far) { SwipeAwayState(scope, far, { nowBegin() }, { nowGo() }) }
}

private val Corners = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** The whole page: slides with the finger, and can be pulled from any part that does not scroll. What is behind brightens as it goes. */
@Composable
internal fun Modifier.swipesAway(state: SwipeAwayState): Modifier = fillMaxSize()
    .onSizeChanged { state.height = it.height.toFloat() }
    // Touches stop here rather than reaching the page behind.
    .pointerInput(Unit) {}
    // Outside the part that moves, so the finger is measured against something that stays still.
    .nestedScroll(state.scroll)
    .draggable(rememberDraggableState { state.drag(it) }, Orientation.Vertical, onDragStopped = { state.release() })
    .drawBehind { drawRect(Color.Black, alpha = 1f - state.uncovered) }
    .graphicsLayer {
        translationY = state.pull
        shape = Corners
        clip = state.pull > 0f
    }
