package com.rohan.calmports.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Space

data class AppsUi(
    /** Every app to list when nothing is typed. */
    val apps: List<PortedApp>,
    /** Every app, for searching: a mode hides apps from the list but search still finds them. */
    val searchable: List<PortedApp> = apps,
    val calm: Set<String> = emptySet(),
    val favorites: List<String> = emptyList(),
    val query: String = "",
    /** What typing would do ("Add to-do: ..."), if it is a command. */
    val command: String? = null,
    val notice: String = "",
)

interface AppsActions {
    fun back() {}
    fun query(text: String) {}
    fun runCommand() {}
    fun open(app: PortedApp) {}
    fun toggleHome(app: PortedApp) {}
    fun toggleCalm(app: PortedApp) {}
    fun canBeCalm(app: PortedApp): Boolean = true
    fun settings() {}
    fun kulaInbox() {}
}

fun AppsUi.shown(): List<PortedApp> =
    if (query.isBlank()) apps else searchable.filter { it.label.contains(query.trim(), ignoreCase = true) }

@Composable
fun AppsContent(ui: AppsUi, actions: AppsActions, autoFocus: Boolean = true) {
    var expanded by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (autoFocus) focus.requestFocus() }
    val shown = ui.shown()
    Screen {
        Header("Apps", onBack = actions::back)
        Input(
            ui.query,
            actions::query,
            "Search, or: todo call mum friday",
            Modifier.padding(horizontal = Space.Side).focusRequester(focus),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = {
                if (ui.command != null) actions.runCommand()
                else if (ui.query.isNotBlank()) shown.firstOrNull()?.let(actions::open)
            }),
        )
        Rule()
        if (ui.notice.isNotEmpty()) Note(ui.notice)
        LazyColumn(Modifier.fillMaxSize()) {
            ui.command?.let { c -> item(key = "command") { ListRow(c, onClick = actions::runCommand) } }
            items(shown, key = { it.packageName }) { app ->
                val calm = app.packageName in ui.calm
                val onHome = app.packageName in ui.favorites
                ListRow(
                    app.label,
                    trailing = if (calm) "calm" else null,
                    onClick = { actions.open(app) },
                    onLongClick = { expanded = if (expanded == app.packageName) null else app.packageName },
                )
                if (expanded == app.packageName) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        val full = !onHome && ui.favorites.size >= Favorites.MAX
                        Action(
                            if (onHome) "Remove from Home" else if (full) "Home is full" else "Add to Home",
                            { actions.toggleHome(app) }, enabled = !full,
                        )
                        if (actions.canBeCalm(app)) {
                            Action(if (calm) "Open normally" else "Open calmly", { actions.toggleCalm(app) })
                        }
                    }
                    Rule()
                }
            }
            if (ui.query.isBlank()) item(key = "settings") {
                Rule()
                Note("Long-press an app to put it on Home or open it calmly.")
                ListRow("Kula inbox", color = Calm.Quiet, onClick = actions::kulaInbox)
                ListRow("Settings", color = Calm.Quiet, onClick = actions::settings)
            }
        }
    }
}
