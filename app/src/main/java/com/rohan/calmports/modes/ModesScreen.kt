package com.rohan.calmports.modes

import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rohan.calmports.home.UsageReader
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ports.PortedApps
import com.rohan.calmports.service.CalmService
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CheckRow
import com.rohan.calmports.ui.Choice
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.ZoneId

/** Turn a mode on, then under it, what each one does. Every mode has a single page of its own. */
@Composable
fun ModesScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { ModeStore(ctx) }
    var modes by remember { mutableStateOf(store.modes()) }
    var schedule by remember { mutableStateOf(store.schedule()) }
    var pick by remember { mutableStateOf(store.pick()) }
    var openMode by remember { mutableStateOf<Int?>(null) }
    // Null until the phone's apps have been read.
    val apps by produceState<List<PortedApp>?>(null) {
        value = withContext(Dispatchers.IO) { PortedApps.launchable(ctx).filter { !ModeEngine.exempt(it.packageName) } }
    }
    // Looked at again every few seconds, so the page is right when a mode starts or ends.
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(5_000); now = LocalDateTime.now(); pick = store.pick() } }

    fun applied() { now = LocalDateTime.now(); ModeEngine.applyGrayscale(ctx); CalmService.refreshModes() }
    fun saveModes(next: List<Mode>) { modes = next; store.saveModes(next); applied() }
    fun saveSchedule(next: Schedule) { store.saveSchedule(next); schedule = next; applied() }
    fun savePick(next: Pick?) { store.setPick(next); pick = next; applied() }

    BackHandler(onBack = onClose)
    AnimatedContent(
        openMode,
        transitionSpec = {
            val way = if (targetState != null) 1 else -1
            (slideInHorizontally(tween(240)) { way * it / 10 } + fadeIn(tween(200))) togetherWith fadeOut(tween(120))
        },
        label = "mode page",
    ) { id ->
        val mode = modes.firstOrNull { it.id == id }
        if (mode == null) {
            ModesContent(
                modes = modes, schedule = schedule, pick = pick, now = now,
                names = apps?.associate { it.packageName to it.label },
                accessibilityOff = modes.any { it.stopsApps } && !CalmService.isEnabled(ctx),
                onBack = onClose, onPick = ::savePick, onOpen = { openMode = it },
                onAccessibility = { runCatching { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } },
                onNew = {
                    val next = Mode((modes.maxOfOrNull { it.id } ?: 0) + 1, "New mode")
                    saveModes(modes + next)
                    openMode = next.id
                },
            )
        } else {
            BackHandler { openMode = null }
            ModePage(
                mode, schedule.of(mode.id), apps,
                usageOff = !UsageReader.granted(ctx), grayOff = !GrayscaleController.canWrite(ctx),
                onBack = { openMode = null },
                onChange = { next -> saveModes(modes.map { if (it.id == next.id) next else it }) },
                onWindows = { next ->
                    // Changed in place, because earlier windows win when two overlap.
                    val mine = next.toMutableList()
                    val kept = schedule.windows.mapNotNull { w -> if (w.modeId != mode.id) w else mine.removeFirstOrNull() }
                    saveSchedule(Schedule(kept + mine))
                },
                onDelete = {
                    openMode = null
                    if (pick?.modeId == mode.id) savePick(null)
                    saveSchedule(Schedule(schedule.windows.filter { it.modeId != mode.id }))
                    saveModes(modes.filter { it.id != mode.id })
                },
            )
        }
    }
}

/** How long a mode turned on by hand lasts. */
private data class Span(val label: String, val until: LocalDateTime?)

private fun LocalDateTime.ms() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

private fun clock(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).let { Modes.format(it.hour * 60 + it.minute) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModesContent(
    modes: List<Mode>,
    schedule: Schedule,
    pick: Pick?,
    now: LocalDateTime,
    names: Map<String, String>?,
    accessibilityOff: Boolean = false,
    onBack: () -> Unit = {},
    onPick: (Pick?) -> Unit = {},
    onOpen: (Int) -> Unit = {},
    onAccessibility: () -> Unit = {},
    onNew: () -> Unit = {},
) {
    val current = Modes.activeMode(now, modes, schedule, pick?.modeId)
    val window = Modes.windowAt(now, modes, schedule)
    var chosen by remember { mutableStateOf<String?>(null) }
    val spans = listOfNotNull(
        Span("30 min", now.plusMinutes(30)),
        Span("1 hour", now.plusHours(1)),
        Span("2 hours", now.plusHours(2)),
        window?.endAfter(now)?.let { Span("Until ${Modes.format(Modes.minuteOfDay(it.toLocalTime()))}", it) },
        Span("Until I stop", null),
    )

    fun turnOn(id: Int) {
        chosen = null
        when {
            // What the schedule is doing anyway, so there is nothing to override.
            id == (window?.modeId ?: Modes.NONE) -> onPick(null)
            id == Modes.NONE -> onPick(Pick(Modes.NONE, window?.endAfter(now)?.ms()))
            else -> { chosen = "1 hour"; onPick(Pick(id, now.plusHours(1).ms())) }
        }
    }

    val state = when {
        pick != null && pick.untilMs != null -> "${current?.name ?: "No mode"} until ${clock(pick.untilMs)}"
        pick != null -> "${current?.name ?: "No mode"} until you stop it"
        current != null && window != null -> "${current.name} until ${Modes.format(window.endMinute)}, on schedule"
        else -> "No mode"
    }

    Screen {
        Header("Modes", onBack = onBack)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            if (accessibilityOff) item {
                ListRow(
                    "Turn on Accessibility", detail = "Without it, apps only wait or get blocked when opened from Calm ports",
                    trailing = "Open", onClick = onAccessibility,
                )
                Rule()
            }
            item {
                Text(state, style = Type.Title, color = Calm.Text, modifier = Modifier.padding(start = Space.Side, end = Space.Side, top = 20.dp, bottom = 10.dp))
                Chips {
                    modes.forEach { m -> Choice(m.name, current?.id == m.id, { turnOn(m.id) }) }
                    Choice("No mode", current == null, { turnOn(Modes.NONE) })
                }
                AnimatedVisibility(
                    pick != null,
                    enter = expandVertically(tween(240)) + fadeIn(tween(240)),
                    exit = shrinkVertically(tween(200)) + fadeOut(tween(120)),
                ) {
                    Column {
                        SectionLabel("For how long")
                        Chips {
                            spans.forEach { s ->
                                val on = if (chosen != null) chosen == s.label else s.until?.ms() == pick?.untilMs
                                Choice(s.label, on, { pick?.let { chosen = s.label; onPick(it.copy(untilMs = s.until?.ms())) } })
                            }
                        }
                    }
                }
            }
            item { SectionLabel("What each one does") }
            items(modes, key = { it.id }) { m ->
                ListRow(
                    m.name,
                    detail = Modes.whenText(schedule.of(m.id)) + names?.let { "\n" + Modes.whatText(m, it) }.orEmpty(),
                    onClick = { onOpen(m.id) },
                )
            }
            if (modes.size < Modes.MAX_MODES) item { ListRow("New mode", color = Calm.Quiet, onClick = onNew) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(content: @Composable () -> Unit) = FlowRow(
    Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) { content() }

private val DAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")
private val DAY_WORDS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

private fun pickTime(ctx: Context, minute: Int, onPicked: (Int) -> Unit) = TimePickerDialog(
    ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert, { _, h, m -> onPicked(h * 60 + m) }, minute / 60, minute % 60, true,
).show()

/** Everything one mode does. Changes are saved as you make them. */
@Composable
fun ModePage(
    m: Mode,
    windows: List<TimeWindow>,
    apps: List<PortedApp>?,
    usageOff: Boolean = false,
    grayOff: Boolean = false,
    onBack: () -> Unit = {},
    onChange: (Mode) -> Unit = {},
    onWindows: (List<TimeWindow>) -> Unit = {},
    onDelete: () -> Unit = {},
) {
    val ctx = LocalContext.current
    var name by remember(m.id) { mutableStateOf(m.name) }
    var sure by remember(m.id) { mutableStateOf(false) }
    // Apps with a rule first, as they were when the page opened, so rows do not jump as you tap.
    val ordered = remember(m.id, apps) { apps?.sortedBy { m.rule(it.packageName) == AppRule.Open } }
    val all = remember(apps) { apps.orEmpty().map { it.packageName } }
    fun change(i: Int, w: TimeWindow) = onWindows(windows.mapIndexed { j, old -> if (j == i) w else old })

    Screen {
        Header(m.name, onBack = onBack)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                SectionLabel("Name")
                Input(name, { name = it; if (it.isNotBlank()) onChange(m.copy(name = it.trim())) }, m.name, Modifier.padding(horizontal = Space.Side), underline = true)
                SectionLabel("Starts by itself")
            }
            items(windows.size) { i ->
                val w = windows[i]
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DAY_LETTERS.forEachIndexed { d, letter ->
                        val day = d + 1
                        Choice(
                            letter, day in w.days,
                            { change(i, w.copy(days = if (day in w.days) w.days - day else w.days + day)) },
                            Modifier.weight(1f), says = DAY_WORDS[d],
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Space.Side),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Action(Modes.format(w.startMinute), { pickTime(ctx, w.startMinute) { change(i, w.copy(startMinute = it)) } })
                    Text("to", style = Type.Detail, color = Calm.Quiet)
                    Action(Modes.format(w.endMinute), { pickTime(ctx, w.endMinute) { change(i, w.copy(endMinute = it)) } })
                    Text("", Modifier.weight(1f))
                    Action("Remove", { onWindows(windows.filterIndexed { j, _ -> j != i }) }, color = Calm.Quiet, style = Type.Detail)
                }
                if (w.startMinute == w.endMinute) Note("Start and end are the same, so this never runs.")
                else if (w.days.isEmpty()) Note("No days picked, so this never runs.")
            }
            item {
                ListRow(
                    if (windows.isEmpty()) "Add a time" else "Add another time", color = Calm.Quiet,
                    detail = if (windows.isEmpty()) "Until then it only runs when you turn it on" else null,
                    onClick = { onWindows(windows + TimeWindow(9 * 60, 12 * 60, m.id, Modes.WEEKDAYS)) },
                )
                SectionLabel("Screen")
                CheckRow("Gray screen", m.grayscale, { onChange(m.copy(grayscale = !m.grayscale)) })
                if (m.grayscale && grayOff) Note("Gray needs a one-time permission from a computer:\n${GrayscaleController.ADB_COMMAND}")
                SectionLabel("Most time on your phone each day")
                Chips {
                    (listOf(0, 60, 120, 180) + m.capMinutes).distinct().sorted().forEach { c ->
                        Choice(if (c == 0) "No limit" else Modes.length(c), m.capMinutes == c, { onChange(m.copy(capMinutes = c)) })
                    }
                }
                if (m.capMinutes > 0) Note(if (usageOff) "The limit needs Usage access (in Setup). Until then it never runs out." else "After that, apps wait a minute before they open.")
                AnimatedVisibility(m.delaySeconds > 0 && m.delayPackages.isNotEmpty()) {
                    Column {
                        SectionLabel("Apps that wait, wait for")
                        Chips {
                            (listOf(5, 10, 30, 60) + m.delaySeconds).distinct().sorted().forEach { s ->
                                Choice("${s}s", m.delaySeconds == s, { onChange(m.copy(delaySeconds = s)) })
                            }
                        }
                    }
                }
                SectionLabel("Apps, tap to change")
                Note("Wait: a pause first. Hide: off the app list. Block: does not open.")
            }
            items(ordered.orEmpty(), key = { it.packageName }) { a ->
                val rule = m.rule(a.packageName)
                ListRow(
                    a.label, trailing = rule.word, color = if (rule == AppRule.Open) Calm.Quiet else Calm.Text,
                    onClick = { onChange(m.withRule(a.packageName, rule.next(), all)) },
                )
            }
            item {
                Rule()
                ListRow(if (sure) "Tap again to delete ${m.name}" else "Delete this mode", color = Calm.Quiet, onClick = { if (sure) onDelete() else sure = true })
            }
        }
    }
}
