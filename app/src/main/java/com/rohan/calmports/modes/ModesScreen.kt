package com.rohan.calmports.modes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rohan.calmports.ui.Calm

/** Edit modes, the two daily windows, grayscale, delays and the seal. Plain black text. */
@Composable
fun ModesScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { ModeStore(ctx) }
    val policy = remember { SealPolicy() }
    var modes by remember { mutableStateOf(store.modes()) }
    var schedule by remember { mutableStateOf(store.schedule()) }
    var override by remember { mutableStateOf(store.override()) }
    var seal by remember { mutableStateOf(store.seal()) }
    var note by remember { mutableStateOf<String?>(null) }
    BackHandler(onBack = onClose)

    val editable = policy.canEdit(seal)
    fun saveModes(next: List<Mode>) { if (!editable) return; modes = next; store.saveModes(next); ModeEngine.applyGrayscale(ctx) }
    fun saveSchedule(next: Schedule) { if (!editable) return; schedule = next; store.saveSchedule(next); ModeEngine.applyGrayscale(ctx) }
    fun saveOverride(id: Int?) { if (!editable) return; override = id; store.setOverride(id); ModeEngine.applyGrayscale(ctx) }
    fun saveSeal(next: SealState) { seal = next; store.saveSeal(next) }

    Column(
        Modifier.fillMaxSize().background(Calm.Black).statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row2("Modes", "Close", onClose)
        Rule()

        // Seal
        Head("Seal")
        if (seal.sealed) {
            Line(
                if (policy.passActive(seal)) "Sealed. Emergency pass running, ${(policy.passRemainingMs(seal) + 59_999) / 60_000} min left."
                else "Sealed. Rules cannot be changed here.",
            )
        } else {
            Line("Not sealed.")
        }
        Line("Emergency passes left this month: ${policy.passesLeft(seal)} of ${SealPolicy.PASSES_PER_MONTH} (${SealPolicy.PASS_MINUTES} minutes each).", quiet = true)
        if (!seal.sealed) Act("Seal the rules") { saveSeal(policy.seal(seal)) }
        else if (editable) Act("Unseal") { saveSeal(policy.unseal(seal)) }
        if (!policy.passActive(seal) && policy.passesLeft(seal) > 0) {
            Act("Use an emergency pass") { policy.startPass(seal)?.let { saveSeal(it) } ?: run { note = "No pass available." } }
        }
        Line("Sealing only works inside this app. Calls, messages, Settings and safety apps are never blocked, and you can still uninstall.", quiet = true)
        Rule()

        // Override
        Head("Now")
        val current = Modes.activeMode(Modes.minuteOfDay(java.time.LocalTime.now()), modes, schedule, override)
        Line("Current mode: ${current?.name ?: "none"}")
        Act(if (override == null) "Following the schedule" else "Back to the schedule") { saveOverride(null) }
        modes.forEach { m ->
            Act((if (override == m.id) "[x] " else "[ ] ") + "Use ${m.name} now") { saveOverride(m.id) }
        }
        Rule()

        // Windows
        Head("Daily windows")
        for (i in 0 until Schedule.MAX_WINDOWS) {
            val w = schedule.windows.getOrNull(i)
            WindowEditor(i + 1, w, modes, editable) { next ->
                val list = schedule.windows.toMutableList()
                if (next == null) { if (i < list.size) list.removeAt(i) }
                else if (i < list.size) list[i] = next else list.add(next)
                saveSchedule(Schedule(list))
            }
        }
        Rule()

        // Modes
        Head("Modes")
        modes.forEachIndexed { idx, m ->
            ModeEditor(m, editable) { next ->
                saveModes(modes.toMutableList().also { it[idx] = next })
            }
            Rule()
        }

        // Grayscale permission
        Head("Grayscale")
        if (GrayscaleController.canWrite(ctx)) {
            Line("Permission granted. Grayscale follows the current mode.")
        } else {
            Line("Needs a one-time permission from a computer:")
            Line(GrayscaleController.ADB_COMMAND, quiet = true)
        }
        if (!editable) Line("Sealed: editing is locked.", quiet = true)
        note?.let { Line(it, quiet = true) }
    }
}

@Composable
private fun WindowEditor(n: Int, w: TimeWindow?, modes: List<Mode>, editable: Boolean, onChange: (TimeWindow?) -> Unit) {
    var start by remember(w) { mutableStateOf(w?.let { Modes.format(it.startMinute) } ?: "") }
    var end by remember(w) { mutableStateOf(w?.let { Modes.format(it.endMinute) } ?: "") }
    Line("Window $n" + if (w == null) " (off)" else "")
    Field("Start HH:MM", start, editable) { start = it }
    Field("End HH:MM", end, editable) { end = it }
    val s = Modes.parse(start)
    val e = Modes.parse(end)
    modes.forEach { m ->
        Act((if (w?.modeId == m.id) "[x] " else "[ ] ") + m.name, enabled = editable) {
            if (s != null && e != null) onChange(TimeWindow(s, e, m.id))
        }
    }
    if (w != null) Act("Remove window $n", enabled = editable) { onChange(null) }
}

@Composable
private fun ModeEditor(m: Mode, editable: Boolean, onChange: (Mode) -> Unit) {
    var name by remember(m.id) { mutableStateOf(m.name) }
    var apps by remember(m.id) { mutableStateOf(m.packages) }
    var delayApps by remember(m.id) { mutableStateOf(m.delayPackages) }
    var picking by remember(m.id) { mutableStateOf(0) }
    var cap by remember(m.id) { mutableStateOf(if (m.capMinutes == 0) "" else m.capMinutes.toString()) }
    var delaySec by remember(m.id) { mutableStateOf(if (m.delaySeconds == 0) "" else m.delaySeconds.toString()) }
    fun pkgs(t: String) = t.split(",", "\n", " ").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    fun commit(gray: Boolean = m.grayscale) = onChange(
        m.copy(
            name = name.ifBlank { m.name },
            packages = apps,
            delayPackages = delayApps,
            capMinutes = cap.toIntOrNull()?.coerceIn(0, 1440) ?: 0,
            delaySeconds = delaySec.toIntOrNull()?.coerceIn(0, 120) ?: 0,
            grayscale = gray,
        ),
    )
    if (picking != 0) {
        val chosen = if (picking == 1) apps else delayApps
        AppChooser(
            title = if (picking == 1) "Apps shown in this mode (none ticked = all)" else "Apps that get the pause",
            chosen = chosen,
            onChange = { if (picking == 1) apps = it else delayApps = it },
            onDone = { picking = 0; commit() },
        )
        return
    }
    Field("Name", name, editable) { name = it }
    Act("Apps shown: " + if (apps.isEmpty()) "all" else "${apps.size} chosen", enabled = editable) { picking = 1 }
    Field("Daily screen-time cap in minutes (empty = none)", cap, editable) { cap = it }
    Field("Pause before opening, seconds (empty = none)", delaySec, editable) { delaySec = it }
    Act("Apps that get the pause: ${delayApps.size} chosen", enabled = editable) { picking = 2 }
    Act((if (m.grayscale) "[x] " else "[ ] ") + "Grayscale", enabled = editable) { commit(!m.grayscale) }
    Act("Save ${m.name}", enabled = editable) { commit() }
}

/** Tick apps from the phone's list. Never offers apps that are always shown (calls, messages, Settings, money). */
@Composable
private fun AppChooser(title: String, chosen: Set<String>, onChange: (Set<String>) -> Unit, onDone: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val apps = remember { com.rohan.calmports.ports.PortedApps.launchable(ctx).filter { !ModeEngine.exempt(it.packageName) } }
    Line(title, quiet = true)
    Act("Done", onClick = onDone)
    apps.forEach { a ->
        val on = a.packageName in chosen
        Act((if (on) "[x] " else "[ ] ") + a.label) { onChange(if (on) chosen - a.packageName else chosen + a.packageName) }
    }
    Act("Done", onClick = onDone)
}

@Composable
private fun Row2(title: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, color = Calm.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Text(action, color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onAction).padding(vertical = 8.dp))
    }
}

@Composable private fun Rule() = HorizontalDivider(color = Calm.Line, modifier = Modifier.padding(vertical = 10.dp))

@Composable private fun Head(t: String) = Text(t, color = Calm.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))

@Composable private fun Line(t: String, quiet: Boolean = false) =
    Text(t, color = if (quiet) Calm.Quiet else Calm.Text, fontSize = if (quiet) 14.sp else 16.sp, modifier = Modifier.padding(vertical = 4.dp))

@Composable
private fun Act(t: String, enabled: Boolean = true, onClick: () -> Unit) =
    Text(
        t,
        color = if (enabled) Calm.Text else Calm.Quiet,
        fontSize = 17.sp,
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 10.dp),
    )

@Composable
private fun Field(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    Text(label, color = Calm.Quiet, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    BasicTextField(
        value = value,
        onValueChange = { if (enabled) onChange(it) },
        enabled = enabled,
        textStyle = TextStyle(color = if (enabled) Calm.Text else Calm.Quiet, fontSize = 17.sp),
        cursorBrush = SolidColor(Calm.Text),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
    HorizontalDivider(color = Calm.Line)
}
