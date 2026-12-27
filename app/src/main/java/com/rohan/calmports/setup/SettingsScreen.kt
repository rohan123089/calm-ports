package com.rohan.calmports.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.rohan.calmports.home.DriveAccount
import com.rohan.calmports.home.LocalDriveFolder
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ui.Action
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

/** What the Settings page shows. A null count is not known yet, so nothing is shown for it. */
data class SettingsUi(
    val setup: SetupSummary = SetupSummary("Permissions and home screen"),
    val calmCount: Int? = null,
    val pinnedCount: Int? = null,
    val hiddenCount: Int? = null,
    val inboxCount: Int? = null,
    val mode: String? = null,
    val kulaConnected: Boolean = false,
    val driveCount: Int = 0,
    val daysOn: Boolean = false,
    val templateCount: Int = 0,
)

interface SettingsActions {
    fun back() {}
    fun setup() {}
    fun calmApps() {}
    fun pinnedApps() {}
    fun hiddenApps() {}
    fun inboxApps() {}
    fun modes() {}
    fun calendar() {}
    fun days() {}
    fun templates() {}
    fun disconnectKula() {}
    fun drives() {}
    fun aiApps() {}
    fun gestures() {}
}

data class SetupSummary(val detail: String, val trailing: String? = null)

/** Setup in one line: what is broken first, then what is still off, then nothing to do. */
fun setupSummary(done: Set<Step>, trouble: Set<Step>): SetupSummary {
    val missing = Step.values().filter { it in ESSENTIAL && it !in done }
    return when {
        trouble.isNotEmpty() -> SetupSummary("Not working: " + Step.values().filter { it in trouble }.joinToString { it.short }, "Check")
        missing.isNotEmpty() -> SetupSummary("Still off: " + missing.joinToString { it.short }, "Check")
        else -> SetupSummary("Permissions and home screen", "On")
    }
}

private val Step.short get() = title.removeSuffix(" (optional)")

private fun count(n: Int?) = when (n) {
    null -> null
    0 -> "None"
    else -> "$n"
}

/** Grouped by what you came to change. Each row says how it is set now, on the right. */
@Composable
fun SettingsContent(ui: SettingsUi, actions: SettingsActions) {
    var kulaOpen by remember { mutableStateOf(false) }
    Screen {
        Header("Settings", onBack = actions::back)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            item { ListRow("Setup", detail = ui.setup.detail, trailing = ui.setup.trailing, onClick = actions::setup) }
            item {
                SectionLabel("Apps")
                ListRow("Calm apps", trailing = count(ui.calmCount), onClick = actions::calmApps)
                ListRow("Pinned apps", trailing = count(ui.pinnedCount), onClick = actions::pinnedApps)
                ListRow("Hidden apps", trailing = count(ui.hiddenCount), onClick = actions::hiddenApps)
            }
            item {
                SectionLabel("Every day")
                ListRow("Inbox apps", trailing = count(ui.inboxCount), onClick = actions::inboxApps)
                ListRow("Calendar", onClick = actions::calendar)
                ListRow("Templates", detail = "Lines you fill in from Home", trailing = count(ui.templateCount), onClick = actions::templates)
                ListRow("Your days", detail = "Time in each app, day by day", trailing = if (ui.daysOn) "On" else "Off", onClick = actions::days)
                ListRow("Modes", trailing = ui.mode ?: "No mode now", onClick = actions::modes)
            }
            item {
                SectionLabel("Connected")
                ListRow(
                    "Kula folder",
                    trailing = if (ui.kulaConnected) "On" else "Off",
                    onClick = { if (ui.kulaConnected) kulaOpen = !kulaOpen else actions.setup() },
                )
                // Behind a second tap, so a stray one can't cut Kula off.
                if (kulaOpen && ui.kulaConnected) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        Action("Change in Setup", actions::setup, color = Calm.Quiet)
                        Action("Disconnect", { kulaOpen = false; actions.disconnectKula() }, color = Calm.Quiet)
                    }
                }
                ListRow("Google Drives", trailing = count(ui.driveCount), onClick = actions::drives)
                ListRow("AI apps", trailing = "Test", onClick = actions::aiApps)
            }
            item {
                SectionLabel("Phone")
                ListRow("Swipes and search", detail = "Pixel gestures, swipe up, Google search", onClick = actions::gestures)
            }
        }
    }
}

/** How Calm ports sits over the Pixel home screen and Google search. */
@Composable
fun GesturesContent(
    accessibilityOn: Boolean,
    swipeOn: Boolean,
    pixelHomeOn: Boolean,
    defaultIsCalm: Boolean,
    overlaySearchOn: Boolean,
    widgetBound: Boolean,
    onBack: () -> Unit,
    onSetup: () -> Unit,
    onSwipe: () -> Unit,
    onPixelHome: () -> Unit,
    onOverlaySearch: () -> Unit,
    onBindWidget: () -> Unit,
    googleSuggestOn: Boolean = true,
    onGoogleSuggest: () -> Unit = {},
) {
    Screen {
        Header("Swipes and search", onBack = onBack)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            if (!accessibilityOn) {
                item { ListRow("Turn on Accessibility", detail = "The three switches below need it", trailing = "Setup", onClick = onSetup) }
            }
            item {
                SectionLabel("Home screen")
                CheckRow(
                    "Keep Pixel gestures",
                    pixelHomeOn,
                    onPixelHome,
                    enabled = accessibilityOn,
                    detail = if (defaultIsCalm) "Turn on to switch Home back to Pixel Launcher"
                    else "Pixel handles swipes and picture-in-picture. Calm ports opens on its home screen",
                )
                CheckRow(
                    "Swipe up for calm search",
                    swipeOn,
                    onSwipe,
                    enabled = accessibilityOn,
                    detail = "On the Pixel home screen, instead of its app drawer",
                )
            }
            item {
                SectionLabel("Google search")
                CheckRow(
                    "Calm look over Google search",
                    overlaySearchOn,
                    onOverlaySearch,
                    enabled = accessibilityOn,
                    detail = "Covers the Google app's search and the Pixel drawer",
                )
                CheckRow(
                    "Google suggestions while you type",
                    googleSuggestOn,
                    onGoogleSuggest,
                    detail = "Sends what you type in Search to Google, except to-dos, notes and numbers",
                )
                ListRow(
                    "Google Search widget",
                    detail = if (widgetBound) "Tap to connect it again" else "Optional. Opens Google through its widget",
                    trailing = if (widgetBound) "On" else "Off",
                    onClick = onBindWidget,
                )
            }
        }
    }
}

@Composable
fun DriveAccountsContent(
    localFolders: List<LocalDriveFolder>,
    accounts: List<DriveAccount>,
    status: String,
    playServicesOk: Boolean,
    onBack: () -> Unit,
    onAddLocal: () -> Unit,
    onRenameLocal: (LocalDriveFolder, String) -> Unit,
    onRemoveLocal: (LocalDriveFolder) -> Unit,
    onAdd: () -> Unit,
    onReconnect: (DriveAccount) -> Unit,
    onRename: (DriveAccount, String) -> Unit,
    onRemove: (DriveAccount) -> Unit,
) {
    var editing by remember { mutableStateOf<String?>(null) }
    var draftLabel by remember { mutableStateOf("") }
    Screen {
        Header("Google Drives", onBack = onBack)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            if (status.isNotEmpty()) {
                item { Note(status) }
            }
            item {
                SectionLabel("Local sync folders (default)")
                ListRow(
                    "Add local folder",
                    detail = "Works offline with Autosync, FolderSync, or Syncthing",
                    onClick = onAddLocal,
                )
            }
            if (localFolders.isEmpty()) {
                item { Note("No local folders added yet.") }
            }
            items(localFolders, key = { "local:${it.uri}" }) { folder ->
                val editKey = "local:${folder.uri}"
                val isEditing = editing == editKey
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Space.Side, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0E0E0E))
                        .border(1.dp, Color(0xFF2B2B2B), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ListRow(
                        folder.displayName,
                        detail = "Local synced folder",
                        onClick = {
                            editing = if (isEditing) null else editKey
                            draftLabel = folder.label
                        },
                    )
                    if (isEditing) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .border(1.dp, Color(0xFF2B2B2B), RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                        ) {
                            Input(draftLabel, { draftLabel = it }, "Label (e.g. Personal, Work)")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Action("Save", {
                                onRenameLocal(folder, draftLabel)
                                editing = null
                            })
                            Action("Cancel", { editing = null }, color = Calm.Quiet)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Action("Label", {
                                editing = editKey
                                draftLabel = folder.label
                            }, color = Calm.Quiet)
                            Action("Remove", { onRemoveLocal(folder) }, color = Calm.Quiet)
                        }
                    }
                }
            }
            item {
                Rule()
                SectionLabel("Google Drive OAuth (optional)")
                ListRow(
                    "Add Google Drive account",
                    detail = if (playServicesOk) "Connect personal, work, or school account" else "Google Play Services unavailable",
                    onClick = onAdd,
                )
            }
            items(accounts, key = { "oauth:${it.email}" }) { acc ->
                val editKey = "oauth:${acc.email}"
                val isEditing = editing == editKey
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Space.Side, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0E0E0E))
                        .border(1.dp, Color(0xFF2B2B2B), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ListRow(
                        acc.displayName,
                        detail = if (acc.label.isNotBlank()) acc.email else null,
                        onClick = {
                            editing = if (isEditing) null else editKey
                            draftLabel = acc.label
                        },
                    )
                    if (isEditing) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .border(1.dp, Color(0xFF2B2B2B), RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                        ) {
                            Input(draftLabel, { draftLabel = it }, "Label (e.g. Personal, Work)")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Action("Save", {
                                onRename(acc, draftLabel)
                                editing = null
                            })
                            Action("Cancel", { editing = null }, color = Calm.Quiet)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Action("Label", {
                                editing = editKey
                                draftLabel = acc.label
                            }, color = Calm.Quiet)
                            Action("Reconnect", { onReconnect(acc) }, color = Calm.Quiet)
                            Action("Remove", { onRemove(acc) }, color = Calm.Quiet)
                        }
                    }
                }
            }
            item {
                Rule()
                Note(
                    "Local sync folders stay completely offline and need no Google Cloud setup. " +
                        "Optional OAuth uses read-only file names and links (drive.metadata.readonly) across My Drive and Shared Drives, " +
                        "and requires an Android OAuth client ID in Google Cloud Console for package com.rohan.calmports with your APK signing SHA-1.",
                )
            }
        }
    }
}

@Composable
fun HomeAppsContent(apps: List<PortedApp>, onBack: () -> Unit, onMove: (PortedApp, Int) -> Unit, onRemove: (PortedApp) -> Unit) {
    Screen {
        Header("Pinned apps", onBack = onBack)
        Rule()
        apps.forEachIndexed { i, app ->
            ListRow(app.label)
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Action("Up", { onMove(app, -1) }, enabled = i > 0)
                Action("Down", { onMove(app, 1) }, enabled = i < apps.lastIndex)
                Action("Remove", { onRemove(app) })
            }
        }
        Note("Up to six. Long-press an app in Search to pin it to the top.")
    }
}

@Composable
fun CalmAppsContent(apps: List<PortedApp>, calm: Set<String>, onBack: () -> Unit, onToggle: (PortedApp) -> Unit) {
    Screen {
        Header("Calm apps", onBack = onBack)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            item { Note("Apps open normally. Tick one to open it as plain text from Calm ports. Money, password and system apps are not listed.") }
            items(apps, key = { it.packageName }) { app ->
                CheckRow(app.label, app.packageName in calm, { onToggle(app) })
            }
        }
    }
}

@Composable
fun InboxAppsContent(apps: List<PortedApp>, chosen: Set<String>, onBack: () -> Unit, onToggle: (PortedApp) -> Unit) {
    Screen {
        Header("Inbox apps", onBack = onBack)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            item { Note("Ticked apps are listed exactly when your phone shows their notification. Missed calls come from the call log.") }
            items(apps, key = { it.packageName }) { app ->
                CheckRow(app.label, app.packageName in chosen, { onToggle(app) })
            }
        }
    }
}

@Composable
fun HiddenAppsContent(apps: List<PortedApp>, hidden: Set<String>, onBack: () -> Unit, onToggle: (PortedApp) -> Unit) {
    Screen {
        Header("Hidden apps", onBack = onBack)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            item { Note("Ticked apps are hidden from the app drawer and pinned row. You can still find them by typing their name in Search.") }
            items(apps, key = { it.packageName }) { app ->
                CheckRow(app.label, app.packageName in hidden, { onToggle(app) })
            }
        }
    }
}
