package com.rohan.calmports.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Space

/** "just now", "5 min ago": how fresh the phone is. */
fun ago(then: Long, now: Long): String = when (val min = (now - then) / 60_000) {
    in Long.MIN_VALUE..0 -> "just now"
    in 1..59 -> "$min min ago"
    in 60..1439 -> "${min / 60} h ago"
    else -> "${min / 1440} days ago"
}

@Composable
fun SyncContent(status: KulaSync.Status, now: Long, folder: Boolean, busy: Boolean, notice: String, onBack: () -> Unit, onPair: (String) -> Unit, onSync: () -> Unit, onUnpair: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var sure by remember { mutableStateOf(false) }
    Screen {
        Header("Sync with laptop", onBack = onBack)
        Rule()
        if (!folder) { Note("Choose your Kula folder first, in Setup."); return@Screen }
        if (status.paired) {
            ListRow(
                "Inbox, To-do, Keep, To read", trailing = if (busy) "Syncing" else if (status.lastOk > 0) ago(status.lastOk, now) else "Not yet",
                detail = status.error.ifEmpty { "Same on this phone and your laptop" }, onClick = onSync,
            )
            Row(Modifier.padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Action("Sync now", onSync)
                Action(if (sure) "Tap again to disconnect" else "Disconnect", { if (sure) onUnpair() else sure = true }, color = Calm.Quiet)
            }
            if (sure) Note("Your notes stay on both. They just stop updating each other.")
        } else {
            Note("On your laptop, open Kula > Settings > Pair a device and show the code. Copy its text here, or scan it with your camera and copy what it says.")
            Input(
                text, { text = it }, "Paste the code", Modifier.padding(horizontal = Space.Side), enabled = !busy, singleLine = false, underline = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            Note("The code opens your notes, so treat it like a password. It is locked away on this phone.")
            Row(Modifier.padding(horizontal = Space.Side)) { Action(if (busy) "Connecting…" else "Connect", { onPair(text) }, enabled = !busy && text.isNotBlank()) }
        }
        if (notice.isNotEmpty()) Note(notice)
    }
}
