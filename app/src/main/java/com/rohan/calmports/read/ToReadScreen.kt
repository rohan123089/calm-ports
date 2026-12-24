package com.rohan.calmports.read

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Action
import com.rohan.calmports.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Things kept for later: links, lines of text and files, saved in the Kula vault. */
@Composable
fun ToReadScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val vault = remember { Vault(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<ReadEntry>?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var connected by remember { mutableStateOf(vault.hasVault()) }
    var text by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf<String?>(null) }
    var showDone by remember { mutableStateOf(false) }

    BackHandler(onBack = onClose)
    LaunchedEffect(tick) {
        // Checked every time: losing the folder must not look like an empty list.
        val (there, list) = withContext(Dispatchers.IO) { vault.hasVault() to runCatching { vault.readList() }.getOrNull() }
        connected = there
        entries = list
        if (there && list == null) notice = "Couldn't read your list just now."
    }
    // Something may have been shared in, or ticked on the desktop, while away.
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }

    fun change(failure: String, onDone: () -> Unit = {}, work: () -> Boolean) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching(work).getOrDefault(false) }
            notice = if (ok) "" else failure
            if (ok) onDone()
            tick++
        }
    }

    fun add() {
        val t = text
        if (t.isBlank()) return
        change("Could not save.", { text = "" }) { vault.addToRead(t) }
    }

    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) { vault.remember(uri); connected = true; tick++ }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) change("Could not copy that file.") { vault.addFileToRead(uri) }
    }

    val unread = entries.orEmpty().filter { !it.done }.asReversed()
    val done = entries.orEmpty().filter { it.done }.asReversed()

    Screen {
        Header("To read", onBack = onClose) {
            if (connected) Action("Add file", { picker.launch(arrayOf("*/*")) })
        }
        if (!connected) {
            ListRow("Choose your Kula folder to keep a reading list", onClick = { folder.launch(null) })
            return@Screen
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Input(
                text, { text = it }, "Paste a link or type a title", Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
            )
            Action("Add", { add() }, color = if (text.isBlank()) Calm.Quiet else Calm.Text)
        }
        Rule()
        if (notice.isNotEmpty()) Note(notice)
        LazyColumn(Modifier.fillMaxSize()) {
            if (entries != null && unread.isEmpty()) item {
                Note("Nothing to read. Share a link, a PDF or a picture from any app and pick \u201CTo read\u201D.")
            }
            fun rows(list: List<ReadEntry>) = items(list) { e ->
                Column(Modifier.fillMaxWidth()) {
                    val kind = when {
                        e.file.isNotEmpty() -> "File"
                        e.url.isNotEmpty() -> Uri.parse(e.url).host?.removePrefix("www.") ?: "Link"
                        else -> "Note"
                    }
                    ListRow(
                        e.title,
                        detail = listOf(kind, e.added).filter { it.isNotEmpty() }.joinToString(" \u00B7 "),
                        color = if (e.done) Calm.Quiet else Calm.Text,
                        onClick = { expanded = if (expanded == e.raw) null else e.raw },
                    )
                    if (expanded == e.raw) Row(
                        Modifier.fillMaxWidth().padding(horizontal = Space.Side),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        if (e.url.isNotEmpty() || e.file.isNotEmpty()) Action("Open", { scope.launch { notice = open(context, vault, e) } })
                        Action(if (e.done) "Unread" else "Done", { change("Could not save.") { vault.setRead(e, !e.done) } })
                        Action("Remove", { change("Could not save.") { vault.removeFromRead(e) } })
                    }
                    Rule()
                }
            }
            rows(unread)
            if (done.isNotEmpty()) item {
                ListRow(
                    "Done (${done.size})",
                    color = Calm.Quiet,
                    trailing = if (showDone) "Hide" else "Show",
                    onClick = { showDone = !showDone },
                )
            }
            if (showDone) rows(done)
        }
    }
}

/** Opens a link or dropped file in another app. Returns a message when it can't. */
private suspend fun open(context: Context, vault: Vault, e: ReadEntry): String {
    val intent = if (e.file.isNotEmpty()) {
        val uri = withContext(Dispatchers.IO) { runCatching { vault.fileUri(e.file) }.getOrNull() } ?: return "That file is not in the folder any more."
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, context.contentResolver.getType(uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } else {
        Intent(Intent.ACTION_VIEW, Uri.parse(e.url))
    }
    return if (runCatching { context.startActivity(intent) }.isSuccess) "" else "No app can open this."
}
