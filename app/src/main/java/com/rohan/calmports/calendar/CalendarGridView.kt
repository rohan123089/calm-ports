package com.rohan.calmports.calendar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.Kind
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * What the day and week views are showing. It is one surface: [w] is how wide a day is and [h] how tall an hour is,
 * so going from a week to a day, or zooming the hours, only changes a number and everything stretches together.
 */
@Stable
class CalendarGridState(mode: Int = LIST, var hourDp: Float = 0f) {
    /** [LIST], or how many days are on screen. */
    var mode by mutableIntStateOf(mode)
    /** Whole days from [base] at the left edge. */
    var x by mutableFloatStateOf(0f)
    /** Pixels scrolled down from midnight. */
    var y by mutableFloatStateOf(0f)
    var w by mutableFloatStateOf(0f)
    var h by mutableFloatStateOf(0f)
    var vw by mutableFloatStateOf(0f)
    /** Room for the hours if there were no all-day events, and how much of it those take. */
    internal var full by mutableFloatStateOf(0f)
    internal var bars by mutableFloatStateOf(0f)
    val vh get() = maxOf(0f, full - bars)
    internal var dp = 1f
    /** Counting from a nearby day keeps the numbers small, so movement stays exact. */
    var base = LocalDate.now().toEpochDay()
    internal var spot by mutableStateOf<Pair<Long, Float>?>(null)
    internal var allBars by mutableStateOf(false)
    internal var firstWeekday = WeekFields.of(Locale.getDefault()).firstDayOfWeek.value
    internal var move: Job? = null
    internal var shownToday = 0L
    var leftAt = 0L

    val days get() = if (mode == LIST) 7 else mode
    val span get() = if (w > 0) vw / w else days.toFloat()
    /** The day the title and the month are about. */
    val middle: Long get() = base + (x + minOf(span / 2 - .5f, 3f)).roundToInt()
    /** Changes only every so often, so events are read again well before you reach the edge of what's loaded. */
    val stretch: Long get() = Math.floorDiv(middle, STRETCH.toLong())
    val firstDay: Long get() = base + x.roundToInt()

    fun maxY() = maxOf(0f, h * 24 - vh)
    fun clampY(v: Float) = v.coerceIn(0f, maxY())
    fun minH() = if (vh > 0) vh / 24 else 1f
    fun week(day: Long) = CalendarGrid.weekStart(day, firstWeekday)

    /** Jumps to where the current view would start for [day], with the hours near [hour]. */
    fun place(day: Long, hour: Float) {
        move?.cancel()
        base = day
        x = ((if (days == 7) week(day) else day) - base).toFloat()
        if (vw > 0) w = vw / days
        y = clampY((hour - 2f) * h)
        spot = null
    }

    companion object {
        const val LIST = 0
        const val STRETCH = 14
        /** Days read either side of a stretch. */
        const val MARGIN = 42
        /** Come back after this long and it's on today again. */
        const val STALE_MS = 10 * 60_000L
    }
}

private val EaseOut = CubicBezierEasing(.2f, .8f, .2f, 1f)

private fun CalendarGridState.glide(scope: CoroutineScope, ms: Int, frame: (Float) -> Unit) {
    move?.cancel()
    move = scope.launch { animate(0f, 1f, animationSpec = tween(ms, easing = EaseOut)) { p, _ -> frame(p) } }
}

/** Slides so that day [to], counted from base, is at the left. */
internal fun CalendarGridState.slideTo(scope: CoroutineScope, to: Float, toY: Float = y, ms: Int = 320) {
    val x0 = x
    val y0 = y
    glide(scope, ms) { p -> x = x0 + (to - x0) * p; y = clampY(y0 + (toY - y0) * p) }
}

/** Comes to rest on a whole day, or a whole week in the week view. [v] is in days a second. */
internal fun CalendarGridState.settle(scope: CoroutineScope, v: Float) {
    val fling = abs(v) > days * .9f
    val to = if (days == 7) {
        val start = (week(base + floor(x).toLong()) - base).toFloat()
        when {
            fling -> if (v > 0) start + 7 else start
            x - start > 3.5f -> start + 7
            else -> start
        }
    } else if (fling) (if (v > 0) ceil(x) else floor(x)) else x.roundToInt().toFloat()
    slideTo(scope, to)
}

/** Changes how many days are shown, stretching around [day] (an epoch day) so it stays in sight. */
internal fun CalendarGridState.show(scope: CoroutineScope, count: Int, day: Long, layout: CalendarGrid.Layout, nowHour: Float, still: Boolean = false) {
    spot = null
    mode = count
    if (vw <= 0f) { place(day, 9f); return }
    val c = (day - base).toFloat()
    val target = if (count == 7) (week(day) - base).toFloat() else c
    val from = (c - x) * w
    val into = (c - target) * vw / count
    val w0 = w
    val w1 = vw / count
    val y0 = y
    // A day with nothing in sight opens at its first event, so it never looks empty when it isn't.
    val y1 = if (count != 1) y else {
        val list = layout.blocks[day].orEmpty()
        if (list.any { it.shownTo * h > y + 20 && it.shownFrom * h < y + vh - 40 }) y
        else list.minByOrNull { it.shownFrom }?.let { clampY(it.shownFrom * h - vh * .1f) }
            ?: if (day == shownToday) clampY(nowHour * h - vh * .4f) else y
    }
    val step = { p: Float ->
        w = w0 * (w1 / w0).pow(p)
        x = c - (from + (into - from) * p) / w
        y = y0 + (y1 - y0) * p
    }
    if (still) { move?.cancel(); step(1f) } else glide(scope, 380, step)
}

internal fun CalendarGridState.today(scope: CoroutineScope, nowHour: Float) {
    spot = null
    val to = if (days == 7) week(shownToday) else shownToday
    val target = (to - base).toFloat()
    // From far away, come in from next door instead of rushing past months.
    if (abs(target - x) > days * 3) x = target + if (target > x) -days else days
    slideTo(scope, target, clampY(nowHour * h - vh * .4f), 420)
}

private fun CalendarGridState.zoomHours(scope: CoroutineScope, by: Float, at: Float) {
    val hour = (y + at) / h
    val h0 = h
    val h1 = (h * by).coerceIn(minH(), MAX_HOUR_DP * dp)
    glide(scope, 280) { p -> h = h0 * (h1 / h0).pow(p); y = clampY(hour * h - at) }
}

private const val MAX_HOUR_DP = 200f

/** Sizes that depend on the screen and on how large you have text set. */
private class Sizes(d: Density) {
    val dp = d.density
    val gutter = with(d) { 34.sp.toPx() } + 10 * dp
    val head = with(d) { 40.sp.toPx() } + 18 * dp
    val bar = with(d) { 17.sp.toPx() } + 5 * dp
    val barStep = bar + 2 * dp
}

private const val BAR_ROWS = 4

/** The day and week views: swipe to change days, scroll the hours, pinch to zoom either. */
@Composable
fun CalendarGridView(
    state: CalendarGridState,
    layout: CalendarGrid.Layout,
    today: LocalDate,
    now: LocalDateTime,
    modifier: Modifier = Modifier,
    onItem: (AgendaItem) -> Unit,
    onNew: (startMs: Long, endMs: Long) -> Unit,
) {
    val density = LocalDensity.current
    val sizes = remember(density.density, density.fontScale) { Sizes(density) }
    val scope = rememberCoroutineScope()
    val text = rememberTextMeasurer(cacheSize = 300)
    val shown = rememberUpdatedState(layout)
    val clock = rememberUpdatedState(now)
    val tapItem = rememberUpdatedState(onItem)
    val tapNew = rememberUpdatedState(onNew)
    val decay = remember(density) { splineBasedDecay<Float>(density) }
    state.shownToday = today.toEpochDay()
    state.dp = density.density

    val inView by remember { derivedStateOf {
        // A day that's only just peeking in doesn't change the height.
        val from = state.base + floor(state.x + .02f).toLong()
        from..(state.base + ceil(state.x + state.span - .02f).toLong() - 1)
    } }
    val rows by remember { derivedStateOf {
        val seen = shown.value.bars.filter { it.first <= inView.last && it.last >= inView.first }
        (seen.maxOfOrNull { it.row + 1 } ?: 0).let { if (state.allBars || it <= BAR_ROWS) it else BAR_ROWS + 1 }
    } }
    val barsHeight = remember { Animatable(rows * sizes.barStep) }
    LaunchedEffect(rows, sizes) {
        state.bars = if (rows == 0) 0f else rows * sizes.barStep + 4 * sizes.dp
        if (state.h > 0) state.y = state.clampY(state.y)
        barsHeight.animateTo(state.bars, tween(250, easing = EaseOut))
    }

    val spoken by remember { derivedStateOf {
        val f = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())
        val a = LocalDate.ofEpochDay(inView.first).format(f)
        val b = LocalDate.ofEpochDay(inView.last).format(f)
        val n = shown.value.count(inView)
        "Calendar, ${if (a == b) a else "$a to $b"}. ${if (n == 1) "1 item" else "$n items"}. List reads them one by one."
    } }

    Canvas(
        modifier.fillMaxSize()
            .semantics { contentDescription = spoken }
            .onSizeChanged { size ->
                val vw = size.width - sizes.gutter
                val vh = size.height - sizes.head
                if (vw <= 0 || vh <= 0) return@onSizeChanged
                val fresh = state.h == 0f
                state.move?.cancel()
                state.vw = vw
                state.full = vh
                state.w = vw / state.days
                if (fresh) {
                    state.h = (if (state.hourDp > 0) state.hourDp * sizes.dp else maxOf(44 * sizes.dp, vh / 14)).coerceIn(state.minH(), MAX_HOUR_DP * sizes.dp)
                    state.place(state.shownToday, clock.value.hour.toFloat())
                } else {
                    state.x = state.x.roundToInt().toFloat()
                    state.h = maxOf(state.h, state.minH())
                    state.y = state.clampY(state.y)
                }
            }
            .pointerInput(sizes) {
                var lastBlank = 0L
                var lastBlankAt = Offset.Zero
                val slop = viewConfiguration.touchSlop
                fun top() = sizes.head + barsHeight.value

                fun tap(at: Offset, time: Long) {
                    val l = shown.value
                    val dx = at.x - sizes.gutter
                    if (dx < 0) return
                    val across = state.x + dx / state.w
                    val day = state.base + floor(across).toLong()
                    if (at.y < sizes.head) {
                        state.show(scope, if (state.days == 1) 7 else 1, day, l, clock.value.hourOfDay())
                        return
                    }
                    if (at.y < top()) {
                        val row = ((at.y - sizes.head) / sizes.barStep).toInt()
                        val folded = !state.allBars && rows > BAR_ROWS
                        if (folded && row >= BAR_ROWS) { state.allBars = true; return }
                        val bar = l.bars.firstOrNull { it.row == row && day in it.first..it.last }
                        if (bar != null) tapItem.value(bar.item) else if (state.allBars) state.allBars = false
                        return
                    }
                    val hour = (at.y - top() + state.y) / state.h
                    if (time - lastBlank < 300 && hypot(at.x - lastBlankAt.x, at.y - lastBlankAt.y) < 40 * sizes.dp) {
                        lastBlank = 0
                        state.spot = null
                        state.zoomHours(scope, if (state.h < 90 * sizes.dp) 2f else .5f, at.y - top())
                        return
                    }
                    val part = across - floor(across)
                    val hit = l.blocks[day].orEmpty().lastOrNull {
                        hour >= it.shownFrom && hour <= it.shownTo && (part * it.columns).toInt().coerceAtMost(it.columns - 1) == it.column
                    }
                    val spot = state.spot
                    when {
                        hit != null -> { state.spot = null; tapItem.value(hit.item) }
                        spot != null && spot.first == day && hour >= spot.second && hour < spot.second + 1 -> {
                            state.spot = null
                            val start = LocalDate.ofEpochDay(day).atStartOfDay().plusMinutes((spot.second * 60).toLong()).atZone(ZoneId.systemDefault())
                            tapNew.value(start.toInstant().toEpochMilli(), start.plusHours(1).toInstant().toEpochMilli())
                        }
                        else -> {
                            lastBlank = time
                            lastBlankAt = at
                            state.spot = day to (floor(hour * 2) / 2).coerceIn(0f, 23f)
                        }
                    }
                }

                awaitEachGesture {
                    val down = awaitFirstDown()
                    val wasMoving = state.move?.isActive == true
                    state.move?.cancel()
                    val x0 = state.x
                    val y0 = state.y
                    var from = down.position
                    var axis = ' '
                    val speed = VelocityTracker().also { it.addPointerInputChange(down) }
                    var pinch: Pinch? = null
                    var last: PointerInputChange = down
                    var lost = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val on = event.changes.filter { it.pressed }
                        if (pinch == null && event.changes.any { it.isConsumed }) { lost = true; break }
                        if (on.size >= 2) {
                            val a = on[0].position
                            val b = on[1].position
                            val mid = (a + b) / 2f
                            val wide = abs(a.x - b.x)
                            val tall = abs(a.y - b.y)
                            val mx = (mid.x - sizes.gutter).coerceIn(0f, state.vw)
                            val my = mid.y - top()
                            val p = pinch?.takeIf { it.a == on[0].id && it.b == on[1].id } ?: Pinch(
                                on[0].id, on[1].id, wide, tall, state.w, state.h, state.x + mx / state.w, (state.y + my) / state.h, pinch?.axis ?: ' ',
                            ).also { pinch = it; state.spot = null }
                            val cx = abs(wide - p.wide)
                            val cy = abs(tall - p.tall)
                            if (p.axis == ' ' && maxOf(cx, cy) > slop) p.axis = if (cx > cy * 1.3f) 'x' else 'y'
                            val least = 24 * sizes.dp
                            if (p.axis == 'x') {
                                state.w = (p.w * maxOf(wide, least) / maxOf(p.wide, least)).coerceIn(state.vw / 7, state.vw)
                                state.x = p.day - mx / state.w
                            }
                            if (p.axis == 'y') state.h = (p.h * maxOf(tall, least) / maxOf(p.tall, least)).coerceIn(state.minH(), MAX_HOUR_DP * sizes.dp)
                            if (p.axis != ' ') state.y = state.clampY(p.hour * state.h - my)
                            event.changes.forEach { it.consume() }
                        } else if (pinch != null) {
                            // One finger left after a pinch: wait for it, so nothing jumps.
                            event.changes.forEach { it.consume() }
                        } else {
                            val c = event.changes.firstOrNull { it.id == down.id } ?: break
                            last = c
                            if (c.pressed) {
                                speed.addPointerInputChange(c)
                                val d = c.position - from
                                if (axis == ' ' && hypot(d.x, d.y) > slop) {
                                    axis = if (abs(d.x) > abs(d.y)) 'x' else 'y'
                                    from = c.position
                                    state.spot = null
                                    c.consume()
                                } else if (axis != ' ') {
                                    if (axis == 'x') state.x = x0 - (c.position.x - from.x) / state.w
                                    else state.y = state.clampY(y0 - (c.position.y - from.y))
                                    c.consume()
                                }
                            }
                        }
                        if (on.isEmpty()) break
                    }
                    val p = pinch
                    when {
                        p != null -> if (p.axis == 'x') {
                            val n = state.span.roundToInt().coerceIn(1, 7)
                            val center = state.x + state.span / 2
                            state.mode = n
                            val target = if (n == 7) (state.week(state.base + center.toLong()) - state.base).toFloat() else (center - n / 2f).roundToInt().toFloat()
                            val sx = state.x
                            val sw = state.w
                            val tw = state.vw / n
                            state.glide(scope, 260) { k -> state.w = sw + (tw - sw) * k; state.x = sx + (target - sx) * k }
                        } else if (state.x != state.x.roundToInt().toFloat()) state.settle(scope, 0f)
                        lost || wasMoving && axis == ' ' -> state.settle(scope, 0f)
                        axis == 'x' -> state.settle(scope, -speed.calculateVelocity().x / state.w)
                        axis == 'y' -> {
                            val v = -speed.calculateVelocity().y
                            if (state.x != state.x.roundToInt().toFloat()) state.settle(scope, 0f)
                            else state.move = scope.launch {
                                AnimationState(state.y, v).animateDecay(decay) {
                                    val to = state.clampY(value)
                                    state.y = to
                                    if (to != value) cancelAnimation()
                                }
                            }
                        }
                        !last.pressed -> { last.consume(); tap(down.position, last.uptimeMillis) }
                    }
                }
            },
    ) { drawGrid(state, shown.value, sizes, text, today, clock.value, barsHeight.value, rows) }
}

private class Pinch(
    val a: PointerId,
    val b: PointerId,
    val wide: Float, val tall: Float, val w: Float, val h: Float, val day: Float, val hour: Float, var axis: Char,
)

internal fun LocalDateTime.hourOfDay() = hour + minute / 60f

private val Tiny = TextStyle(fontSize = 11.sp, lineHeight = 13.sp)
private val Small = TextStyle(fontSize = 13.sp, lineHeight = 15.sp)
private val Full = TextStyle(fontSize = 14.sp, lineHeight = 17.sp)
private val Mark = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)

/** Softly colored: a dark wash of the event's color, with words in a light one. */
internal fun wash(color: Int): Color = mix(color, .36f, 0f)
internal fun ink(color: Int): Color = mix(color, .35f, 1f)
private fun mix(color: Int, part: Float, rest: Float): Color {
    val c = Color(color)
    return Color(c.red * part + rest * (1 - part), c.green * part + rest * (1 - part), c.blue * part + rest * (1 - part))
}

private fun DrawScope.drawGrid(
    s: CalendarGridState, l: CalendarGrid.Layout, z: Sizes, text: TextMeasurer,
    today: LocalDate, now: LocalDateTime, bars: Float, rows: Int,
) {
    val w = s.w
    val h = s.h
    if (w <= 0f || h <= 0f) return
    val dp = z.dp
    val top = z.head + bars
    val nowMs = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val first = s.base + floor(s.x).toLong()
    val last = s.base + ceil(s.x + s.vw / w).toLong() - 1
    val style = if (w < 74 * dp) Tiny else if (w < 150 * dp) Small else Full
    val pad = if (w < 74 * dp) 4 * dp else 7 * dp
    fun left(day: Long) = z.gutter + (day - s.base - s.x) * w

    fun words(value: String, at: Offset, width: Float, height: Float, color: Color, style: TextStyle, lines: Int = Int.MAX_VALUE): Float {
        if (width < 8 * dp || value.isEmpty()) return 0f
        val line = style.lineHeight.toPx()
        val fit = minOf(lines, (height / line + .15f).toInt()).coerceAtLeast(1)
        val r = text.measure(value, style, overflow = TextOverflow.Clip, softWrap = fit > 1, maxLines = fit, constraints = Constraints(maxWidth = width.toInt()))
        drawText(r, color, at)
        return r.size.height.toFloat()
    }

    // Hours
    clipRect(0f, top, size.width, size.height) {
        val every = if (h * 1 > 22 * dp) 1 else if (h * 2 > 22 * dp) 2 else 3
        for (i in 1..23) {
            val ly = top + i * h - s.y
            if (ly < top - 20 * dp || ly > size.height + 20 * dp) continue
            drawLine(Calm.Line, Offset(z.gutter, ly), Offset(size.width, ly), dp)
            if (i % every == 0) {
                val r = text.measure("%02d:00".format(i), Mark)
                drawText(r, Calm.Quiet, Offset(z.gutter - 8 * dp - r.size.width, ly - r.size.height / 2f))
            }
        }
    }

    clipRect(z.gutter, top, size.width, size.height) {
        for (day in first..last) {
            val dx = left(day)
            drawLine(Calm.Line, Offset(dx, top), Offset(dx, size.height), dp)
            for (b in l.blocks[day].orEmpty()) {
                val bt = top + b.shownFrom * h - s.y + dp
                val bh = maxOf((b.shownTo - b.shownFrom) * h - 2 * dp, 3 * dp)
                if (bt > size.height || bt + bh < top) continue
                val bw = w / b.columns
                val bx = dx + bw * b.column + dp
                val box = Size(maxOf(bw - 3 * dp, dp), bh)
                val at = Offset(bx, bt)
                val todo = b.item.kind == Kind.Todo
                val fade = if (!todo && b.item.endMs <= nowMs) .6f else 1f
                val round = CornerRadius(minOf(6 * dp, bh / 2))
                if (todo) drawRoundRect(Calm.Quiet, at, box, round, Stroke(1.2f * dp)) else drawRoundRect(wash(b.item.color), at, box, round, alpha = fade)
                val ink = (if (todo) Calm.Text else ink(b.item.color)).copy(alpha = fade)
                clipRect(bx, maxOf(bt, top), bx + box.width, bt + bh) {
                    val inner = box.width - pad * 1.5f
                    val lead = if (bh > style.lineHeight.toPx() + 6 * dp) 3 * dp else maxOf(0f, (bh - style.lineHeight.toPx()) / 2)
                    // The top of a long event stays readable as you scroll past it.
                    val ty = minOf(maxOf(bt, top), maxOf(bt, bt + bh - style.lineHeight.toPx() - 6 * dp)) + lead
                    val room = bt + bh - ty
                    if (room > style.lineHeight.toPx() * .7f) {
                        val used = words(b.item.title, Offset(bx + pad, ty), inner, room, ink, style)
                        if (w >= 74 * dp && room - used > Mark.lineHeight.toPx()) {
                            val note = listOf(b.item.time, b.item.location).filter { it.isNotEmpty() }.joinToString(" · ")
                            words(note, Offset(bx + pad, ty + used), inner, room - used, ink.copy(alpha = fade * .72f), Mark)
                        }
                    }
                }
            }
        }
        s.spot?.let { (day, hour) ->
            val at = Offset(left(day) + dp, top + hour * h - s.y + dp)
            val box = Size(w - 3 * dp, h - 2 * dp)
            drawRoundRect(Calm.Black, at, box, CornerRadius(6 * dp))
            drawRoundRect(Calm.Text, at, box, CornerRadius(6 * dp), Stroke(1.5f * dp))
            words("New", at + Offset(pad, 3 * dp), box.width - pad, box.height, Calm.Text, style, 1)
        }
        val d = today.toEpochDay()
        if (d in first..last) {
            val ly = top + now.hourOfDay() * h - s.y
            drawLine(Calm.Text, Offset(left(d), ly), Offset(left(d) + w, ly), 2 * dp)
            drawCircle(Calm.Text, 4 * dp, Offset(left(d), ly))
        }
    }

    // All day
    clipRect(z.gutter, z.head, size.width, top) {
        val folded = !s.allBars && rows > BAR_ROWS
        for (b in l.bars) {
            if (b.first > last || b.last < first || folded && b.row >= BAR_ROWS) continue
            val bx = left(b.first) + dp
            val by = z.head + b.row * z.barStep
            val box = Size(b.days * w - 3 * dp, z.bar)
            val todo = b.item.kind == Kind.Todo
            val fade = if (!todo && b.last < today.toEpochDay()) .6f else 1f
            if (todo) drawRoundRect(Calm.Quiet, Offset(bx, by), box, CornerRadius(5 * dp), Stroke(1.2f * dp))
            else drawRoundRect(wash(b.item.color), Offset(bx, by), box, CornerRadius(5 * dp), alpha = fade)
            // The name of a long one stays in sight while any of it is.
            val tx = maxOf(bx, z.gutter) + pad
            val room = minOf(bx + box.width, size.width) - tx - 2 * dp
            val st = if (w < 74 * dp) Tiny else Small
            clipRect(tx, by, tx + maxOf(room, 0f), by + box.height) {
                val r = text.measure(b.item.title, st, softWrap = false, maxLines = 1)
                drawText(r, (if (todo) Calm.Text else ink(b.item.color)).copy(alpha = fade), Offset(tx, by + (box.height - r.size.height) / 2))
            }
        }
        if (folded) for (day in first..last) {
            val more = l.bars.count { it.row >= BAR_ROWS && day in it.first..it.last }
            if (more > 0) words("+$more", Offset(left(day) + pad, z.head + BAR_ROWS * z.barStep + 3 * dp), w - pad, z.bar, Calm.Quiet, Mark, 1)
        }
    }

    // Days
    clipRect(z.gutter, 0f, size.width, z.head) {
        for (day in first..last) {
            val date = LocalDate.ofEpochDay(day)
            val mid = left(day) + w / 2
            val name = text.measure(date.dayOfWeek.getDisplayName(if (w < 74 * dp) DayStyle.NARROW else DayStyle.SHORT, Locale.getDefault()), Mark)
            drawText(name, Calm.Quiet, Offset(mid - name.size.width / 2f, 0f))
            val n = text.measure(date.dayOfMonth.toString(), Type.Row)
            val cy = name.size.height + (z.head - name.size.height) / 2
            drawText(n, if (date < today) Calm.Quiet else Calm.Text, Offset(mid - n.size.width / 2f, cy - n.size.height / 2f))
            if (date == today) drawCircle(Calm.Text, minOf(17 * dp, w / 2 - dp), Offset(mid, cy), style = Stroke(1.5f * dp))
        }
    }
    drawLine(Calm.Line, Offset(0f, top), Offset(size.width, top), dp)
}
