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
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.rohan.calmports.ui.CardActions
import com.rohan.calmports.ui.RaisedCard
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
    var links by remember { mutableStateOf<List<SavedLink>>(emptyList()) }
    var openGroup by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf<String?>(null) }
    var reader by remember { mutableStateOf<SavedLink?>(null) }
    var sorting by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf<(() -> com.rohan.calmports.vault.SaveResult)?>(null) }
    val titles = remember { LinkTitles(context.applicationContext, vault) }

    if (sorting) {
        SortLinksScreen(vault, links.filter { it.group == null }) { sorting = false; tick++ }
        return
    }

    reader?.let { l ->
        ReaderScreen(
            vault, titles, l, onClose = { reader = null; tick++ },
            onDone = {
                scope.launch {
                    withContext(Dispatchers.IO) { runCatching { if (l.entry != null) vault.setRead(l.entry, true) else vault.markLink(l, Links.LET_GO) } }
                    reader = null; tick++
                }
            },
        )
        return
    }

    BackHandler(onBack = onClose)
    LaunchedEffect(tick) {
        // Checked every time: losing the folder must not look like an empty list.
        val (there, list) = withContext(Dispatchers.IO) { vault.hasVault() to runCatching { vault.readList() }.getOrNull() }
        connected = there
        entries = list
        if (there && list == null) notice = "Couldn't read your list just now."
        if (!there) return@LaunchedEffect
        // The list shows at once; Kula Inbox cards are many small files and follow.
        links = Links.merge(list.orEmpty(), links.filter { it.entry == null })
        withContext(Dispatchers.IO) { runCatching { vault.savedLinks() }.getOrNull() }?.let { links = it }
        val today = java.time.LocalDate.now().toString()
        val found = withContext(Dispatchers.IO) { runCatching { titles.fill(links, today) }.getOrDefault(false) }
        if (found) withContext(Dispatchers.IO) { runCatching { vault.readList() to vault.savedLinks() }.getOrNull() }?.let { (l, k) -> entries = l; links = k }
    }
    // Something may have been shared in, or ticked on the desktop, while away.
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }

    fun change(failure: String, onDone: () -> Unit = {}, work: () -> Boolean) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching(work).getOrDefault(false) }
            notice = if (ok) "" else failure
            undo = null
            if (ok) onDone()
            tick++
        }
    }

    fun delete(l: SavedLink) {
        links = links.filter { it.url != l.url }
        expanded = null
        scope.launch {
            val d = withContext(Dispatchers.IO) { runCatching { vault.deleteLink(l) }.getOrNull() }
            val ok = d?.result == com.rohan.calmports.vault.SaveResult.Saved
            notice = if (ok) "Deleted ${l.name}" else "Couldn't delete that."
            undo = if (ok) d?.back else null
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

    val unread = entries.orEmpty().filter { !it.done && it.url.isEmpty() }.asReversed()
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
        if (notice.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(end = Space.Side), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Note(notice, Modifier.weight(1f))
            undo?.let { back -> Action("Undo", { change("Could not undo.") { back() == com.rohan.calmports.vault.SaveResult.Saved } }) }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (entries != null && unread.isEmpty() && links.isEmpty()) item {
                Note("Nothing to read. Share a link, a PDF or a picture from any app and pick \u201CTo read\u201D.")
            }
            fun rows(list: List<ReadEntry>) = itemsIndexed(list, key = { i, e -> "row:${e.done}:$i:${e.raw}" }) { _, e ->
                OpenCard(expanded == e.raw) {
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
                    if (expanded == e.raw) CardActions(listOfNotNull(
                        ("Open" to { scope.launch { notice = open(context, vault, e) }; Unit }).takeIf { e.url.isNotEmpty() || e.file.isNotEmpty() },
                        (if (e.done) "Unread" else "Done") to { change("Could not save.", { expanded = null }) { vault.setRead(e, !e.done) } },
                        "Delete" to { change("Could not save.", { expanded = null }) { vault.removeFromRead(e) } },
                    ))
                }
            }
            fun linkRows(list: List<SavedLink>) = items(list, key = { "link:" + Links.key(it.url) }) { l ->
                com.rohan.calmports.ui.SwipeToDelete({ delete(l) }, Modifier.animateItem()) { OpenCard(expanded == Links.key(l.url)) {
                    val id = Links.key(l.url)
                    ListRow(
                        l.name,
                        detail = listOf(
                            if (l.named) Links.plainName(l.url).removePrefix("Page on ") else if (titles.gaveUp(l.url)) "It wouldn't say what this is" else "Not read yet",
                            if (l.entry == null) "From your Inbox" else "",
                            if (l.chosen == null && l.group != null) "Looks like this group" else "",
                            l.added,
                        ).filter { it.isNotEmpty() }.joinToString(" \u00B7 "),
                        onClick = { expanded = if (expanded == id) null else id; moving = null },
                    )
                    if (expanded == id) CardActions(listOfNotNull(
                        ("Read" to { reader = l }).takeIf { Links.page(l.url) || l.notes.isNotEmpty() },
                        "Open" to { notice = if (runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(l.url))) }.isSuccess) "" else "No app can open this." },
                        "Group" to { moving = if (moving == id) null else id },
                        ("Done" to { change("Could not save.", { expanded = null }) { vault.setRead(l.entry!!, true) } }).takeIf { l.entry != null },
                        "Delete" to { delete(l) },
                    ))
                    if (moving == id) LinkGroup.entries.filter { it != l.chosen }.forEach { g ->
                        ListRow(g.label, color = Calm.Quiet, onClick = { change("Could not save.", { moving = null; expanded = null; notice = "Moved to ${g.label}." }) { vault.markLink(l, g.tag) } })
                    }
                } }
            }
            val unsorted = links.filter { it.group == null }
            if (unsorted.isNotEmpty()) item(key = "sort") {
                ListRow("Sort a few links", detail = "${unsorted.size} waiting. Five at a time.", onClick = { sorting = true })
                Rule()
            }
            // Closed until asked for: a count is easier to look at than forty links.
            fun group(key: String, label: String, list: List<SavedLink>) {
                if (list.isEmpty()) return
                item(key = "group:$key") {
                    ListRow(label, trailing = "${list.size}", onClick = { openGroup = if (openGroup == key) null else key })
                    Rule()
                }
                if (openGroup == key) linkRows(list)
            }
            LinkGroup.entries.forEach { g -> group(g.tag, g.label, links.filter { it.group == g }) }
            group("unsorted", "Not sorted yet", unsorted)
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

/** A plain row in the list, until it is opened: then it lifts off the page with what can be done to it inside. */
@Composable
private fun OpenCard(open: Boolean, content: @Composable () -> Unit) =
    if (open) RaisedCard(true, Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) { content() }
    else Column(Modifier.fillMaxWidth()) { content(); Rule() }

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
