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
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
    /** Things in the Inbox that still need a place. */
    val toPlace: Int = 0,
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
    fun messagesPage() {}
    /** What Memo took in, and where it went. */
    fun inbox() {}
    fun apps() {}
    fun modes() {}
    fun setup() {}
    /** Tap Memo to type. Holding it records. To-dos, events, notes and links all start here. */
    fun memo() {}
    fun memoAction() {}
    fun memoHoldStart() {}
    fun memoHoldEnd() {}
    fun call() {}
    /** Opens the phone's own messages app. The Messages page is a swipe away. */
    fun messages() {}
    fun camera() {}
}

/** Below this much room above the bottom bar, show one line of agenda and a smaller clock. */
private val ROOMY = 620.dp
private val TileBg = Color(0xFF0E0E0E)
private val TileBorder = Color(0xFF2B2B2B)


/** One screen, nothing to scroll: the clock with room around it, then what is next, then a few things in reach of a thumb. */
@Composable
fun HomeContent(ui: HomeUi, actions: HomeActions, dayActions: DayActions = object : DayActions {}) {
    val current by rememberUpdatedState(actions)
    Screen(
        keyboard = false,
        // Messages and Apps are only a swipe away, so a screen reader gets them as actions.
        edges = Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction(if (ui.waiting > 0) "Open messages, ${ui.waiting} waiting" else "Open messages") { actions.messagesPage(); true },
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
                Column(Modifier.padding(start = Space.Side, end = Space.Side, top = if (roomy) 56.dp else 16.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Action(
                            ui.now.format(DateTimeFormatter.ofPattern("HH:mm")), actions::clock,
                            style = if (roomy) Type.Clock.copy(fontSize = 80.sp, lineHeight = 84.sp, fontWeight = FontWeight.Thin) else Type.Clock,
                        )
                        ui.weather?.let { w ->
                            Action(
                                w,
                                actions::weather,
                                color = Calm.Quiet,
                                style = Type.Detail,
                                align = Alignment.BottomEnd,
                                onLongClick = actions::weatherRefresh,
                                modifier = Modifier.padding(bottom = if (roomy) 12.dp else 6.dp),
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
                    if (roomy) Spacer(Modifier.height(16.dp))
                    ui.dots?.let { DotBar(it, ui.now.hour) }
                }
                Spacer(Modifier.weight(1f))
                if (ui.needsSetup) {
                    ListRow("Finish setup", trailing = "Set up", color = Calm.Text, onClick = actions::setup)
                    Rule()
                }
                // Setup comes before offering anything new, but never hides what you already switched on.
                DayCardView(ui.day.takeUnless { ui.needsSetup && it == DayCard.Offer }, dayActions)
                next.forEachIndexed { idx, (label, item) ->
                    val whenText = if (label == "Today") item.time.ifEmpty { "Today" } else label
                    val rest = if (idx == next.lastIndex && more > 0) "  +$more today" else ""
                    AgendaLine(item.title, whenText + rest, item.kind == Kind.Todo, onClick = { actions.show(item) })
                }
                Spacer(Modifier.height(if (roomy) 20.dp else 6.dp))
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
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.SpaceBetween) {
            Action("Call", actions::call, color = Calm.Quiet)
            Action("Message", actions::messages, color = Calm.Quiet, align = Alignment.Center)
            Action("Camera", actions::camera, color = Calm.Quiet, align = Alignment.CenterEnd)
        }
        Row(
            Modifier.fillMaxWidth().padding(start = Space.Side, end = Space.Side, top = 8.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            MemoButton(actions, Modifier.weight(1f))
            Action(
                if (ui.toPlace > 0) "Inbox ${ui.toPlace}" else "Inbox",
                actions::inbox,
                color = if (ui.toPlace > 0) Calm.Text else Calm.Quiet,
                align = Alignment.CenterEnd,
            )
        }
    }
}

/** One line of what is next. A to-do has an open ring in front, an event has nothing. */
@Composable
private fun AgendaLine(title: String, whenText: String, isTodo: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Space.Touch).clickable(onClick = onClick).padding(horizontal = Space.Side),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isTodo) Box(Modifier.size(12.dp).border(1.5.dp, Calm.Quiet, CircleShape))
        Text(title, style = Type.Row, color = Calm.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(whenText, style = Type.Detail, color = Calm.Quiet, maxLines = 1)
    }
}

/** The one way in: tap to type, hold to talk. */
@Composable
private fun MemoButton(actions: HomeActions, modifier: Modifier) {
    val current by rememberUpdatedState(actions)
    Row(
        modifier
            .clip(CircleShape)
            .background(TileBg)
            .border(1.dp, TileBorder, CircleShape)
            .tapOrHold(Unit, { current.memo() }, { current.memoHoldStart() }, { current.memoHoldEnd() })
            .semantics(mergeDescendants = true) { role = Role.Button; onClick { current.memo(); true } }
            .heightIn(min = 60.dp)
            .padding(horizontal = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        Canvas(Modifier.size(20.dp)) { drawMemoIcon(Calm.Text) }
        Text("Memo", style = Type.Row, color = Calm.Text)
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

private fun DrawScope.stroke() = Stroke(width = size.minDimension * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun DrawScope.drawMemoIcon(c: Color) {
    val w = size.width; val h = size.height; val s = stroke()
    drawRoundRect(c, Offset(w * 0.35f, h * 0.12f), Size(w * 0.30f, h * 0.46f), CornerRadius(w * 0.15f), style = s)
    drawArc(c, startAngle = 0f, sweepAngle = 180f, useCenter = false, topLeft = Offset(w * 0.22f, h * 0.32f), size = Size(w * 0.56f, h * 0.38f), style = s)
    drawLine(c, Offset(w * 0.5f, h * 0.70f), Offset(w * 0.5f, h * 0.86f), s.width, StrokeCap.Round)
    drawLine(c, Offset(w * 0.34f, h * 0.86f), Offset(w * 0.66f, h * 0.86f), s.width, StrokeCap.Round)
}
