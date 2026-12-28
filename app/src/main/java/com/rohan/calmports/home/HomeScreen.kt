package com.rohan.calmports.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rohan.calmports.days.DayActions
import com.rohan.calmports.days.DayCard
import com.rohan.calmports.days.DayCardView
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class HomeUi(
    val now: LocalDateTime,
    val mode: String? = null,
    val dots: List<Dot>? = null,
    /** Day label to item, at most three. */
    val next: List<Pair<String, AgendaItem>> = emptyList(),
    val waiting: Int = 0,
    val unread: Int = 0,
    val needsSetup: Boolean = false,
    /** Calm text weather beside the clock, e.g. `57° · Partly cloudy`, or what to do when there is none. */
    val weather: String? = null,
    /** Quiet status line shown above the bottom bar while hold-to-speak Memo listens or confirms sorting. */
    /** What is left of today beyond the lines in [next] that fit. Worked out from everything, not just those lines. */
    val leftToday: (List<Pair<String, AgendaItem>>) -> Int = { 0 },
    val memoStatus: String? = null,
    /** A word to tap beside [memoStatus], such as Stop. */
    val memoAction: String? = null,
    /** The card about your day: a suggestion, or the evening question. */
    val day: DayCard? = null,
)

interface HomeActions {
    fun clock() {}
    fun weather() {}
    fun weatherRefresh() {}
    fun notifications() {}
    fun calendar() {}
    /** Shows one event or to-do. */
    fun show(item: AgendaItem) {}
    fun inbox() {}
    fun toRead() {}
    fun apps() {}
    fun modes() {}
    fun setup() {}
    fun capture(voice: Boolean) {}
    /** Tap Memo to type. Holding it records. */
    fun memo() {}
    fun memoAction() {}
    fun memoHoldStart() {}
    fun memoHoldEnd() {}
    fun newTodo() {}
    fun newEvent() {}
    fun timer() {}
    fun call() {}
    /** Opens the phone's own messages app. The Inbox is a swipe away. */
    fun messages() {}
    fun camera() {}
}

/** Below this much room above the bottom bar, show a tighter single row of agenda + tiles. */
private val ROOMY = 620.dp
private val TileBg = Color(0xFF0E0E0E)
private val TileBorder = Color(0xFF2B2B2B)

private enum class TileIcon { Note, Todo, Event, Timer, Call, Message, Camera, Memo }

/** One screen, nothing to scroll: clock, weather, agenda, quick tiles, and bottom bar. */
@Composable
fun HomeContent(ui: HomeUi, actions: HomeActions, dayActions: DayActions = object : DayActions {}) {
    val current by rememberUpdatedState(actions)
    Screen(
        // Inbox and Apps are only a swipe away, so a screen reader gets them as actions.
        edges = Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(if (ui.waiting > 0) "Open inbox, ${ui.waiting} waiting" else "Open inbox") { actions.inbox(); true },
                CustomAccessibilityAction("Open apps") { actions.apps(); true },
            )
        }.pointerInput(Unit) {
            var total = 0f
            var fired = false
            detectVerticalDragGestures(
                onDragStart = { total = 0f; fired = false },
                onVerticalDrag = { _, dy ->
                    total += dy
                    if (!fired && total < -56.dp.toPx()) {
                        fired = true
                        current.apps()
                    } else if (!fired && total > 56.dp.toPx()) {
                        fired = true
                        current.notifications()
                    }
                },
            )
        },
    ) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            val roomy = maxHeight >= ROOMY
            val next = if (roomy) ui.next.take(2) else ui.next.take(1)
            val more = ui.leftToday(next)
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.padding(start = Space.Side, end = Space.Side, top = if (roomy) 16.dp else 10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Action(ui.now.format(DateTimeFormatter.ofPattern("HH:mm")), actions::clock, style = Type.Clock)
                        ui.weather?.let { w ->
                            Action(
                                w,
                                actions::weather,
                                color = Calm.Quiet,
                                style = Type.Detail,
                                align = Alignment.BottomEnd,
                                onLongClick = actions::weatherRefresh,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Action(
                            ui.now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())),
                            actions::calendar, color = Calm.Quiet, style = Type.Detail,
                        )
                        Action(ui.mode ?: "No mode", actions::modes, color = Calm.Quiet, style = Type.Detail)
                    }
                    ui.dots?.let { DotBar(it, ui.now.hour) }
                }
                if (ui.needsSetup) {
                    ListRow("Finish setup", trailing = "Set up", color = Calm.Text, onClick = actions::setup)
                    Rule()
                }
                // Setup comes before offering anything new, but never hides what you already switched on.
                DayCardView(ui.day.takeUnless { ui.needsSetup && it == DayCard.Offer }, dayActions)
                if (next.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = if (roomy) 6.dp else 2.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        next.forEachIndexed { idx, (label, item) ->
                            val whenText = if (label == "Today") item.time.ifEmpty { "Today" } else label
                            val rest = if (idx == next.lastIndex && more > 0) "  +$more today" else ""
                            AgendaCard(item.title, whenText + rest, item.kind == Kind.Todo, onClick = { actions.show(item) })
                        }
                    }
                }
                Spacer(Modifier.height(if (roomy) 10.dp else 6.dp))
                Spacer(Modifier.weight(0.32f))
                ShortcutGrid(roomy = roomy, actions = actions)
                Spacer(Modifier.weight(0.68f))
                if (!ui.memoStatus.isNullOrBlank()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Space.Side, vertical = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TileBg)
                            .border(1.dp, TileBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = if (ui.memoAction == null) 9.dp else 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            ui.memoStatus,
                            style = Type.Detail,
                            color = Calm.Text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        ui.memoAction?.let { Action(it, actions::memoAction, style = Type.Detail, align = Alignment.CenterEnd) }
                    }
                }
            }
        }
        Rule()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Action("Capture", { actions.capture(false) }, color = Calm.Quiet, onLongClick = { actions.capture(true) })
            Action(
                if (ui.unread > 0) "To read ${ui.unread}" else "To read",
                actions::toRead,
                color = if (ui.unread > 0) Calm.Text else Calm.Quiet,
            )
        }
    }
}

@Composable
private fun AgendaCard(title: String, whenText: String, isTodo: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(TileBg)
            .border(1.dp, TileBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Canvas(Modifier.size(16.dp)) {
            if (isTodo) drawTodoIcon(Calm.Quiet) else drawEventIcon(Calm.Quiet)
        }
        Text(
            title,
            style = Type.Detail.copy(fontSize = 15.sp),
            color = Calm.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            whenText,
            style = Type.Label.copy(letterSpacing = 0.sp),
            color = Calm.Quiet,
            maxLines = 1,
        )
    }
}

@Composable
private fun ShortcutGrid(roomy: Boolean, actions: HomeActions) {
    val row1 = listOf(
        Triple("Note", TileIcon.Note) { actions.capture(false) },
        Triple("To Do", TileIcon.Todo) { actions.newTodo() },
        Triple("Event", TileIcon.Event) { actions.newEvent() },
        Triple("Timer", TileIcon.Timer) { actions.timer() },
    )
    val row2 = listOf(
        Triple("Call", TileIcon.Call) { actions.call() },
        Triple("Message", TileIcon.Message) { actions.messages() },
        Triple("Camera", TileIcon.Camera) { actions.camera() },
        Triple("Memo", TileIcon.Memo) { actions.memo() },
    )
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Space.Side),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // With room for one row only, Memo stays and Timer goes: it is how most things get in.
        TileRow(if (roomy) row1 else row1.dropLast(1) + row2.last(), compact = !roomy, actions = actions)
        if (roomy) TileRow(row2, compact = false, actions = actions)
    }
}

@Composable
private fun TileRow(items: List<Triple<String, TileIcon, () -> Unit>>, compact: Boolean, actions: HomeActions) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (label, icon, onClick) ->
            ShortcutTile(
                label = label,
                icon = icon,
                compact = compact,
                onClick = onClick,
                onHoldStart = if (icon == TileIcon.Memo) actions::memoHoldStart else null,
                onHoldEnd = if (icon == TileIcon.Memo) actions::memoHoldEnd else null,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** A quick touch is a tap. A longer one runs [start], and [end] when you let go. */
internal fun Modifier.tapOrHold(key: Any, tap: () -> Unit, start: () -> Unit, end: () -> Unit): Modifier = pointerInput(key) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var cancelled = false
        var releasedQuickly = false
        val res = withTimeoutOrNull(180L) {
            val up = waitForUpOrCancellation()
            if (up == null) cancelled = true else releasedQuickly = true
        }
        if (releasedQuickly) {
            tap()
        } else if (res == null && !cancelled) {
            start()
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    // While recording, moving your thumb must not open Apps or change page.
                    event.changes.forEach { it.consume() }
                    if (event.changes.none { it.pressed }) break
                }
            } finally {
                end()
            }
        }
    }
}

@Composable
private fun ShortcutTile(
    label: String,
    icon: TileIcon,
    compact: Boolean,
    onClick: () -> Unit,
    onHoldStart: (() -> Unit)? = null,
    onHoldEnd: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val currentClick by rememberUpdatedState(onClick)
    val currentHoldStart by rememberUpdatedState(onHoldStart)
    val currentHoldEnd by rememberUpdatedState(onHoldEnd)
    val gestureMod = if (onHoldStart != null && onHoldEnd != null) {
        Modifier.tapOrHold(icon, { currentClick() }, { currentHoldStart?.invoke() }, { currentHoldEnd?.invoke() })
    } else {
        Modifier.clickable(onClick = onClick)
    }
    Column(
        modifier
            .clip(shape)
            .background(TileBg)
            .border(1.dp, TileBorder, shape)
            .then(gestureMod)
            .padding(vertical = if (compact) 8.dp else 11.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(Modifier.size(18.dp)) {
            when (icon) {
                TileIcon.Note -> drawNoteIcon(Calm.Text)
                TileIcon.Todo -> drawTodoIcon(Calm.Text)
                TileIcon.Event -> drawEventIcon(Calm.Text)
                TileIcon.Timer -> drawTimerIcon(Calm.Text)
                TileIcon.Call -> drawCallIcon(Calm.Text)
                TileIcon.Message -> drawMessageIcon(Calm.Text)
                TileIcon.Camera -> drawCameraIcon(Calm.Text)
                TileIcon.Memo -> drawMemoIcon(Calm.Text)
            }
        }
        Text(
            label,
            style = Type.Label.copy(fontSize = 11.sp, letterSpacing = 0.2.sp),
            color = Calm.Text,
            maxLines = 1,
        )
    }
}

/** 24 dots, one per hour: white used, red distracting, dim quiet. The current hour is ringed. */
@Composable
private fun DotBar(dots: List<Dot>, hour: Int) {
    val dim = Color(0xFF2A2A2A)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        dots.forEachIndexed { h, d ->
            val color = when (d) { Dot.Distracted -> Calm.Red; Dot.Used -> Calm.Text; Dot.Quiet -> dim }
            Box(
                Modifier.size(8.dp).clip(CircleShape).background(if (h > hour) Color.Transparent else color)
                    .border(1.dp, if (h == hour) Calm.Text else if (h > hour) dim else color, CircleShape),
            )
        }
    }
}

// ---- Minimal monochrome line icons drawn directly on Canvas (zero extra dependencies) ----

private fun DrawScope.stroke() = Stroke(width = size.minDimension * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.drawNoteIcon(c: Color) {
    val w = size.width; val h = size.height; val s = stroke()
    drawRoundRect(c, Offset(w * 0.18f, h * 0.12f), Size(w * 0.64f, h * 0.76f), CornerRadius(w * 0.12f), style = s)
    drawLine(c, Offset(w * 0.34f, h * 0.36f), Offset(w * 0.66f, h * 0.36f), s.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.34f, h * 0.54f), Offset(w * 0.66f, h * 0.54f), s.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.34f, h * 0.72f), Offset(w * 0.52f, h * 0.72f), s.width, StrokeCap.Round)
}

private fun DrawScope.drawTodoIcon(c: Color) {
    val w = size.width; val h = size.height; val s = stroke()
    listOf(0.28f, 0.52f, 0.76f).forEach { y ->
        drawCircle(c, radius = w * 0.055f, center = Offset(w * 0.2f, h * y))
        drawLine(c, Offset(w * 0.36f, h * y), Offset(w * 0.84f, h * y), s.width, StrokeCap.Round)
    }
}

private fun DrawScope.drawEventIcon(c: Color) {
    val w = size.width; val h = size.height; val s = stroke()
    drawRoundRect(c, Offset(w * 0.14f, h * 0.22f), Size(w * 0.72f, h * 0.64f), CornerRadius(w * 0.1f), style = s)
    drawLine(c, Offset(w * 0.14f, h * 0.42f), Offset(w * 0.86f, h * 0.42f), s.width)
    drawLine(c, Offset(w * 0.34f, h * 0.12f), Offset(w * 0.34f, h * 0.28f), s.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.66f, h * 0.12f), Offset(w * 0.66f, h * 0.28f), s.width, StrokeCap.Round)
}

private fun DrawScope.drawTimerIcon(c: Color) {
    val w = size.width; val h = size.height; val s = stroke()
    drawCircle(c, radius = w * 0.33f, center = Offset(w * 0.5f, h * 0.55f), style = s)
    drawLine(c, Offset(w * 0.38f, h * 0.12f), Offset(w * 0.62f, h * 0.12f), s.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.5f, h * 0.55f), Offset(w * 0.5f, h * 0.36f), s.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.5f, h * 0.55f), Offset(w * 0.64f, h * 0.62f), s.width, StrokeCap.Round)
}

private fun DrawScope.drawCallIcon(c: Color) {
    val w = size.width; val h = size.height; val s = stroke()
    val p = Path().apply {
        moveTo(w * 0.28f, h * 0.16f)
        lineTo(w * 0.40f, h * 0.32f)
        lineTo(w * 0.30f, h * 0.44f)
        quadraticTo(w * 0.42f, h * 0.62f, w * 0.58f, h * 0.70f)
        lineTo(w * 0.70f, h * 0.60f)
        lineTo(w * 0.84f, h * 0.72f)
        quadraticTo(w * 0.76f, h * 0.86f, w * 0.60f, h * 0.84f)
        quadraticTo(w * 0.22f, h * 0.72f, w * 0.16f, h * 0.36f)
        quadraticTo(w * 0.14f, h * 0.20f, w * 0.28f, h * 0.16f)
    }
    drawPath(p, c, style = s)
}

private fun DrawScope.drawMessageIcon(c: Color) {
    val w = size.width; val h = size.height; val s = stroke()
    val p = Path().apply {
        moveTo(w * 0.2f, h * 0.22f)
        lineTo(w * 0.8f, h * 0.22f)
        quadraticTo(w * 0.88f, h * 0.22f, w * 0.88f, h * 0.30f)
        lineTo(w * 0.88f, h * 0.64f)
        quadraticTo(w * 0.88f, h * 0.72f, w * 0.8f, h * 0.72f)
        lineTo(w * 0.42f, h * 0.72f)
        lineTo(w * 0.22f, h * 0.86f)
        lineTo(w * 0.22f, h * 0.72f)
        lineTo(w * 0.2f, h * 0.72f)
        quadraticTo(w * 0.12f, h * 0.72f, w * 0.12f, h * 0.64f)
        lineTo(w * 0.12f, h * 0.30f)
        quadraticTo(w * 0.12f, h * 0.22f, w * 0.2f, h * 0.22f)
    }
    drawPath(p, c, style = s)
}

private fun DrawScope.drawCameraIcon(c: Color) {
    val w = size.width; val h = size.height; val s = stroke()
    drawRoundRect(c, Offset(w * 0.12f, h * 0.28f), Size(w * 0.76f, h * 0.54f), CornerRadius(w * 0.12f), style = s)
    drawLine(c, Offset(w * 0.34f, h * 0.28f), Offset(w * 0.40f, h * 0.18f), s.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.40f, h * 0.18f), Offset(w * 0.60f, h * 0.18f), s.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.60f, h * 0.18f), Offset(w * 0.66f, h * 0.28f), s.width, StrokeCap.Round)
    drawCircle(c, radius = w * 0.16f, center = Offset(w * 0.5f, h * 0.55f), style = s)
}

private fun DrawScope.drawMemoIcon(c: Color) {
    val w = size.width; val h = size.height; val s = stroke()
    drawRoundRect(c, Offset(w * 0.35f, h * 0.12f), Size(w * 0.30f, h * 0.46f), CornerRadius(w * 0.15f), style = s)
    drawArc(c, startAngle = 0f, sweepAngle = 180f, useCenter = false, topLeft = Offset(w * 0.22f, h * 0.32f), size = Size(w * 0.56f, h * 0.38f), style = s)
    drawLine(c, Offset(w * 0.5f, h * 0.70f), Offset(w * 0.5f, h * 0.86f), s.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.34f, h * 0.86f), Offset(w * 0.66f, h * 0.86f), s.width, StrokeCap.Round)
}
