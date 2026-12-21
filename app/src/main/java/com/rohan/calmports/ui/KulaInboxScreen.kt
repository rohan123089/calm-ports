package com.rohan.calmports.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    Column(
        Modifier
            .fillMaxSize()
            .background(Calm.Black)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                "Back",
                color = Calm.Quiet,
                fontSize = 16.sp,
                modifier = Modifier.clickable(onClick = onClose),
            )
            Text(
                "Kula inbox",
                color = Calm.Text,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Refresh",
                color = Calm.Quiet,
                fontSize = 16.sp,
                modifier = Modifier.clickable { reloadTick++ },
            )
        }
        HorizontalDivider(color = Calm.Line)
        LazyColumn(Modifier.fillMaxSize()) {
            when {
                loading && status == null -> item(key = "loading") {
                    Text(
                        "Loading…",
                        color = Calm.Quiet,
                        fontSize = 16.sp,
                        modifier = Modifier.padding(20.dp),
                    )
                }
                status != VaultStatus.Connected -> item(key = "status") {
                    val message = if (status == VaultStatus.PermissionLost) {
                        "Kula folder permission was lost. Reconnect it from Home."
                    } else {
                        "No Kula folder connected."
                    }
                    Text(
                        message,
                        color = Calm.Quiet,
                        fontSize = 16.sp,
                        modifier = Modifier.padding(20.dp),
                    )
                }
                captures.isEmpty() -> item(key = "empty") {
                    Text(
                        "No captures yet.",
                        color = Calm.Quiet,
                        fontSize = 16.sp,
                        modifier = Modifier.padding(20.dp),
                    )
                }
                else -> items(captures, key = { it.rel }) { capture ->
                    CaptureRow(capture)
                    HorizontalDivider(color = Calm.Line)
                }
            }
        }
    }
}

@Composable
private fun CaptureRow(capture: VaultCapture) {
    val item = capture.item
    val meta = listOf(item.kind, item.source, item.created.take(16).replace('T', ' '))
        .filter { it.isNotBlank() }
        .joinToString("  \u00B7  ")
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            item.title,
            color = Calm.Text,
            fontSize = 18.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (meta.isNotBlank()) {
            Text(meta, color = Calm.Quiet, fontSize = 13.sp)
        }
        if (item.why.isNotBlank()) {
            Text("Why: ${item.why}", color = Calm.Quiet, fontSize = 14.sp)
        }
        if (item.preview.isNotBlank()) {
            Text(
                item.preview,
                color = Calm.Quiet,
                fontSize = 14.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (item.labels.isNotEmpty()) {
            Text(
                item.labels.joinToString(", ") { "#$it" },
                color = Calm.Quiet,
                fontSize = 13.sp,
            )
        }
    }
}
