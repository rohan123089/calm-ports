package com.rohan.calmports.modes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import kotlinx.coroutines.delay

/**
 * The pause screen. Plain text, no animation: a number, "Cancel", and "Open" once it reaches zero.
 * Back should be wired by the caller to [onCancel].
 */
@Composable
fun FrictionGate(appLabel: String, seconds: Int, onOpen: () -> Unit, onCancel: () -> Unit, note: String = "", canOpen: Boolean = true) {
    val startedMs = remember { System.currentTimeMillis() }
    var nowMs by remember { mutableLongStateOf(startedMs) }
    LaunchedEffect(Unit) {
        while (Friction.secondsRemaining(seconds, startedMs, nowMs) > 0) {
            delay(250)
            nowMs = System.currentTimeMillis()
        }
    }
    val left = Friction.secondsRemaining(seconds, startedMs, nowMs)
    Screen {
        Header("Open $appLabel?")
        Rule()
        if (note.isNotEmpty()) Note(note)
        if (!canOpen) {
            // Sealed and over the limit: only Cancel.
        } else if (left > 0) {
            ListRow("Wait $left seconds.", color = Calm.Quiet)
        } else {
            ListRow("Open $appLabel", onClick = onOpen)
        }
        ListRow("Cancel", onClick = onCancel)
    }
}
