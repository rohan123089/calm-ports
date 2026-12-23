package com.rohan.calmports.apps

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import com.rohan.calmports.home.SearchKind
import com.rohan.calmports.home.SearchResult
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.SectionLabel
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
    /** Ranked results from local background search (Apps, Calendar, Kula, To read, Inbox, settings). */
    val localResults: List<SearchResult> = emptyList(),
    /** True while local sources are quietly indexing in the background. */
    val indexing: Boolean = false,
    /** Offline calculator answer if [query] is a math expression. */
    val calcResult: String? = null,
    /** Normalized URL if [query] is a link or bare domain. */
    val openUrl: String? = null,
    /** Dialable phone number if [query] looks like a phone number. */
    val phoneNumber: String? = null,
    /** Full text preview shown when expanding a Calendar / Note / To-do / text-only To read result inline. */
    val expandedDetails: Map<String, String> = emptyMap(),
    /** Raw phone numbers keyed by contact search entry id. */
    val contactPhones: Map<String, String> = emptyMap(),
)

interface AppsActions {
    fun back() {}
    fun query(text: String) {}
    fun runCommand() {}
    fun copyCalc(value: String) {}
    fun openUrl(url: String) {}
    fun callNumber(number: String) {}
    fun messageNumber(number: String) {}
    /** Opens the query in the Google app (not Chrome). */
    fun web() {}
    /** Opens the query in Google Drive. */
    fun drive() {}
    fun voice() {}
    fun lens() {}
    fun open(app: PortedApp) {}
    fun openResult(result: SearchResult) {}
    fun tickTodo(result: SearchResult) {}
    fun toggleHome(app: PortedApp) {}
    fun settings() {}
    fun kulaInbox() {}
}

fun AppsUi.shown(): List<PortedApp> {
    if (query.isBlank()) return apps
    val rankedApps = localResults.filter { it.entry.kind == SearchKind.App }
    if (rankedApps.isNotEmpty()) {
        val byPkg = searchable.associateBy { it.packageName }
        return rankedApps.mapNotNull { byPkg[it.entry.id.removePrefix("app:")] }
    }
    return searchable.filter { it.label.contains(query.trim(), ignoreCase = true) }
}

@Composable
fun AppsContent(ui: AppsUi, actions: AppsActions, autoFocus: Boolean = true) {
    var expandedApp by remember { mutableStateOf<String?>(null) }
    var expandedResult by remember(ui.query) { mutableStateOf<String?>(null) }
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
    val nonAppResults = remember(ui.localResults) { ui.localResults.filter { it.entry.kind != SearchKind.App } }
    val grouped = remember(nonAppResults) {
        nonAppResults.groupBy { it.entry.kind }.toList().sortedBy { it.first.priority }
    }
    Screen {
        // Keep Settings pinned in the header so it's always one tap away, never buried below apps.
        Header("Search", onBack = actions::back) {
            Action("Settings", actions::settings, color = Calm.Quiet, align = Alignment.Center)
        }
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
                    when {
                        ui.command != null -> actions.runCommand()
                        ui.calcResult != null -> actions.copyCalc(ui.calcResult)
                        ui.openUrl != null -> actions.openUrl(ui.openUrl)
                        ui.phoneNumber != null -> actions.callNumber(ui.phoneNumber)
                        ui.query.isBlank() -> Unit
                        shown.isNotEmpty() -> actions.open(shown.first())
                        nonAppResults.isNotEmpty() -> actions.openResult(nonAppResults.first())
                        else -> actions.web()
                    }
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
            ui.command?.let { c ->
                item(key = "command") {
                    ListRow(c, onClick = actions::runCommand)
                    Rule()
                }
            }
            ui.calcResult?.let { ans ->
                item(key = "calc") {
                    ListRow("= $ans", detail = "${ui.query.trim()}  \u00B7  tap to copy", onClick = { actions.copyCalc(ans) })
                    Rule()
                }
            }
            ui.openUrl?.let { link ->
                item(key = "smart-url") {
                    ListRow("Open link", detail = link, onClick = { actions.openUrl(link) })
                    Rule()
                }
            }
            ui.phoneNumber?.let { num ->
                item(key = "smart-phone") {
                    ListRow("Call", detail = num, onClick = { actions.callNumber(num) })
                    Rule()
                }
            }
            if (ui.query.isBlank()) {
                item(key = "quick-starters") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Space.Side),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Action("todo", { actions.query("todo ") }, color = Calm.Quiet, style = Type.Detail)
                        Action("note", { actions.query("note ") }, color = Calm.Quiet, style = Type.Detail)
                        Action("read", { actions.query("read ") }, color = Calm.Quiet, style = Type.Detail)
                        Action("Kula inbox", actions::kulaInbox, color = Calm.Quiet, style = Type.Detail, align = Alignment.CenterEnd, modifier = Modifier.weight(1f))
                    }
                    Rule()
                }
            }
            if (ui.query.isNotBlank() && shown.isNotEmpty()) {
                item(key = "hdr-apps") { SectionLabel("Apps") }
            }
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
                    onLongClick = { expandedApp = if (expandedApp == app.packageName) null else app.packageName },
                )
                if (expandedApp == app.packageName) {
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
            if (ui.query.isNotBlank() && ui.command == null) {
                grouped.forEach { (kind, hits) ->
                    item(key = "hdr-${kind.name}") { SectionLabel(kind.label) }
                    items(hits, key = { it.entry.id }) { hit ->
                        val isExpandable = kind == SearchKind.Note ||
                            kind == SearchKind.Todo ||
                            kind == SearchKind.Calendar ||
                            kind == SearchKind.Contact ||
                            (kind == SearchKind.ToRead && !ui.expandedDetails[hit.entry.id].isNullOrBlank())
                        val isOpen = expandedResult == hit.entry.id
                        val fullDetail = if (isOpen) ui.expandedDetails[hit.entry.id] ?: hit.entry.detail else hit.entry.detail
                        ListRow(
                            hit.entry.title,
                            detail = fullDetail.ifEmpty { null },
                            trailing = hit.entry.trailing.ifEmpty { null },
                            titleLines = if (isOpen) Int.MAX_VALUE else 2,
                            onClick = {
                                if (isExpandable) expandedResult = if (isOpen) null else hit.entry.id
                                else actions.openResult(hit)
                            },
                        )
                        if (isOpen && isExpandable) {
                            when (kind) {
                                SearchKind.Todo -> {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = Space.Side),
                                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                                    ) {
                                        Action("Mark done", { actions.tickTodo(hit) })
                                        Action("Open Calendar", { actions.openResult(hit) }, color = Calm.Quiet)
                                    }
                                    Rule()
                                }
                                SearchKind.Note -> {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = Space.Side),
                                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                                    ) {
                                        Action("Open Kula inbox", { actions.openResult(hit) }, color = Calm.Quiet)
                                    }
                                    Rule()
                                }
                                SearchKind.Calendar -> {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = Space.Side),
                                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                                    ) {
                                        Action("Open in Calendar", { actions.openResult(hit) }, color = Calm.Quiet)
                                    }
                                    Rule()
                                }
                                SearchKind.Contact -> {
                                    val phone = ui.contactPhones[hit.entry.id] ?: hit.entry.detail
                                    if (phone.isNotBlank()) {
                                        Row(
                                            Modifier.fillMaxWidth().padding(horizontal = Space.Side),
                                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                                        ) {
                                            Action("Call", { actions.callNumber(phone) })
                                            Action("Message", { actions.messageNumber(phone) }, color = Calm.Quiet)
                                        }
                                    } else {
                                        Note("No phone number saved.")
                                    }
                                    Rule()
                                }
                                SearchKind.ToRead -> {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = Space.Side),
                                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                                    ) {
                                        Action("Open To read", { actions.openResult(hit) }, color = Calm.Quiet)
                                    }
                                    Rule()
                                }
                                else -> Unit
                            }
                        }
                    }
                }
                if (ui.indexing && grouped.isEmpty() && shown.isEmpty()) {
                    item(key = "indexing") { Note("Searching calendar, notes, and inbox\u2026") }
                } else if (grouped.isEmpty() && shown.isEmpty() && ui.calcResult == null && ui.openUrl == null && ui.phoneNumber == null) {
                    item(key = "empty-local") { Note("No local matches.") }
                }
                item(key = "external-hdr") {
                    Rule()
                    SectionLabel("More")
                }
                item(key = "google-app") {
                    ListRow("Search in Google", detail = ui.query.trim(), onClick = actions::web)
                }
                item(key = "google-drive") {
                    ListRow("Search Google Drive", detail = ui.query.trim(), onClick = actions::drive)
                }
            }
            if (ui.query.isBlank()) item(key = "footer-hint") {
                Rule()
                Note("Long-press an app to put it on Home. Calm apps are chosen in Settings.")
            }
        }
    }
}
