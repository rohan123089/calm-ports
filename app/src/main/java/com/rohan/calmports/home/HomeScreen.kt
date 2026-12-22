package com.rohan.calmports.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.rohan.calmports.ports.PortedApp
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
    val favorites: List<PortedApp> = emptyList(),
    val waiting: Int = 0,
    val unread: Int = 0,
    val needsSetup: Boolean = false,
)

interface HomeActions {
    fun clock() {}
    fun calendar() {}
    fun inbox() {}
    fun toRead() {}
    fun apps() {}
    fun modes() {}
    fun setup() {}
    fun capture(voice: Boolean) {}
    fun open(app: PortedApp) {}
}

/** Below this much room above the bottom bar, only one upcoming item is listed. */
private val ROOMY = 620.dp

/** One screen, nothing to scroll: the time, what is next, a few apps, and the ways onward. */
@Composable
fun HomeContent(ui: HomeUi, actions: HomeActions) {
    val current by rememberUpdatedState(actions)
    Screen(
        Modifier.pointerInput(Unit) {
            var total = 0f
            detectVerticalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = { if (total < -80.dp.toPx()) current.apps() },
                onVerticalDrag = { _, dy -> total += dy },
            )
        },
    ) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            // A short screen keeps all your apps and shows only the very next thing, plus how many more wait.
            val next = if (maxHeight < ROOMY) ui.next.take(1) else ui.next
            val hiddenNext = ui.next.size - next.size
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(start = Space.Side, end = Space.Side, top = 16.dp)) {
                    Action(ui.now.format(DateTimeFormatter.ofPattern("HH:mm")), actions::clock, style = Type.Clock)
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
                Column(Modifier.padding(bottom = if (next.isEmpty()) 0.dp else 12.dp)) {
                    next.forEachIndexed { idx, (label, item) ->
                        val whenText = if (label == "Today") item.time.ifEmpty { "Today" } else label
                        val more = if (idx == next.lastIndex && hiddenNext > 0) "+$hiddenNext more" else null
                        ListRow(item.title, trailing = more, titleLines = 1, onClick = actions::calendar) {
                            Text(whenText, style = Type.Detail, color = Calm.Quiet, maxLines = 1, modifier = Modifier.width(68.dp))
                        }
                    }
                }
                ui.favorites.forEach { app -> ListRow(app.label, titleLines = 1, onClick = { actions.open(app) }) }
            }
        }
        Rule()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.Side),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Action("Capture", { actions.capture(false) }, color = Calm.Quiet, onLongClick = { actions.capture(true) })
            Action(
                if (ui.unread > 0) "To read ${ui.unread}" else "To read",
                actions::toRead,
                color = if (ui.unread > 0) Calm.Text else Calm.Quiet,
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Action(if (ui.waiting > 0) "Inbox ${ui.waiting}" else "Inbox", actions::inbox)
            Action("Calendar", actions::calendar, align = Alignment.Center)
            Action("Apps", actions::apps, align = Alignment.CenterEnd)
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
