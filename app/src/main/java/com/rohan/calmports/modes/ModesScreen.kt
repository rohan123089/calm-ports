package com.rohan.calmports.modes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.rohan.calmports.home.UsageReader
import com.rohan.calmports.service.CalmService
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CheckRow
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.ui.Space

/**
 * Modes and the two daily windows. The first page is the overview; each mode has its own page.
 */
@Composable
fun ModesScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { ModeStore(ctx) }
    var modes by remember { mutableStateOf(store.modes()) }
    var schedule by remember { mutableStateOf(store.schedule()) }
    var override by remember { mutableStateOf(store.override()) }
    var openMode by remember { mutableStateOf<Int?>(null) }
    var openWindow by remember { mutableStateOf<Int?>(null) }

    fun saveModes(next: List<Mode>) { modes = next; store.saveModes(next); ModeEngine.applyGrayscale(ctx); CalmService.refreshModes() }
    fun saveSchedule(next: Schedule) { schedule = next; store.saveSchedule(next); ModeEngine.applyGrayscale(ctx); CalmService.refreshModes() }
    fun saveOverride(id: Int?) { override = id; store.setOverride(id); ModeEngine.applyGrayscale(ctx); CalmService.refreshModes() }

    modes.firstOrNull { it.id == openMode }?.let { mode ->
        ModePage(mode, onBack = { openMode = null }) { next -> saveModes(modes.map { if (it.id == next.id) next else it }) }
        return
    }
    openWindow?.let { i ->
        WindowPage(i, schedule.windows.getOrNull(i), modes, onBack = { openWindow = null }) { next ->
            val list = schedule.windows.toMutableList()
            if (next == null) { if (i < list.size) list.removeAt(i) }
            else if (i < list.size) list[i] = next else list.add(next)
            saveSchedule(Schedule(list))
        }
        return
    }

    BackHandler(onBack = onClose)
    Screen {
        Header("Modes", onBack = onClose)
        Rule()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // Looked at again every few seconds, so the name changes when a window starts or ends.
            var minute by remember { mutableStateOf(java.time.LocalTime.now()) }
            androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(5_000); minute = java.time.LocalTime.now() } }
            val current = Modes.activeMode(Modes.minuteOfDay(minute), modes, schedule, override)
            if (modes.any { it.stopsApps } && !CalmService.isEnabled(ctx)) {
                Note("Apps are only stopped when Calm ports is on in Accessibility. It is off, so opening them from anywhere else still works.")
                ListRow("Open Accessibility", onClick = { runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) } })
                Rule()
            }
            SectionLabel("Now: ${current?.name ?: "no mode"}")
            CheckRow("Follow the schedule", override == null, { saveOverride(null) })
            modes.forEach { m -> CheckRow("Use ${m.name} now", override == m.id, { saveOverride(m.id) }) }
            Rule()

            SectionLabel("Modes")
            modes.forEach { m ->
                val parts = listOfNotNull(
                    if (m.packages.isEmpty()) "all apps" else "${m.packages.size} apps",
                    if (m.blockPackages.isNotEmpty()) "${m.blockPackages.size} blocked" else null,
                    if (m.capMinutes > 0) "${m.capMinutes} min a day" else null,
                    if (m.delaySeconds > 0 && m.delayPackages.isNotEmpty()) "${m.delaySeconds}s pause" else null,
                    if (m.grayscale) "grayscale" else null,
                )
                ListRow(m.name, detail = parts.joinToString("  ·  "), onClick = { openMode = m.id })
            }
            Rule()

            SectionLabel("Daily windows")
            for (i in 0 until Schedule.MAX_WINDOWS) {
                val w = schedule.windows.getOrNull(i)
                // A second window only makes sense once there is a first.
                if (w == null && i > schedule.windows.size) continue
                val label = w?.let { "${Modes.format(it.startMinute)} to ${Modes.format(it.endMinute)}" } ?: "Add a window"
                ListRow(label, detail = w?.let { x -> modes.firstOrNull { it.id == x.modeId }?.name }, onClick = { openWindow = i })
            }
            Rule()

            SectionLabel("Grayscale")
            if (GrayscaleController.canWrite(ctx)) Note("Permission granted. Grayscale follows the current mode.")
            else Note("Needs a one-time permission from a computer:\n${GrayscaleController.ADB_COMMAND}")
        }
    }
}

@Composable
private fun WindowPage(
    index: Int,
    w: TimeWindow?,
    modes: List<Mode>,
    onBack: () -> Unit,
    onChange: (TimeWindow?) -> Unit,
) {
    var start by remember { mutableStateOf(w?.let { Modes.format(it.startMinute) } ?: "") }
    var end by remember { mutableStateOf(w?.let { Modes.format(it.endMinute) } ?: "") }
    var modeId by remember { mutableStateOf(w?.modeId) }
    fun commit() {
        val s = Modes.parse(start)
        val e = Modes.parse(end)
        val id = modeId
        if (s != null && e != null && id != null) onChange(TimeWindow(s, e, id))
    }
    BackHandler(onBack = onBack)
    Screen {
        Header("Window ${index + 1}", onBack = onBack)
        Rule()
        SectionLabel("Start (HH:MM)")
        Input(start, { start = it; commit() }, "09:00", Modifier.padding(horizontal = Space.Side), underline = true)
        SectionLabel("End (HH:MM)")
        Input(end, { end = it; commit() }, "17:00", Modifier.padding(horizontal = Space.Side), underline = true)
        SectionLabel("Mode")
        modes.forEach { m -> CheckRow(m.name, modeId == m.id, { modeId = m.id; commit() }) }
        Note("Saved once both times and a mode are filled in.")
        if (w != null) ListRow("Remove window", onClick = { onChange(null); onBack() })
    }
}

@Composable
private fun ModePage(m: Mode, onBack: () -> Unit, onChange: (Mode) -> Unit) {
    val ctx = LocalContext.current
    var name by remember(m.id) { mutableStateOf(m.name) }
    var cap by remember(m.id) { mutableStateOf(if (m.capMinutes == 0) "" else m.capMinutes.toString()) }
    var delaySec by remember(m.id) { mutableStateOf(if (m.delaySeconds == 0) "" else m.delaySeconds.toString()) }
    var picking by remember(m.id) { mutableStateOf(0) }

    if (picking != 0) {
        val chosen = when (picking) { 1 -> m.packages; 2 -> m.delayPackages; else -> m.blockPackages }
        AppChooser(
            title = when (picking) { 1 -> "Apps shown"; 2 -> "Apps that pause"; else -> "Apps blocked" },
            help = when (picking) {
                1 -> "None ticked means all apps are shown."
                2 -> "These wait before they open."
                else -> "These do not open while this mode is on, wherever you tap them."
            },
            chosen = chosen,
            onChange = {
                onChange(when (picking) { 1 -> m.copy(packages = it); 2 -> m.copy(delayPackages = it); else -> m.copy(blockPackages = it) })
            },
            onDone = { picking = 0 },
        )
        return
    }

    BackHandler(onBack = onBack)
    Screen {
        Header(m.name, onBack = onBack)
        Rule()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            SectionLabel("Name")
            Input(name, { name = it; if (it.isNotBlank()) onChange(m.copy(name = it)) }, m.name, Modifier.padding(horizontal = Space.Side), underline = true)
            SectionLabel("Daily screen-time cap, minutes")
            Input(cap, { cap = it; onChange(m.copy(capMinutes = it.toIntOrNull()?.coerceIn(0, 1440) ?: 0)) }, "None", Modifier.padding(horizontal = Space.Side), underline = true)
            if (m.capMinutes > 0 && !UsageReader.granted(ctx)) Note("The cap needs Usage access (in Settings). Until then it never runs out.")
            SectionLabel("Pause before opening, seconds")
            Input(delaySec, { delaySec = it; onChange(m.copy(delaySeconds = it.toIntOrNull()?.coerceIn(0, 120) ?: 0)) }, "None", Modifier.padding(horizontal = Space.Side), underline = true)
            SectionLabel("Apps")
            ListRow("Apps shown", trailing = if (m.packages.isEmpty()) "All" else "${m.packages.size}", onClick = { picking = 1 })
            ListRow("Apps blocked", trailing = "${m.blockPackages.size}", onClick = { picking = 3 })
            ListRow("Apps that get the pause", trailing = "${m.delayPackages.size}", onClick = { picking = 2 })
            CheckRow("Grayscale", m.grayscale, { onChange(m.copy(grayscale = !m.grayscale)) })
        }
    }
}

/** Tick apps from the phone's list. Never offers apps that are always shown (calls, messages, Settings, money). */
@Composable
private fun AppChooser(title: String, help: String, chosen: Set<String>, onChange: (Set<String>) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val apps = remember { com.rohan.calmports.ports.PortedApps.launchable(ctx).filter { !ModeEngine.exempt(it.packageName) } }
    BackHandler(onBack = onDone)
    Screen {
        Header(title, onBack = onDone)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            item { Note(help) }
            items(apps, key = { it.packageName }) { a ->
                val on = a.packageName in chosen
                CheckRow(a.label, on, { onChange(if (on) chosen - a.packageName else chosen + a.packageName) })
            }
        }
    }
}
