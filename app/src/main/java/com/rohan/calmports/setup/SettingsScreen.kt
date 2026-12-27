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

@Composable
fun SettingsContent(
    swipeOn: Boolean,
    accessibilityOn: Boolean,
    onBack: () -> Unit,
    onSetup: () -> Unit,
    onHomeApps: () -> Unit,
    onInboxApps: () -> Unit,
    onModes: () -> Unit,
    onCalmApps: () -> Unit,
    onSwipe: () -> Unit,
    pixelHomeOn: Boolean = false,
    defaultIsCalm: Boolean = false,
    onPixelHome: () -> Unit = {},
    overlaySearchOn: Boolean = false,
    widgetBound: Boolean = false,
    onOverlaySearch: () -> Unit = {},
    onBindWidget: () -> Unit = {},
    kulaConnected: Boolean = false,
    onDisconnectKula: () -> Unit = {},
    driveCount: Int = 0,
    onDriveAccounts: () -> Unit = {},
    hiddenCount: Int = 0,
    onHiddenApps: () -> Unit = {},
    onAgentTest: () -> Unit = {},
    onCalendar: () -> Unit = {},
    googleSuggestOn: Boolean = true,
    onGoogleSuggest: () -> Unit = {},
    daysOn: Boolean = false,
    onDays: () -> Unit = {},
    templateCount: Int = 0,
    onTemplates: () -> Unit = {},
) {
    Screen {
        Header("Settings", onBack = onBack)
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                ListRow("Setup", detail = "Permissions and home screen", onClick = onSetup)
                ListRow("Calm apps", detail = "Which apps open as plain text", onClick = onCalmApps)
                ListRow("Pinned apps", detail = "Top of app drawer", onClick = onHomeApps)
                ListRow(
                    "Hidden apps",
                    detail = if (hiddenCount == 0) "None hidden" else "$hiddenCount hidden from drawer",
                    onClick = onHiddenApps,
                )
                ListRow(
                    "Templates",
                    detail = when (templateCount) {
                        0 -> "Lines you fill in from Home, such as a plan for tomorrow"
                        1 -> "1 template"
                        else -> "$templateCount templates"
                    },
                    onClick = onTemplates,
                )
                ListRow("Calendar", detail = "Google, Outlook and Kula, and what shows", onClick = onCalendar)
                ListRow("Inbox apps", detail = "Whose notifications are listed", onClick = onInboxApps)
                ListRow(
                    "Google Drives",
                    detail = when (driveCount) {
                        0 -> "Local sync or optional OAuth"
                        1 -> "1 drive added"
                        else -> "$driveCount drives added"
                    },
                    onClick = onDriveAccounts,
                )
                ListRow("Agent test", detail = "What works with your AI apps", onClick = onAgentTest)
                ListRow("Modes", detail = "Pauses, limits, grayscale", onClick = onModes)
                ListRow("Your days", detail = if (daysOn) "Time in each app, day by day" else "Off. Time in each app, day by day", onClick = onDays)
                if (kulaConnected) {
                    ListRow("Disconnect Kula folder", detail = "Choose another in Setup", onClick = onDisconnectKula)
                }
                CheckRow(
                    "Keep Pixel gestures (window-in-window)",
                    pixelHomeOn,
                    onPixelHome,
                    enabled = accessibilityOn,
                    detail = when {
                        !accessibilityOn -> "Needs Accessibility switched on"
                        defaultIsCalm -> "Turn on to switch Home back to Pixel Launcher"
                        else -> "Pixel handles swipes & PiP; Calm ports opens on its home screen"
                    },
                )
                CheckRow(
                    "Swipe up on the Pixel home screen opens search",
                    swipeOn,
                    onSwipe,
                    enabled = accessibilityOn,
                    detail = if (accessibilityOn) "Opens calm search instead of the Pixel drawer" else "Needs Accessibility switched on",
                )
                CheckRow(
                    "Overlay Google / Pixel search",
                    overlaySearchOn,
                    onOverlaySearch,
                    enabled = accessibilityOn,
                    detail = when {
                        !accessibilityOn -> "Needs Accessibility switched on"
                        widgetBound -> "Calm look when handing off to Google app & Pixel drawer"
                        else -> "Calm look over Google app search & Pixel drawer"
                    },
                )
                CheckRow(
                    "Google suggestions while you type",
                    googleSuggestOn,
                    onGoogleSuggest,
                    detail = "Sends what you type in Search to Google, except to-dos, notes and numbers",
                )
                ListRow(
                    "Google Search widget",
                    detail = if (widgetBound) "Bound \u00B7 tap to re-bind" else "Not bound \u00B7 optional, for Google widget entry",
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
