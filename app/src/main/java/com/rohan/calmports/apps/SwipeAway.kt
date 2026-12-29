package com.rohan.calmports.apps

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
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
import kotlin.math.exp

/**
 * Swiping a page down to leave it. It stays under the finger, and on letting go it carries on off the screen at the speed
 * it was thrown, or springs back. [begin] runs once it is clear the page is being pulled, [go] when it is out of sight and
 * [clear] has finished. With [rises] the page comes up from the bottom first.
 */
@Stable
internal class SwipeAwayState(private val scope: CoroutineScope, private val far: Float, private val begin: () -> Unit, private val clear: suspend () -> Unit, private val go: () -> Unit, rises: Boolean = false) {
    /** How far the page is down, in pixels. Read only while drawing, so moving it never lays anything out again. */
    var pull by mutableFloatStateOf(0f)
        private set
    /** How much of the page is still to come up, 1 to 0. A share of its height, so the very first frame is right too. */
    var rise by mutableFloatStateOf(if (rises) 1f else 0f)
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
        // Caught on its way up: carry on from there.
        if (rise > 0f) { pull = rise * height; rise = 0f }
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
        if (leaves(pull, velocity, far)) return slideOff(velocity)
        moving?.cancel()
        moving = scope.launch {
            Animatable(pull).animateTo(0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), velocity) { pull = value.coerceAtLeast(0f) }
        }
    }

    /** Leaves the same way without a finger, for Back. */
    fun leave() {
        if (gone) return
        if (rise > 0f) { pull = rise * height; rise = 0f }
        lastMove = SystemClock.uptimeMillis()
        begin()
        slideOff(0f)
    }

    /**
     * Carries on from the last touch, not from the next frame: starting over there holds the page still for a moment and then
     * makes it leap to catch up.
     */
    private fun slideOff(thrown: Float) {
        gone = true
        moving?.cancel()
        moving = scope.launch {
            var speed = thrown.coerceAtLeast(0f)
            var last = lastMove * 1_000_000
            val still = coroutineContext[MotionDurationScale]?.scaleFactor == 0f
            while (!still && pull < height) withFrameNanos { now ->
                val seconds = ((now - last) / 1e9f).coerceIn(0f, LONGEST)
                last = now
                speed = quicken(speed, height, seconds)
                pull = (pull + speed * seconds).coerceAtMost(height)
            }
            pull = height
            clear()
            go()
        }
    }

    /** Comes up from the bottom, if it was asked to. */
    suspend fun arrive() {
        if (rise <= 0f || moving != null) return
        val up = scope.launch { Animatable(rise).animateTo(0f, tween(260, easing = LinearOutSlowInEasing)) { rise = value } }
        moving = up
        up.join()
    }

    /** How far down a page of [tall] pixels is drawn. */
    fun down(tall: Float): Float = pull + rise * tall

    /** How much of what is behind a page of [tall] pixels shows, 0 to 1. */
    fun uncovered(tall: Float): Float = if (tall <= 0f) 0f else (down(tall) / tall * 1.5f).coerceIn(0f, 1f)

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
        /** The most one frame may move it by, in seconds, so a late frame is not a leap. */
        private const val LONGEST = 0.032f

        /** The speed after [seconds] more: a slow page gathers pace evenly, and a fast one keeps its own. */
        fun quicken(speed: Float, height: Float, seconds: Float): Float =
            speed + (height * 4.5f - speed).coerceAtLeast(0f) * (1f - exp(-seconds / 0.08f))

        /** Far enough, or a flick down. A flick back up always stays. */
        fun leaves(pull: Float, velocity: Float, far: Float): Boolean =
            velocity > -PullShelf.FLICK && (pull >= far || velocity > PullShelf.FLICK && pull >= far / 4)
    }
}

@Composable
internal fun rememberSwipeAway(begin: () -> Unit, clear: suspend () -> Unit, rises: Boolean, go: () -> Unit): SwipeAwayState {
    val scope = rememberCoroutineScope()
    val far = with(LocalDensity.current) { 96.dp.toPx() }
    val nowBegin by rememberUpdatedState(begin)
    val nowClear by rememberUpdatedState(clear)
    val nowGo by rememberUpdatedState(go)
    val state = remember(far) { SwipeAwayState(scope, far, { nowBegin() }, { nowClear() }, { nowGo() }, rises) }
    LaunchedEffect(state) { state.arrive() }
    return state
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
    .drawBehind { drawRect(Color.Black, alpha = 1f - state.uncovered(size.height)) }
    .graphicsLayer {
        translationY = state.down(size.height)
        shape = Corners
        clip = translationY > 0f
    }
