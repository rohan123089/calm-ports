package com.rohan.calmports.calendar

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
import com.rohan.calmports.home.CalEvent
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
import java.time.LocalDateTime
import java.time.ZoneId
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
    val now: LocalDateTime = today.atTime(12, 0),
    /** Events around the days in view, for the day and week views. */
    val events: List<CalEvent> = emptyList(),
    val todos: List<AgendaItem> = emptyList(),
    val undated: List<AgendaItem> = emptyList(),
    val hidden: Set<Int> = emptySet(),
)

interface CalendarActions {
    fun open(event: AgendaItem) {}
    fun tick(todo: AgendaItem) {}
    /** [newDue] is yyyy-MM-dd, or empty to take the day off. */
    fun reschedule(todo: AgendaItem, newDue: String) {}
    /** Times are 0 when none was picked. */
    fun newEvent(startMs: Long = 0, endMs: Long = 0) {}
    fun openApp(day: LocalDate? = null) {}
    fun settings() {}
    fun viewChanged() {}
    fun allowCalendar() {}
    fun connectKula() {}
}

/** Position of each day's section label in the list, given how many rows come before the first one. */
fun sectionIndexes(groups: List<AgendaGroup>, leading: Int): Map<String, Int> {
    var index = leading
    val out = mutableMapOf<String, Int>()
    for (g in groups) {
        if (g.label != "Overdue" && g.label != NO_DAY) g.items.firstOrNull()?.let { out[it.day] = index }
        index += 1 + g.items.size
    }
    return out
}

/** Which colors you have hidden, and how you last left the views. */
class CalendarPrefs(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("calm_calendar", Context.MODE_PRIVATE)
    var hidden: Set<Int>
        get() = prefs.getStringSet("hidden", null).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()
        set(v) { prefs.edit().putStringSet("hidden", v.map { it.toString() }.toSet()).apply() }
    /** Calendars switched on or off here, against what the calendar app shows. */
    var on: Set<Long>
        get() = ids("on")
        set(v) = saveIds("on", v)
    var off: Set<Long>
        get() = ids("off")
        set(v) = saveIds("off", v)
    private fun ids(key: String) = prefs.getStringSet(key, null).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
    private fun saveIds(key: String, v: Set<Long>) { prefs.edit().putStringSet(key, v.map { it.toString() }.toSet()).apply() }
    fun show(id: Long, yes: Boolean) {
        on = if (yes) on + id else on - id
        off = if (yes) off - id else off + id
    }
    var mode: Int
        get() = prefs.getInt("mode", CalendarGridState.LIST).coerceIn(0, 7)
        set(v) { prefs.edit().putInt("mode", v).apply() }
    var hourDp: Float
        get() = prefs.getFloat("hour", 0f)
        set(v) { prefs.edit().putFloat("hour", v).apply() }
}

private val VIEWS = listOf(CalendarGridState.LIST to "List", 1 to "Day", 3 to "3 days", 7 to "Week")

/** A plain list, or a day to a week at a time, from every calendar on the phone and the Kula to-dos. */
@Composable
fun CalendarContent(
    ui: CalendarUi,
    actions: CalendarActions,
    grid: CalendarGridState = remember { CalendarGridState() },
) {
    val scope = rememberCoroutineScope()
    val listed = grid.mode == CalendarGridState.LIST
    val layout = remember(ui.events, ui.todos, ui.hidden) { CalendarGrid.layout(ui.events, ui.todos, ZoneId.systemDefault(), ui.hidden) }
    val hour = ui.now.hour + ui.now.minute / 60f
    run {
        Screen {
            Header(if (listed) "Calendar" else gridTitle(grid, ui.today)) {
                if (!listed) Action("Today", { grid.today(scope, hour) }, color = Calm.Quiet)
                Action("New", { actions.newEvent() })
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).selectableGroup()) {
                VIEWS.forEach { (mode, label) ->
                    val on = grid.mode == mode
                    Box(
                        Modifier.heightIn(min = Space.Touch).selectable(on, role = Role.Tab) {
                            if (mode == CalendarGridState.LIST) grid.mode = mode
                            else {
                                // Keep today if it's in sight, otherwise the day you were looking at.
                                val today = ui.today.toEpochDay()
                                val day = if (listed || today in grid.firstDay until grid.firstDay + grid.days) today else grid.firstDay
                                grid.show(scope, mode, day, layout, hour, still = listed)
                            }
                            actions.viewChanged()
                        }.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(label, style = Type.Detail.copy(fontWeight = if (on) FontWeight.Medium else FontWeight.Normal), color = if (on) Calm.Text else Calm.Quiet, maxLines = 1) }
                }
            }
            if (!listed) Notices(ui, actions)
            Crossfade(listed, Modifier.weight(1f).fillMaxWidth(), animationSpec = tween(200), label = "view") { list ->
                if (list) AgendaList(ui, actions)
                else CalendarGridView(grid, layout, ui.today, ui.now, onItem = actions::open, onNew = { from, to -> actions.newEvent(from, to) })
            }
            Rule()
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.SpaceBetween) {
                Action("Open calendar app", { actions.openApp(if (listed) null else LocalDate.ofEpochDay(grid.middle)) }, color = Calm.Quiet, style = Type.Detail)
                Action(if (ui.hidden.isEmpty()) "Calendar settings" else "Calendar settings, ${ui.hidden.size} hidden", actions::settings, color = Calm.Quiet, style = Type.Detail)
            }
        }
    }
}

/** The day when only one is showing, otherwise the month. The year only when it isn't this one. */
@Composable
private fun gridTitle(grid: CalendarGridState, today: LocalDate): String {
    val title by remember(grid, today) {
        derivedStateOf {
            val day = LocalDate.ofEpochDay(grid.middle)
            val year = if (day.year == today.year) "" else " yyyy"
            day.format(DateTimeFormatter.ofPattern((if (grid.span < 1.5f) "EEE d MMM" else "MMMM") + year, Locale.getDefault()))
        }
    }
    return title
}

@Composable
private fun Notices(ui: CalendarUi, actions: CalendarActions) {
    if (!ui.calendarGranted) ListRow("Allow calendar access", onClick = actions::allowCalendar)
    if (!ui.vaultConnected) ListRow(
        if (ui.vaultLost) "Reconnect your Kula folder (permission was lost)" else "Connect your Kula folder",
        onClick = actions::connectKula,
    )
    if (ui.failed) Note("Couldn't read your calendar just now, so events may be missing.")
    else if (ui.loading) Note("Loading")
    if (ui.notice.isNotEmpty()) Note(ui.notice)
}

/** Two weeks of events and to-dos, then the to-dos that have no day. */
@Composable
private fun AgendaList(ui: CalendarUi, actions: CalendarActions) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val groups = remember(ui.groups, ui.undated, ui.hidden) {
        val all = ui.groups + if (ui.undated.isEmpty()) emptyList() else listOf(AgendaGroup(NO_DAY, ui.undated))
        if (ui.hidden.isEmpty()) all
        else all.mapNotNull { g -> g.items.filter { it.color !in ui.hidden }.takeIf { it.isNotEmpty() }?.let { AgendaGroup(g.label, it) } }
    }
    val indexes = sectionIndexes(groups, 1)
    var moving by remember { mutableStateOf<AgendaItem?>(null) }
    Column(Modifier.fillMaxSize()) {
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
            item(key = "notices") { Column { Notices(ui.copy(loading = false), actions) } }
            groups.forEachIndexed { g, group ->
                item(key = "g$g") { SectionLabel(group.label) }
                group.items.forEachIndexed { i, entry ->
                    item(key = "g$g-$i") {
                        AgendaRow(entry, group.label == "Overdue", actions) { moving = if (moving == entry) null else entry }
                        if (moving == entry) MoveRow(ui.today) { due -> moving = null; actions.reschedule(entry, due) }
                    }
                }
            }
            if (groups.isEmpty() && !ui.failed) item(key = "empty") {
                ListRow(
                    if (ui.loading) "Loading" else if (!ui.calendarGranted) "Your events aren't shown yet."
                    else if (ui.groups.isNotEmpty()) "Everything here is hidden. Calendar settings shows it again." else "Nothing in the next two weeks.",
                    color = Calm.Quiet,
                )
            }
        }
    }
}

private const val NO_DAY = "No day"

@Composable
internal fun Swatch(color: Int, modifier: Modifier, off: Boolean = false) {
    val shape = RoundedCornerShape(3.dp)
    Box(
        if (color == CalendarColors.TODO) modifier.border(1.5.dp, Calm.Quiet, shape)
        else modifier.clip(shape).background(Color(color).copy(alpha = if (off) .3f else 1f)),
    )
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
            Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(56.dp).heightIn(min = Space.Touch)
                    .then(if (isEvent) Modifier else Modifier.clickable { actions.tick(item) }),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (isEvent) Text(item.time.ifEmpty { if (item.endTime.isEmpty()) "All day" else "Ends" }, style = Type.Detail, color = Calm.Quiet)
                else CheckBox(false)
            }
            if (isEvent && item.color != 0) Swatch(item.color, Modifier.width(3.dp).height(28.dp)) else Spacer(Modifier.width(3.dp))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoveRow(today: LocalDate, to: (String) -> Unit) {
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

    /** Shows the event in [app], or in whichever calendar app you use if that is null. */
    fun openEvent(ctx: Context, item: AgendaItem, app: String? = null): Boolean = start(
        ctx,
        Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, item.eventId))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, item.startMs)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, item.endMs)
            .setPackage(app),
    )

    /** Opens the calendar app's new-event screen, filled in as far as given. You pick the time and save it there. */
    fun newEvent(ctx: Context, title: String = "", notes: String = "", startMs: Long = 0, endMs: Long = 0): Boolean {
        val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        if (title.isNotEmpty()) intent.putExtra(CalendarContract.Events.TITLE, title)
        if (notes.isNotEmpty()) intent.putExtra(CalendarContract.Events.DESCRIPTION, notes)
        if (startMs > 0) intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
        if (endMs > startMs) intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
        return start(ctx, intent)
    }

    fun open(ctx: Context, atMs: Long = System.currentTimeMillis()): Boolean = start(
        ctx,
        Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(atMs.toString()).build()),
    )
}
