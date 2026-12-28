package com.rohan.calmports.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Guesses the rest of what is being written. Says nothing unless a screen provides something better. */
val LocalFinish = staticCompositionLocalOf<(String) -> String> { { "" } }

/** Pure sums behind the swipe. */
object FinishSwipe {
    /** How many letters of [ghost] a drag of [dx] has reached: a word for every [step], everything from [all] on. */
    fun reached(ghost: String, dx: Float, step: Float, all: Float): Int {
        if (dx >= all) return ghost.length
        val words = (dx / step).toInt()
        if (words <= 0) return 0
        var at = 0
        repeat(words) {
            while (at < ghost.length && ghost[at].isWhitespace()) at++
            while (at < ghost.length && !ghost[at].isWhitespace()) at++
        }
        return at
    }
}

/** The grey letters, with the first [lit] of them already white because the finger has passed them. */
fun ghostText(ghost: String, lit: Int): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(color = Calm.Text)) { append(ghost.take(lit)) }
    withStyle(SpanStyle(color = Calm.Quiet)) { append(ghost.drop(lit)) }
}

/**
 * Swipe right to take the grey letters. They turn white word by word under the finger, and letting go keeps the white ones; a
 * flick takes them all. Taps, scrolling, holding to select and swiping left are left alone.
 */
fun Modifier.swipeToFinish(ghost: String, onLit: (Int) -> Unit, take: (String) -> Unit): Modifier = composed {
    val now by rememberUpdatedState(ghost)
    val light by rememberUpdatedState(onLit)
    val keep by rememberUpdatedState(take)
    val haptic = LocalHapticFeedback.current
    pointerInput(Unit) {
        val step = 36.dp.toPx()
        val all = 160.dp.toPx()
        val flick = 700.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val words = now
            if (words.isEmpty()) return@awaitEachGesture
            val speed = VelocityTracker()
            speed.addPointerInputChange(down)
            var mine = false
            var lit = 0
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val finger = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    speed.addPointerInputChange(finger)
                    val dx = finger.position.x - down.position.x
                    val dy = finger.position.y - down.position.y
                    if (!mine) {
                        val held = finger.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
                        if (!finger.pressed || held || event.changes.size > 1 || dx < -viewConfiguration.touchSlop || abs(dy) > viewConfiguration.touchSlop) return@awaitEachGesture
                        if (dx < viewConfiguration.touchSlop) continue
                        mine = true
                    }
                    finger.consume()
                    if (!finger.pressed) {
                        val taken = if (speed.calculateVelocity().x > flick) words.length else lit
                        if (taken > 0) keep(words.take(taken))
                        return@awaitEachGesture
                    }
                    val at = FinishSwipe.reached(words, dx, step, all)
                    if (at != lit) {
                        if (at > lit) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        lit = at
                        light(at)
                    }
                }
            } finally {
                if (mine) light(0)
            }
        }
    }.then(
        if (ghost.isEmpty()) Modifier
        else Modifier.semantics { customActions = listOf(CustomAccessibilityAction("Complete with $ghost") { keep(ghost); true }) },
    )
}

/** Draws the grey letters as part of the text, so they wrap with it, without them ever being in it. */
private data class WithGhost(val ghost: String, val lit: Int) : VisualTransformation {
    override fun filter(text: AnnotatedString) = TransformedText(
        text + ghostText(ghost, lit),
        object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = offset
            override fun transformedToOriginal(offset: Int) = offset.coerceAtMost(text.length)
        },
    )
}

/** A place to write that finishes your words in grey. Swipe right to take them. */
@Composable
fun WordField(
    value: String,
    onValueChange: (String) -> Unit,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    decorationBox: @Composable (inner: @Composable () -> Unit) -> Unit = { it() },
) {
    var typed by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val field = if (typed.text == value) typed else TextFieldValue(value, TextRange(value.length))
    SideEffect { if (field !== typed) typed = field }
    var focused by remember { mutableStateOf(false) }
    var lit by remember { mutableIntStateOf(0) }
    val finish = LocalFinish.current
    val atEnd = field.selection.collapsed && field.selection.end == value.length
    val ghost = remember(value, finish, focused && atEnd) { if (focused && atEnd) finish(value) else "" }
    BasicTextField(
        value = field,
        onValueChange = {
            typed = it
            if (it.text != value) onValueChange(it.text)
        },
        singleLine = singleLine,
        textStyle = textStyle,
        cursorBrush = SolidColor(Calm.Text),
        visualTransformation = if (ghost.isEmpty()) VisualTransformation.None else WithGhost(ghost, lit),
        modifier = modifier.onFocusChanged { focused = it.isFocused }.swipeToFinish(ghost, { lit = it }) { onValueChange(value + it) },
        decorationBox = decorationBox,
    )
}
