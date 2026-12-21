package com.rohan.calmports.read

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.rohan.calmports.ui.Calm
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
    LaunchedEffect(tick) { entries = withContext(Dispatchers.IO) { runCatching { vault.readList() }.getOrDefault(emptyList()) } }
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

    Column(Modifier.fillMaxSize().background(Calm.Black).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text("Back", color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onClose))
            Text("To read", color = Calm.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (connected) Text("Add file", color = Calm.Text, fontSize = 16.sp, modifier = Modifier.clickable { picker.launch(arrayOf("*/*")) })
        }
        if (!connected) {
            Text(
                "Choose your Kula folder to keep a reading list",
                color = Calm.Text, fontSize = 17.sp,
                modifier = Modifier.fillMaxWidth().clickable { folder.launch(null) }.padding(20.dp),
            )
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = TextStyle(color = Calm.Text, fontSize = 18.sp),
                cursorBrush = SolidColor(Calm.Text),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (text.isEmpty()) Text("Paste a link or type a title", color = Calm.Quiet, fontSize = 18.sp)
                    inner()
                },
            )
            Text("Add", color = if (text.isBlank()) Calm.Quiet else Calm.Text, fontSize = 16.sp, modifier = Modifier.clickable { add() })
        }
        HorizontalDivider(color = Calm.Line)
        if (notice.isNotEmpty()) Text(notice, color = Calm.Quiet, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        LazyColumn(Modifier.fillMaxSize()) {
            if (entries != null && unread.isEmpty()) item {
                Text(
                    "Nothing to read. Share a link, a PDF or a picture from any app and pick \u201CTo read\u201D.",
                    color = Calm.Quiet, fontSize = 15.sp, modifier = Modifier.padding(20.dp),
                )
            }
            fun rows(list: List<ReadEntry>) = items(list) { e ->
                Column(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable { expanded = if (expanded == e.raw) null else e.raw }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        Text(e.title, color = if (e.done) Calm.Quiet else Calm.Text, fontSize = 18.sp)
                        val kind = when {
                            e.file.isNotEmpty() -> "File"
                            e.url.isNotEmpty() -> android.net.Uri.parse(e.url).host?.removePrefix("www.") ?: "Link"
                            else -> "Note"
                        }
                        Text(listOf(kind, e.added).filter { it.isNotEmpty() }.joinToString(" \u00B7 "), color = Calm.Quiet, fontSize = 13.sp)
                    }
                    if (expanded == e.raw) Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        if (e.url.isNotEmpty() || e.file.isNotEmpty()) Choice("Open") {
                            scope.launch { notice = open(context, vault, e) }
                        }
                        Choice(if (e.done) "Unread" else "Done") { change("Could not save.") { vault.setRead(e, !e.done) } }
                        Choice("Remove") { change("Could not save.") { vault.removeFromRead(e) } }
                    }
                    HorizontalDivider(color = Calm.Line)
                }
            }
            rows(unread)
            if (done.isNotEmpty()) item {
                Text(
                    "DONE  ${done.size}" + if (showDone) "" else "  \u00B7  show",
                    color = Calm.Quiet, fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().clickable { showDone = !showDone }.padding(start = 20.dp, top = 18.dp, bottom = 8.dp),
                )
            }
            if (showDone) rows(done)
        }
    }
}

@Composable
private fun Choice(label: String, onClick: () -> Unit) {
    Text(label, color = Calm.Text, fontSize = 15.sp, modifier = Modifier.clickable(onClick = onClick).padding(vertical = 8.dp))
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
