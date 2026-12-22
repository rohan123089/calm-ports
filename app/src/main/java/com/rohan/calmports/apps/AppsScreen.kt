package com.rohan.calmports.apps

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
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
import com.rohan.calmports.ui.Type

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
    /** Searches the web for what is typed. */
    fun web() {}
    fun voice() {}
    fun lens() {}
    fun open(app: PortedApp) {}
    fun toggleHome(app: PortedApp) {}
    fun settings() {}
    fun kulaInbox() {}
}

fun AppsUi.shown(): List<PortedApp> =
    if (query.isBlank()) apps else searchable.filter { it.label.contains(query.trim(), ignoreCase = true) }

@Composable
fun AppsContent(ui: AppsUi, actions: AppsActions, autoFocus: Boolean = true) {
    var expanded by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Like the Pixel drawer, typing works at once. A window just opened may not have focus yet, so wait for it.
    val focused = LocalWindowInfo.current.isWindowFocused
    var raised by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (autoFocus && focused && !raised) {
            focus.requestFocus()
            keyboard?.show()
            raised = true
        }
    }
    val shown = ui.shown()
    Screen {
        Header("Apps", onBack = actions::back)
        // The Pixel search bar, in black and white: one pill, with voice and Lens at its end.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                .border(1.dp, Calm.Line, RoundedCornerShape(50))
                .padding(start = 20.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Input(
                ui.query,
                actions::query,
                "Search",
                Modifier.weight(1f).focusRequester(focus),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    // A command first, then the best app, then the web.
                    if (ui.command != null) actions.runCommand()
                    else if (ui.query.isNotBlank()) shown.firstOrNull()?.let(actions::open) ?: actions.web()
                }),
            )
            if (ui.query.isNotEmpty()) {
                Action("Clear", { actions.query("") }, color = Calm.Quiet, style = Type.Detail, align = Alignment.Center)
            } else {
                Action("Voice", actions::voice, color = Calm.Quiet, style = Type.Detail, align = Alignment.Center)
                Action("Lens", actions::lens, color = Calm.Quiet, style = Type.Detail, align = Alignment.Center)
            }
        }
        if (ui.notice.isNotEmpty()) Note(ui.notice)
        LazyColumn(Modifier.fillMaxSize()) {
            ui.command?.let { c -> item(key = "command") { ListRow(c, onClick = actions::runCommand) } }
            items(shown, key = { it.packageName }) { app ->
                val calm = app.packageName in ui.calm
                val onHome = app.packageName in ui.favorites
                val tags = listOfNotNull(if (onHome) "home" else null, if (calm) "calm" else null)
                    .joinToString(" \u00B7 ")
                    .ifEmpty { null }
                ListRow(
                    app.label,
                    trailing = tags,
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
                    }
                    Rule()
                }
            }
            if (ui.query.isNotBlank() && ui.command == null) item(key = "web") {
                ListRow("Search the web", detail = ui.query.trim(), onClick = actions::web)
            }
            if (ui.query.isBlank()) item(key = "settings") {
                Rule()
                Note("Also: todo call mum friday, note \u2026, read \u2026")
                Note("Long-press an app to put it on Home. Calm apps are chosen in Settings.")
                ListRow("Kula inbox", color = Calm.Quiet, onClick = actions::kulaInbox)
                ListRow("Settings", color = Calm.Quiet, onClick = actions::settings)
            }
        }
    }
}
