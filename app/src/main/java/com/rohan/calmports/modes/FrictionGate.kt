package com.rohan.calmports.modes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rohan.calmports.ui.Calm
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
    Column(
        Modifier.fillMaxSize().background(Calm.Black).statusBarsPadding().padding(24.dp),
    ) {
        Text("Open $appLabel?", color = Calm.Text, fontSize = 22.sp)
        if (note.isNotEmpty()) Text(note, color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp))
        if (!canOpen) {
            // Sealed and over the limit: only Cancel.
        } else if (left > 0) {
            Text("Wait $left seconds.", color = Calm.Quiet, fontSize = 18.sp, modifier = Modifier.padding(top = 16.dp))
        } else {
            Text(
                "Open $appLabel",
                color = Calm.Text,
                fontSize = 20.sp,
                modifier = Modifier.padding(top = 16.dp).clickable(onClick = onOpen),
            )
        }
        Text(
            "Cancel",
            color = Calm.Text,
            fontSize = 20.sp,
            modifier = Modifier.padding(top = 24.dp).clickable(onClick = onCancel),
        )
    }
}
