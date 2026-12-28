package com.rohan.calmports.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.rohan.calmports.vault.Vault
import com.rohan.calmports.vault.VaultCapture
import com.rohan.calmports.vault.VaultStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Read-only view of recent `Inbox/` markdown captures from the connected Kula folder. */
@Composable
fun KulaInboxScreen(vault: Vault, onClose: () -> Unit) {
    var reloadTick by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<VaultStatus?>(null) }
    var captures by remember { mutableStateOf<List<VaultCapture>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    BackHandler(onBack = onClose)

    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { reloadTick++; onPauseOrDispose { } }
    LaunchedEffect(reloadTick) {
        loading = true
        val (nextStatus, nextCaptures) = withContext(Dispatchers.IO) {
            val st = vault.vaultStatus()
            val list = if (st == VaultStatus.Connected) {
                runCatching { vault.recentCaptures(limit = 30) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            st to list
        }
        status = nextStatus
        captures = nextCaptures
        loading = false
    }

    Screen {
        Header("Kula inbox", onBack = onClose) { Action("Refresh", { reloadTick++ }, color = Calm.Quiet) }
        Rule()
        LazyColumn(Modifier.fillMaxSize()) {
            when {
                loading && status == null -> item(key = "loading") { Note("Loading\u2026") }
                status != VaultStatus.Connected -> item(key = "status") {
                    Note(
                        if (status == VaultStatus.PermissionLost) "Kula folder permission was lost. Reconnect it in Setup."
                        else "No Kula folder connected.",
                    )
                }
                captures.isEmpty() -> item(key = "empty") { Note("No captures yet.") }
                else -> items(captures, key = { it.rel }) { capture ->
                    CaptureRow(capture)
                    Rule()
                }
            }
        }
    }
}

@Composable
private fun CaptureRow(capture: VaultCapture) {
    val item = capture.item
    val detail = listOf(
        listOf(item.kind, item.source, com.rohan.calmports.vault.VaultLogic.localStamp(item.created)).filter { it.isNotBlank() }.joinToString("  \u00B7  "),
        if (item.why.isNotBlank()) "Why: ${item.why}" else "",
        item.preview,
        // A saved link often has only its title in the words above.
        item.url.takeUnless { it in item.title || it in item.preview }.orEmpty(),
        item.labels.joinToString(", ") { "#$it" },
    ).filter { it.isNotBlank() }.joinToString("\n")
    ListRow(item.title, detail = detail, titleLines = 2)
}
