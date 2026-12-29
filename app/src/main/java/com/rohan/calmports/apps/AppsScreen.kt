package com.rohan.calmports.apps

import com.rohan.calmports.ui.swipeToFinish
import com.rohan.calmports.ui.ghostText
import androidx.compose.runtime.mutableIntStateOf
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rohan.calmports.home.PersonQuery
import com.rohan.calmports.home.SearchKind
import com.rohan.calmports.home.SearchResult
import com.rohan.calmports.home.Suggestion
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

data class AppsUi(
    /** Every app to list when nothing is typed. */
    val apps: List<PortedApp>,
    /** Every app, for searching: ones you hid are off the list but still found. Ones a mode hides are in neither. */
    val searchable: List<PortedApp> = apps,
    val calm: Set<String> = emptySet(),
    val favorites: List<String> = emptyList(),
    /** Package names hidden from the drawer (still searchable by name). */
    val hidden: Set<String> = emptySet(),
    /** Apps no longer on the phone but kept here to download again. */
    val archived: List<PortedApp> = emptyList(),
    /** Those being downloaded right now. */
    val restoring: Set<String> = emptySet(),
    val query: String = "",
    /** A to-do, note or link the words look like, with nothing typed in front. Offered, never done by itself. */
    val offer: String? = null,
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
    /** Live inline results fetched quietly across all connected Google Drive accounts. */
    val driveResults: List<SearchResult> = emptyList(),
    /** True while Google Drive accounts are being queried in the background. */
    val driveSearching: Boolean = false,
    /** True if one or more connected Google Drive accounts need consent refreshed in Settings. */
    val driveNeedsReconnect: Boolean = false,
    /** The rest of what is probably being typed, in grey after the cursor. */
    val ghost: String = "",
    /** Whole searches to pick from: past ones, then Google's. */
    val suggestions: List<Suggestion> = emptyList(),
    /** People for "call pri" or "text pri", and which of the two it was. */
    val people: List<SearchResult> = emptyList(),
    val personVerb: PersonQuery.Verb? = null,
)

interface AppsActions {
    fun back() {}
    fun query(text: String) {}
    fun runCommand() {}
    /** Saves what [AppsUi.offer] says. */
    fun takeOffer() {}
    fun removal(app: PortedApp): Removal = Removal.None
    /** Archives or deletes an app and keeps it on the shelf. Android asks first. */
    fun remove(app: PortedApp) {}
    /** Takes an app off the shelf for good. */
    fun forgetApp(app: PortedApp) {}
    fun copyCalc(value: String) {}
    fun openUrl(url: String) {}
    fun callNumber(number: String) {}
    fun messageNumber(number: String) {}
    /** Opens the query in the Google app (not Chrome). */
    fun web() {}
    /** Searches Google for a suggestion. */
    fun searchFor(text: String) {}
    /** Forgets a past search. */
    fun forget(text: String) {}
    /** Calls or messages someone offered in [AppsUi.people]. */
    fun person(result: SearchResult) {}
    /** Opens the query in Google Drive. */
    fun drive() {}
    /** Opens Google Drives management in Settings. */
    fun driveAccounts() {}
    fun open(app: PortedApp) {}
    fun openResult(result: SearchResult) {}
    fun tickTodo(result: SearchResult) {}
    fun toggleHome(app: PortedApp) {}
    fun toggleHidden(app: PortedApp) {}
    fun settings() {}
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
fun AppsContent(ui: AppsUi, actions: AppsActions, autoFocus: Boolean = true, rises: Boolean = false) {
    var expandedApp by remember { mutableStateOf<String?>(null) }
    var expandedPinned by remember { mutableStateOf<String?>(null) }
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
    val archivedNow = remember(ui.archived) { ui.archived.mapTo(HashSet()) { it.packageName } }
    val hiddenApps = remember(ui.searchable, ui.hidden, archivedNow) {
        ui.searchable.filter { it.packageName in ui.hidden && it.packageName !in archivedNow }
    }
    val shelf = rememberPullShelf()
    val blank = ui.query.isBlank()
    LaunchedEffect(blank) { if (!blank) shelf.close() }
    val pinnedApps = remember(ui.favorites, ui.apps, ui.archived) {
        val byPkg = (ui.apps + ui.archived).associateBy { it.packageName }
        ui.favorites.mapNotNull { byPkg[it] }
    }
    val nonAppResults = remember(ui.localResults) { ui.localResults.filter { it.entry.kind != SearchKind.App } }
    val grouped = remember(nonAppResults) {
        nonAppResults.groupBy { it.entry.kind }.toList().sortedBy { it.first.priority }
    }
    // Scrolling means reading, not typing, so the keyboard gets out of the way. A tap on the search box brings it back.
    val list = rememberLazyListState()
    // Listened to rather than read here, or every row is made again in the frame a swipe starts.
    LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) keyboard?.hide() } }
    val typing = WindowInsets.ime
    val density = LocalDensity.current
    val away = rememberSwipeAway(
        begin = { keyboard?.hide() },
        // Taking the search box away while the keyboard is still sliding down makes the keyboard jump back up for a moment.
        clear = {
            withTimeoutOrNull(400) {
                snapshotFlow { typing.getBottom(density) }.first { it == 0 }
                repeat(2) { withFrameNanos {} }
            }
        },
        rises = rises,
    ) { actions.back() }
    BackHandler { away.leave() }
    Screen(whole = Modifier.swipesAway(away), keyboard = false) {
        // The Pixel search bar, in black and white: one pill. The keyboard has its own microphone.
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)
                .border(1.dp, Calm.Line, RoundedCornerShape(50))
                .padding(start = 20.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SearchInput(
                ui.query,
                ui.ghost,
                actions::query,
                Modifier.weight(1f).focusRequester(focus),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    when {
                        ui.command != null -> actions.runCommand()
                        ui.calcResult != null -> actions.copyCalc(ui.calcResult)
                        ui.openUrl != null -> actions.openUrl(ui.openUrl)
                        ui.phoneNumber != null -> actions.callNumber(ui.phoneNumber)
                        ui.query.isBlank() -> Unit
                        ui.people.isNotEmpty() -> actions.person(ui.people.first())
                        shown.isNotEmpty() -> actions.open(shown.first())
                        nonAppResults.isNotEmpty() -> actions.openResult(nonAppResults.first())
                        ui.driveResults.isNotEmpty() -> actions.openResult(ui.driveResults.first())
                        else -> actions.web()
                    }
                }),
            )
            if (ui.query.isNotEmpty()) {
                Action("Clear", { actions.query("") }, color = Calm.Quiet, style = Type.Detail, align = Alignment.Center)
            } else {
                Action("Settings", actions::settings, color = Calm.Quiet, style = Type.Detail, align = Alignment.Center)
            }
        }
        if (ui.notice.isNotEmpty()) Note(ui.notice)
        LazyColumn(Modifier.fillMaxSize().pullsShelf(shelf, enabled = blank), state = list) {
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
                    ListRow("Open link", detail = link, links = false, onClick = { actions.openUrl(link) })
                    Rule()
                }
            }
            ui.phoneNumber?.let { num ->
                item(key = "smart-phone") {
                    ListRow("Call", detail = num, onClick = { actions.callNumber(num) })
                    Rule()
                }
            }
            items(ui.people, key = { "person:${it.entry.id}" }) { hit ->
                ListRow("${ui.personVerb?.label.orEmpty()} ${hit.entry.title}".trim(), detail = hit.entry.detail.ifEmpty { null }, onClick = { actions.person(hit) })
            }
            if (ui.query.isBlank() && pinnedApps.isNotEmpty()) {
                item(key = "pinned-icons") {
                    PinnedAppsRow(
                        apps = pinnedApps,
                        archived = archivedNow,
                        restoring = ui.restoring,
                        onOpen = actions::open,
                        onLongClick = { app ->
                            expandedPinned = if (expandedPinned == app.packageName) null else app.packageName
                        },
                    )
                    val selected = pinnedApps.firstOrNull { it.packageName == expandedPinned }
                    if (selected != null) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = Space.Side),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            Action("Unpin ${selected.label}", {
                                actions.toggleHome(selected)
                                expandedPinned = null
                            })
                        }
                    }
                }
            }
            if (ui.query.isBlank()) {
                item(key = "shelf") {
                    PullShelfView(shelf, hiddenApps, ui.archived, ui.restoring, actions)
                    Rule()
                }
            }
            if (ui.query.isNotBlank() && shown.isNotEmpty()) {
                item(key = "hdr-apps") { SectionLabel("Apps") }
            }
            items(shown, key = { it.packageName }) { app ->
                val calm = app.packageName in ui.calm
                val pinned = app.packageName in ui.favorites
                val hidden = app.packageName in ui.hidden
                val archived = app.packageName in archivedNow
                val tags = listOfNotNull(
                    if (app.packageName in ui.restoring) "downloading" else if (archived) "archived" else null,
                    if (hidden) "hidden" else null,
                    if (pinned && !hidden && !archived) "pinned" else null,
                    if (calm) "calm" else null,
                ).joinToString(" \u00B7 ").ifEmpty { null }
                ListRow(
                    app.label,
                    trailing = tags,
                    color = if (archived) Calm.Quiet else Calm.Text,
                    onClick = { actions.open(app) },
                    onLongClick = { expandedApp = if (expandedApp == app.packageName) null else app.packageName },
                )
                if (expandedApp == app.packageName && archived) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Action("Download", { actions.open(app); expandedApp = null })
                        Action("Remove", { actions.forgetApp(app); expandedApp = null }, color = Calm.Quiet)
                    }
                    Rule()
                } else if (expandedApp == app.packageName) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        val full = !pinned && ui.favorites.size >= Favorites.MAX
                        if (!hidden) {
                            Action(
                                if (pinned) "Unpin" else if (full) "Pinned is full" else "Pin to top",
                                { actions.toggleHome(app) }, enabled = !full,
                            )
                        }
                        Action(
                            if (hidden) "Unhide" else "Hide",
                            {
                                actions.toggleHidden(app)
                                expandedApp = null
                            },
                            color = Calm.Quiet,
                        )
                        RemoveAction(app, actions) { expandedApp = null }
                    }
                    Rule()
                }
            }
            ui.offer?.let { o ->
                item(key = "offer") {
                    ListRow(o, titleLines = 3, onClick = actions::takeOffer)
                    Rule()
                }
            }
            if (ui.query.isNotBlank() && ui.suggestions.isNotEmpty()) {
                item(key = "hdr-suggestions") { SectionLabel("Suggestions") }
                items(ui.suggestions, key = { "suggest:${it.text}" }) { s ->
                    SuggestionRow(s, onSearch = { actions.searchFor(s.text) }, onFill = { actions.query(s.text + " ") }, onForget = { actions.forget(s.text) })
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
                            kind == SearchKind.VaultOcr ||
                            (kind == SearchKind.ToRead && !ui.expandedDetails[hit.entry.id].isNullOrBlank())
                        val isOpen = expandedResult == hit.entry.id
                        val fullDetail = if (isOpen) ui.expandedDetails[hit.entry.id] ?: hit.entry.detail else hit.entry.detail
                        ListRow(
                            hit.entry.title,
                            detail = fullDetail.ifEmpty { null },
                            trailing = hit.entry.trailing.ifEmpty { null },
                            titleLines = if (isOpen) Int.MAX_VALUE else 2,
                            links = isOpen,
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
                                        Action("Open Inbox", { actions.openResult(hit) }, color = Calm.Quiet)
                                    }
                                    Rule()
                                }
                                SearchKind.VaultOcr -> {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = Space.Side),
                                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                                    ) {
                                        Action("Open file", { actions.openResult(hit) })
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
                if (ui.indexing && grouped.isEmpty() && shown.isEmpty() && ui.driveResults.isEmpty()) {
                    item(key = "indexing") { Note("Searching calendar, notes, and inbox\u2026") }
                } else if (
                    grouped.isEmpty() &&
                    shown.isEmpty() &&
                    ui.driveResults.isEmpty() &&
                    !ui.driveSearching &&
                    ui.calcResult == null &&
                    ui.openUrl == null &&
                    ui.phoneNumber == null &&
                    ui.people.isEmpty() &&
                    ui.offer == null &&
                    ui.suggestions.isEmpty()
                ) {
                    item(key = "empty-local") { Note("No local matches.") }
                }
                if (ui.driveResults.isNotEmpty() || ui.driveSearching || ui.driveNeedsReconnect) {
                    item(key = "hdr-drive") { SectionLabel("Google Drive") }
                }
                items(ui.driveResults, key = { it.entry.id }) { hit ->
                    ListRow(
                        hit.entry.title,
                        detail = hit.entry.detail.ifEmpty { null },
                        trailing = hit.entry.trailing.ifEmpty { null },
                        titleLines = 2,
                        links = false,
                        onClick = { actions.openResult(hit) },
                    )
                }
                if (ui.driveSearching && ui.driveResults.isEmpty()) {
                    item(key = "drive-searching") { Note("Searching Google Drive\u2026") }
                }
                if (ui.driveNeedsReconnect) {
                    item(key = "drive-reconnect") {
                        ListRow("Reconnect Google Drive", detail = "Tap to open Settings", onClick = actions::driveAccounts)
                    }
                }
                item(key = "external-hdr") {
                    Rule()
                    SectionLabel("More")
                }
                item(key = "google-app") {
                    ListRow("Search in Google", detail = ui.query.trim(), links = false, onClick = actions::web)
                }
                item(key = "google-drive") {
                    ListRow("Search Google Drive", detail = ui.query.trim(), links = false, onClick = actions::drive)
                }
            }
            if (ui.query.isBlank()) item(key = "footer-hint") {
                Rule()
                Note("Long-press an app to pin, hide or archive it. Pull the short line under the pinned apps to see those. Swipe down to go Home.")
            }
            // The list runs on under the keyboard; this lets its end be scrolled clear of it.
            item(key = "keyboard") { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime)) }
        }
    }
}

/** One suggested search. Tap to search, Edit to keep typing from it, long-press a past one to forget it. */
@Composable
private fun SuggestionRow(s: Suggestion, onSearch: () -> Unit, onFill: () -> Unit, onForget: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(end = Space.Side), verticalAlignment = Alignment.CenterVertically) {
        ListRow(
            s.text,
            Modifier.weight(1f),
            trailing = if (s.recent) "Recent" else null,
            titleLines = 2,
            onClick = onSearch,
            onLongClick = if (s.recent) ({ asking = !asking }) else null,
        )
        if (asking) Action("Forget", onForget, style = Type.Detail, align = Alignment.CenterEnd)
        else Action("Edit", onFill, color = Calm.Quiet, style = Type.Detail, align = Alignment.CenterEnd)
    }
}

/**
 * The search box. [ghost] is drawn in grey after what is typed; tapping it takes it. When the words are
 * changed from outside (a suggestion, voice, "todo") the cursor goes to their end, ready to carry on.
 */
@Composable
private fun SearchInput(
    value: String,
    ghost: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
) {
    var typed by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val field = if (typed.text == value) typed else TextFieldValue(value, TextRange(value.length))
    SideEffect { if (field !== typed) typed = field }
    var lit by remember { mutableIntStateOf(0) }
    // Only where it would really continue the text.
    val atEnd = field.selection.collapsed && field.selection.end == value.length
    BasicTextField(
        value = field,
        onValueChange = {
            typed = it
            if (it.text != value) onValueChange(it.text)
        },
        singleLine = true,
        textStyle = Type.Row.copy(color = Calm.Text),
        cursorBrush = SolidColor(Calm.Text),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = modifier.fillMaxWidth().heightIn(min = Space.Touch)
            .swipeToFinish(if (atEnd) ghost else "", { lit = it }) { onValueChange(value + it) },
        decorationBox = { inner ->
            Box(Modifier.heightIn(min = Space.Touch), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text("Search", style = Type.Row, color = Calm.Quiet, maxLines = 1)
                inner()
                if (ghost.isNotEmpty() && atEnd) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        // The same words, unseen, so the grey ones start where they end.
                        Text(value, Modifier.clearAndSetSemantics {}, style = Type.Row, color = Color.Transparent, maxLines = 1, softWrap = false)
                        Box(
                            Modifier.weight(1f).heightIn(min = Space.Touch)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClickLabel = "Complete",
                                ) { onValueChange(value + ghost) }
                                .clearAndSetSemantics { contentDescription = "Complete: $value$ghost" },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(ghostText(ghost, lit), style = Type.Row, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun PinnedAppsRow(
    apps: List<PortedApp>,
    archived: Set<String>,
    restoring: Set<String>,
    onOpen: (PortedApp) -> Unit,
    onLongClick: (PortedApp) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val visible = apps.take(Favorites.MAX)
        visible.forEach { app ->
            AppTile(
                app,
                Modifier.weight(1f),
                archived = app.packageName in archived,
                restoring = app.packageName in restoring,
                onOpen = { onOpen(app) },
                onLongClick = { onLongClick(app) },
            )
        }
        repeat(Favorites.MAX - visible.size) {
            Spacer(Modifier.weight(1f))
        }
    }
}
