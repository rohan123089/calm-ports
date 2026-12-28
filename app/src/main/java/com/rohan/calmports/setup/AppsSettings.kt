package com.rohan.calmports.setup

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CheckRow
import com.rohan.calmports.ui.Choice
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Space

/** The things you can switch on for any one app. */
enum class AppSwitch(val title: String, val short: String) {
    Pinned("Pinned at the top of Search", "Pinned"),
    Inbox("Shows in Messages", "Messages"),
    Calm("Opens as plain text", "Plain"),
    Hidden("Hidden from the app list", "Hidden"),
}

/** [on] holds the packages each switch is on for; [noCalm] are apps that can never open as plain text. */
data class AppSettingsUi(
    val apps: List<PortedApp>,
    val on: Map<AppSwitch, Set<String>> = emptyMap(),
    val noCalm: Set<String> = emptySet(),
    val pinsFull: Boolean = false,
) {
    fun has(switch: AppSwitch, app: PortedApp) = app.packageName in on[switch].orEmpty()
    fun summary(app: PortedApp) = AppSwitch.values().filter { has(it, app) }.joinToString { it.short }
}

/** Every app once. Tap one and its switches open under it. The line at the top narrows the list to one switch. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppsSettingsContent(
    ui: AppSettingsUi,
    onBack: () -> Unit = {},
    onOrder: () -> Unit = {},
    startOpen: String? = null,
    startOnly: AppSwitch? = null,
    onSwitch: (PortedApp, AppSwitch) -> Unit = { _, _ -> },
) {
    var open by remember { mutableStateOf(startOpen) }
    var find by remember { mutableStateOf("") }
    // Apps with something on first, as they were when the page opened, so rows do not jump as you tap.
    val ordered = remember(ui.apps) { ui.apps.sortedBy { ui.summary(it).isEmpty() } }
    var only by remember { mutableStateOf(startOnly) }
    // As it was when you chose it, so an app you switch off stays where it is until you leave.
    val narrowed = remember(only, ui.apps) { only?.let { s -> ui.on[s].orEmpty() } }
    val shown = ordered.filter { (narrowed == null || it.packageName in narrowed) && it.label.contains(find.trim(), ignoreCase = true) }
    Screen {
        Header("Apps", onBack = onBack)
        Rule()
        Input(find, { find = it }, "Find an app", Modifier.padding(horizontal = Space.Side), underline = true)
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Choice("All", only == null, { only = null; open = null })
            AppSwitch.values().forEach { s -> Choice(s.short, only == s, { only = s; open = null }) }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (find.isBlank() && only == AppSwitch.Pinned && ui.on[AppSwitch.Pinned].orEmpty().size > 1) {
                item { ListRow("Order of pinned apps", color = Calm.Quiet, onClick = onOrder) }
            }
            items(shown, key = { it.packageName }) { app ->
                Column {
                    ListRow(app.label, trailing = ui.summary(app), onClick = { open = if (open == app.packageName) null else app.packageName })
                    AnimatedVisibility(
                        open == app.packageName,
                        enter = expandVertically(tween(240)) + fadeIn(tween(240)),
                        exit = shrinkVertically(tween(200)) + fadeOut(tween(120)),
                    ) {
                        Column(Modifier.padding(start = 16.dp, bottom = 12.dp)) {
                            AppSwitch.values().forEach { s ->
                                val on = ui.has(s, app)
                                val why = when {
                                    on -> null
                                    s == AppSwitch.Calm && app.packageName in ui.noCalm -> "Not for money, password and system apps"
                                    s == AppSwitch.Pinned && ui.pinsFull -> "Six are pinned already. Unpin one first"
                                    else -> null
                                }
                                CheckRow(s.title, on, { onSwitch(app, s) }, enabled = why == null, detail = why)
                            }
                        }
                    }
                }
            }
            if (shown.isEmpty() && ui.apps.isNotEmpty()) item { Note(if (find.isBlank()) "None yet. Pick All, tap an app and switch it on." else "No app called that.") }
        }
    }
}

/** Where Calm ports gets things from, outside the phone's own apps. */
@Composable
fun ConnectionsContent(kulaConnected: Boolean, syncState: String, onSync: () -> Unit, driveCount: Int, onBack: () -> Unit, onSetup: () -> Unit, onDisconnectKula: () -> Unit, onDrives: () -> Unit, onAiApps: () -> Unit) {
    var kulaOpen by remember { mutableStateOf(false) }
    Screen {
        Header("Connections", onBack = onBack)
        Rule()
        ListRow(
            "Kula folder", detail = "Your notes and to-dos", trailing = if (kulaConnected) "On" else "Off",
            onClick = { if (kulaConnected) kulaOpen = !kulaOpen else onSetup() },
        )
        // Behind a second tap, so a stray one can't cut Kula off.
        AnimatedVisibility(kulaOpen && kulaConnected) {
            Column(Modifier.padding(start = 16.dp)) {
                ListRow("Change in Setup", color = Calm.Quiet, onClick = onSetup)
                ListRow("Disconnect", color = Calm.Quiet, onClick = { kulaOpen = false; onDisconnectKula() })
            }
        }
        ListRow("Sync with laptop", detail = "Without Satchel", trailing = syncState, onClick = onSync)
        ListRow("Google Drives", detail = "Files that Search can find", trailing = if (driveCount == 0) "None" else "$driveCount", onClick = onDrives)
        ListRow("AI apps", detail = "Check what works with each one", trailing = "Test", onClick = onAiApps)
    }
}
