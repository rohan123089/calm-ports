package com.rohan.calmports.calendar

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.rohan.calmports.home.AgendaGroup
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.Kind
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CheckBox
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

data class CalendarUi(
    val today: LocalDate,
    val groups: List<AgendaGroup> = emptyList(),
    val calendarGranted: Boolean = true,
    val vaultConnected: Boolean = true,
    val notice: String = "",
    val vaultLost: Boolean = false,
    val loading: Boolean = false,
    val failed: Boolean = false,
)

interface CalendarActions {
    fun open(event: AgendaItem) {}
    fun tick(todo: AgendaItem) {}
    /** [newDue] is yyyy-MM-dd, or empty to take the day off. */
    fun reschedule(todo: AgendaItem, newDue: String) {}
    fun newEvent() {}
    fun openApp() {}
    fun allowCalendar() {}
    fun connectKula() {}
}

/** Position of each day's section label in the list, given how many rows come before the first one. */
fun sectionIndexes(groups: List<AgendaGroup>, leading: Int): Map<String, Int> {
    var index = leading
    val out = mutableMapOf<String, Int>()
    for (g in groups) {
        if (g.label != "Overdue") g.items.firstOrNull()?.let { out[it.day] = index }
        index += 1 + g.items.size
    }
    return out
}

/** Two weeks of events from every calendar, with the Kula to-dos that have a day. */
@Composable
fun CalendarContent(ui: CalendarUi, actions: CalendarActions) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val leading = listOf(!ui.calendarGranted, !ui.vaultConnected, ui.failed, ui.notice.isNotEmpty()).count { it }
    val indexes = sectionIndexes(ui.groups, leading)
    var moving by remember { mutableStateOf<AgendaItem?>(null) }
    Screen {
        Header("Calendar") { Action("New event", actions::newEvent) }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            (0 until 14).chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { offset ->
                        val day = ui.today.plusDays(offset.toLong())
                        val at = indexes[day.toString()]
                        Column(
                            Modifier.weight(1f).heightIn(min = Space.Touch)
                                .clickable(enabled = at != null) { at?.let { scope.launch { list.animateScrollToItem(it) } } }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = Type.Label, color = Calm.Quiet)
                            Box(
                                Modifier
                                    .padding(vertical = 2.dp)
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .then(if (offset == 0) Modifier.border(1.dp, Calm.Text, CircleShape) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(day.dayOfMonth.toString(), style = Type.Row, color = if (offset == 0 || at != null) Calm.Text else Calm.Quiet)
                            }
                            Box(Modifier.size(4.dp).clip(CircleShape).background(if (at != null) Calm.Text else Color.Transparent))
                        }
                    }
                }
            }
        }
        Rule()
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list) {
            if (!ui.calendarGranted) item(key = "calendar") { ListRow("Allow calendar access", onClick = actions::allowCalendar) }
            if (!ui.vaultConnected) item(key = "kula") { ListRow(
                    if (ui.vaultLost) "Reconnect your Kula folder (permission was lost)" else "Connect your Kula folder",
                    onClick = actions::connectKula,
                ) }
            if (ui.failed) item(key = "failed") { Note("Couldn't read your calendar just now, so events may be missing.") }
            if (ui.notice.isNotEmpty()) item(key = "notice") { Note(ui.notice) }
            ui.groups.forEachIndexed { g, group ->
                item(key = "g$g") { SectionLabel(group.label) }
                group.items.forEachIndexed { i, entry ->
                    item(key = "g$g-$i") {
                        AgendaRow(entry, group.label == "Overdue", actions) { moving = if (moving == entry) null else entry }
                        if (moving == entry) MoveRow(ui.today) { due -> moving = null; actions.reschedule(entry, due) }
                    }
                }
            }
            if (ui.groups.isEmpty() && !ui.failed) item(key = "empty") {
                ListRow(if (ui.loading) "Loading" else if (ui.calendarGranted) "Nothing in the next two weeks." else "Your events aren't shown yet.", color = Calm.Quiet)
            }
        }
        Rule()
        ListRow("Open calendar app", color = Calm.Quiet, onClick = actions::openApp)
    }
}

@Composable
private fun AgendaRow(item: AgendaItem, overdue: Boolean, actions: CalendarActions, move: () -> Unit) {
    val isEvent = item.kind == Kind.Event
    val overdueDay = if (overdue && item.day.isNotEmpty()) {
        runCatching {
            val d = LocalDate.parse(item.day)
            d.format(DateTimeFormatter.ofPattern(if (d.year == LocalDate.now().year) "d MMM" else "d MMM yyyy", Locale.getDefault()))
        }.getOrNull()
    } else null
    val detail = listOfNotNull(
        overdueDay?.let { "due $it" },
        if (isEvent) item.endTime.ifEmpty { null }?.let { if (item.time.isEmpty()) it else "until $it" } else item.time.ifEmpty { null },
        item.location.ifEmpty { null },
    ).joinToString("  ·  ")
    ListRow(
        item.title,
        detail = detail,
        color = if (overdue) Calm.Quiet else Calm.Text,
        onClick = if (isEvent) ({ actions.open(item) }) else move,
        leading = {
            Box(
                Modifier.width(56.dp).heightIn(min = Space.Touch)
                    .then(if (isEvent) Modifier else Modifier.clickable { actions.tick(item) }),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (isEvent) Text(item.time.ifEmpty { if (item.endTime.isEmpty()) "All day" else "Ends" }, style = Type.Detail, color = Calm.Quiet)
                else CheckBox(false)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoveRow(today: LocalDate, to: (String) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Action("Today", { to(today.toString()) })
        Action("Tomorrow", { to(today.plusDays(1).toString()) })
        Action("+1 week", { to(today.plusDays(7).toString()) })
        Action("No day", { to("") }, color = Calm.Quiet)
    }
}

/** Hand-offs to the phone's calendar app. Calm ports itself never writes to a calendar. */
object CalendarApp {
    private fun start(ctx: Context, intent: Intent): Boolean =
        runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    fun openEvent(ctx: Context, item: AgendaItem): Boolean = start(
        ctx,
        Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, item.eventId))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, item.startMs)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, item.endMs),
    )

    /** Opens the calendar app's new-event screen, filled in as far as given. You pick the time and save it there. */
    fun newEvent(ctx: Context, title: String = "", notes: String = "", startMs: Long = 0): Boolean {
        val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        if (title.isNotEmpty()) intent.putExtra(CalendarContract.Events.TITLE, title)
        if (notes.isNotEmpty()) intent.putExtra(CalendarContract.Events.DESCRIPTION, notes)
        if (startMs > 0) intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
        return start(ctx, intent)
    }

    fun open(ctx: Context, atMs: Long = System.currentTimeMillis()): Boolean = start(
        ctx,
        Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(atMs.toString()).build()),
    )
}
