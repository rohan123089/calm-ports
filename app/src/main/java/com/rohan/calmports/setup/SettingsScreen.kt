package com.rohan.calmports.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.CheckRow
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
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
) {
    Screen {
        Header("Settings", onBack = onBack)
        Rule()
        ListRow("Setup", detail = "Permissions and home screen", onClick = onSetup)
        ListRow("Calm apps", detail = "Which apps open as plain text", onClick = onCalmApps)
        ListRow("Apps on Home", detail = "Order and remove", onClick = onHomeApps)
        ListRow("Inbox apps", detail = "Whose notifications are listed", onClick = onInboxApps)
        ListRow("Modes and Seal", detail = "Pauses, limits, grayscale", onClick = onModes)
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
            detail = if (accessibilityOn) "Pixel launcher only" else "Needs Accessibility switched on",
        )
        CheckRow(
            "Overlay Google / Pixel search",
            overlaySearchOn,
            onOverlaySearch,
            enabled = accessibilityOn,
            detail = when {
                !accessibilityOn -> "Needs Accessibility switched on"
                widgetBound -> "Calm look over bound Google Search widget & Pixel drawer"
                else -> "Calm look over Global Search fallback & Pixel drawer"
            },
        )
        ListRow(
            "Google Search widget",
            detail = if (widgetBound) "Bound \u00B7 tap to re-bind or clear" else "Not bound \u00B7 tap to bind for exact widget engine",
            onClick = onBindWidget,
        )
    }
}

@Composable
fun HomeAppsContent(apps: List<PortedApp>, onBack: () -> Unit, onMove: (PortedApp, Int) -> Unit, onRemove: (PortedApp) -> Unit) {
    Screen {
        Header("Apps on Home", onBack = onBack)
        Rule()
        apps.forEachIndexed { i, app ->
            ListRow(app.label)
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Action("Up", { onMove(app, -1) }, enabled = i > 0)
                Action("Down", { onMove(app, 1) }, enabled = i < apps.lastIndex)
                Action("Remove", { onRemove(app) })
            }
        }
        Note("Up to six. Long-press an app under Apps to add it.")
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
