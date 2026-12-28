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

/** Which page is showing: the list, a mode, or one part of a mode. */
private data class Spot(val id: Int? = null, val part: Part = Part.Mode) {
    val depth get() = if (id == null) 0 else if (part == Part.Mode) 1 else 2
}

private enum class Part { Mode, Times, Apps }

/** Turn a mode on, then under it, what each one does. Every mode has a short page of its own. */
@Composable
fun ModesScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { ModeStore(ctx) }
    var modes by remember { mutableStateOf(store.modes()) }
    var schedule by remember { mutableStateOf(store.schedule()) }
    var pick by remember { mutableStateOf(store.pick()) }
    var spot by remember { mutableStateOf(Spot()) }
    // A new mode is kept here until something about it is changed, so backing out leaves nothing behind.
    var draft by remember { mutableStateOf<Mode?>(null) }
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

    fun save(next: Mode) {
        draft = null
        saveModes(if (modes.any { it.id == next.id }) modes.map { if (it.id == next.id) next else it } else modes + next)
    }
    fun back() { spot = if (spot.depth == 2) Spot(spot.id) else Spot() }

    BackHandler(onBack = onClose)
    AnimatedContent(
        spot,
        transitionSpec = {
            val way = if (targetState.depth > initialState.depth) 1 else -1
            (slideInHorizontally(tween(240)) { way * it / 10 } + fadeIn(tween(200))) togetherWith fadeOut(tween(120))
        },
        label = "mode page",
    ) { at ->
        val mode = modes.firstOrNull { it.id == at.id } ?: draft?.takeIf { it.id == at.id }
        if (mode == null) {
            ModesContent(
                modes = modes, schedule = schedule, pick = pick, now = now,
                names = apps?.associate { it.packageName to it.label },
                accessibilityOff = modes.any { it.stopsApps } && !CalmService.isEnabled(ctx),
                onBack = onClose, onPick = ::savePick, onOpen = { spot = Spot(it) },
                onAccessibility = { runCatching { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } },
                onNew = {
                    val next = Mode((modes.maxOfOrNull { it.id } ?: 0) + 1, "New mode")
                    draft = next
                    spot = Spot(next.id)
                },
            )
            return@AnimatedContent
        }
        BackHandler(onBack = ::back)
        when (at.part) {
            Part.Mode -> ModePage(
                mode, schedule.of(mode.id), apps, isNew = modes.none { it.id == mode.id },
                usageOff = !UsageReader.granted(ctx), grayOff = !GrayscaleController.canWrite(ctx),
                onBack = ::back, onChange = ::save,
                onTimes = { spot = Spot(mode.id, Part.Times) }, onApps = { spot = Spot(mode.id, Part.Apps) },
                onDelete = {
                    spot = Spot()
                    if (pick?.modeId == mode.id) savePick(null)
                    saveSchedule(Schedule(schedule.windows.filter { it.modeId != mode.id }))
                    saveModes(modes.filter { it.id != mode.id })
                },
            )
            Part.Times -> ModeTimesPage(mode, schedule.of(mode.id), onBack = ::back) { next ->
                if (modes.none { it.id == mode.id }) save(mode)
                // Changed in place, because earlier windows win when two overlap.
                val mine = next.toMutableList()
                val kept = schedule.windows.mapNotNull { w -> if (w.modeId != mode.id) w else mine.removeFirstOrNull() }
                saveSchedule(Schedule(kept + mine))
            }
            Part.Apps -> ModeAppsPage(mode, apps, onBack = ::back, onChange = ::save)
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
        // "No mode" always ends, so the schedule comes back by itself.
        if (pick?.modeId != Modes.NONE) Span("Until I stop", null) else null,
    )
    // A mode the schedule turned on, and when it would end.
    val ends = if (pick == null && current != null) window?.endAfter(now) else null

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
                                val on = if (chosen != null) chosen == s.label else pick != null && s.until?.ms() == pick.untilMs
                                Choice(s.label, on, { pick?.let { chosen = s.label; onPick(it.copy(untilMs = s.until?.ms())) } })
                            }
                        }
                    }
                }
            }
            if (ends != null && current != null) item {
                SectionLabel("Keep going after ${Modes.format(Modes.minuteOfDay(ends.toLocalTime()))}")
                Chips {
                    listOf(30L to "30 min more", 60L to "1 hour more").forEach { (more, label) ->
                        Choice(label, false, { chosen = null; onPick(Pick(current.id, ends.plusMinutes(more).ms())) })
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

/** One mode at a glance: each row says how it is set. Changes are saved as you make them. */
@Composable
fun ModePage(
    m: Mode,
    windows: List<TimeWindow>,
    apps: List<PortedApp>?,
    isNew: Boolean = false,
    usageOff: Boolean = false,
    grayOff: Boolean = false,
    onBack: () -> Unit = {},
    onChange: (Mode) -> Unit = {},
    onTimes: () -> Unit = {},
    onApps: () -> Unit = {},
    onDelete: () -> Unit = {},
) {
    var name by remember(m.id) { mutableStateOf(m.name) }
    var limitOpen by remember(m.id) { mutableStateOf(false) }
    var sure by remember(m.id) { mutableStateOf(false) }
    LaunchedEffect(sure) { if (sure) { delay(4_000); sure = false } }

    Screen {
        Header(m.name, onBack = onBack)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                SectionLabel("Name")
                Input(name, { name = it; if (it.isNotBlank()) onChange(m.copy(name = it.trim())) }, m.name, Modifier.padding(horizontal = Space.Side), underline = true)
            }
            item {
                ListRow("When", detail = Modes.whenText(windows), onClick = onTimes)
                ListRow("What apps do", detail = apps?.let { l -> Modes.rulesText(m, l.map { it.packageName }) }, onClick = onApps)
                ListRow("Gray screen", trailing = if (m.grayscale) "On" else "Off", onClick = { onChange(m.copy(grayscale = !m.grayscale)) })
                if (m.grayscale && grayOff) Note("Gray needs a one-time permission from a computer:\n${GrayscaleController.ADB_COMMAND}")
                ListRow("Daily phone limit", trailing = if (m.capMinutes == 0) "None" else Modes.length(m.capMinutes), onClick = { limitOpen = !limitOpen })
                Fold(limitOpen) {
                    Chips {
                        (listOf(0, 60, 120, 180) + m.capMinutes).distinct().sorted().forEach { c ->
                            Choice(if (c == 0) "None" else Modes.length(c), m.capMinutes == c, { onChange(m.copy(capMinutes = c)) })
                        }
                    }
                    Note(if (usageOff) "The limit needs Usage access (in Setup). Until then it never runs out." else "Past the limit, apps wait a minute before they open.")
                }
            }
            if (!isNew) item {
                Rule()
                ListRow(if (sure) "Tap again to delete ${m.name}" else "Delete this mode", color = Calm.Quiet, onClick = { if (sure) onDelete() else sure = true })
            }
        }
    }
}

/** Something that opens under the row you tapped. */
@Composable
private fun Fold(open: Boolean, content: @Composable () -> Unit) = AnimatedVisibility(
    open,
    enter = expandVertically(tween(240)) + fadeIn(tween(240)),
    exit = shrinkVertically(tween(200)) + fadeOut(tween(120)),
) { Column(Modifier.padding(bottom = 8.dp)) { content() } }

/** The days and times a mode starts by itself. */
@Composable
fun ModeTimesPage(m: Mode, windows: List<TimeWindow>, onBack: () -> Unit = {}, onWindows: (List<TimeWindow>) -> Unit = {}) {
    val ctx = LocalContext.current
    fun change(i: Int, w: TimeWindow) = onWindows(windows.mapIndexed { j, old -> if (j == i) w else old })
    Screen {
        Header("When ${m.name} starts", onBack = onBack)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            items(windows.size) { i ->
                val w = windows[i]
                Row(Modifier.fillMaxWidth().padding(start = Space.Side, end = Space.Side, top = 14.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
                Rule()
            }
            item {
                ListRow(
                    if (windows.isEmpty()) "Add a time" else "Add another time",
                    detail = if (windows.isEmpty()) "Until then it only runs when you turn it on" else null,
                    onClick = { onWindows(windows + TimeWindow(9 * 60, 12 * 60, m.id, Modes.WEEKDAYS)) },
                )
            }
        }
    }
}

private fun AppRule.says(seconds: Int) = when (this) {
    AppRule.Open -> "Opens as normal."
    AppRule.Wait -> "Waits ${seconds}s before it opens."
    AppRule.Hide -> "Off the app list. Typing its name still finds it."
    AppRule.Block -> "Does not open while this mode is on."
}

/** The apps this mode does something with. Tap one to see every choice; the rest are behind Add apps or the search line. */
@Composable
fun ModeAppsPage(m: Mode, apps: List<PortedApp>?, startOpen: String? = null, onBack: () -> Unit = {}, onChange: (Mode) -> Unit = {}) {
    var find by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(startOpen) }
    val all = remember(apps) { apps.orEmpty().map { it.packageName } }
    // Apps that have had a rule since the page opened, so one set back to Open does not vanish under your finger.
    var listed by remember(apps) { mutableStateOf(all.filter { m.rule(it) != AppRule.Open }.toSet()) }
    val shown = apps.orEmpty().filter {
        if (find.isBlank()) adding || it.packageName in listed else it.label.contains(find.trim(), ignoreCase = true)
    }
    BackHandler(adding || find.isNotEmpty()) { adding = false; find = "" }

    Screen {
        Header("${m.name}: apps", onBack = { if (adding || find.isNotEmpty()) { adding = false; find = "" } else onBack() })
        Rule()
        Input(find, { find = it }, "Find an app", Modifier.padding(horizontal = Space.Side), underline = true)
        LazyColumn(Modifier.fillMaxSize()) {
            if (apps != null && shown.isEmpty()) item { Note(if (find.isBlank()) "Every app opens as normal." else "No app called that.") }
            items(shown, key = { it.packageName }) { a ->
                val rule = m.rule(a.packageName)
                Column {
                    ListRow(
                        a.label, trailing = rule.word, color = if (rule == AppRule.Open) Calm.Quiet else Calm.Text,
                        onClick = { open = if (open == a.packageName) null else a.packageName },
                    )
                    Fold(open == a.packageName) {
                        Chips {
                            AppRule.values().forEach { r ->
                                Choice(r.word, r == rule, { listed = listed + a.packageName; onChange(m.withRule(a.packageName, r, all)) })
                            }
                        }
                        Note(rule.says(m.delaySeconds))
                        if (rule == AppRule.Wait) {
                            SectionLabel("Every waiting app waits")
                            Chips {
                                (listOf(5, 10, 30, 60) + m.delaySeconds).distinct().sorted().forEach { s ->
                                    Choice("${s}s", m.delaySeconds == s, { onChange(m.copy(delaySeconds = s)) })
                                }
                            }
                        }
                    }
                }
            }
            if (apps != null && !adding && find.isBlank()) item { ListRow("Add apps", onClick = { adding = true; open = null }) }
        }
    }
}
