package com.rohan.calmports.vault

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.rohan.calmports.keep.KeepNote
import com.rohan.calmports.kula.CaptureFormat
import com.rohan.calmports.kula.Frontmatter
import com.rohan.calmports.kula.Journal
import com.rohan.calmports.kula.KeepFormat
import com.rohan.calmports.kula.RankFormat
import com.rohan.calmports.kula.SafeEdit
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.read.Article
import com.rohan.calmports.read.LinkJob
import com.rohan.calmports.read.Links
import com.rohan.calmports.plan.Templates
import com.rohan.calmports.read.ReadEntry
import com.rohan.calmports.read.ReadList
import com.rohan.calmports.read.Reading
import com.rohan.calmports.read.SavedLink
import com.rohan.calmports.sync.KulaSync
import com.rohan.calmports.sync.engine.CardSync
import java.time.OffsetDateTime

/**
 * The Kula vault folder, chosen once with Android's folder picker.
 * Trimmed from Satchel's VaultAccess (see PARTS.md): same paths, same journal lines, same file shapes,
 * so Kula on the desktop and Satchel see what Calm ports writes as if Satchel had written it.
 */
class Vault(private val app: Context) {
    private val prefs = app.getSharedPreferences("calm_vault", Context.MODE_PRIVATE)

    var treeUri: Uri?
        get() = prefs.getString(KEY, null)?.let(Uri::parse)
        private set(value) { prefs.edit().putString(KEY, value?.toString()).apply() }

    /** Short name for journal lines and capture file names. */
    private val deviceTag: String get() = "calm-ports"

    fun vaultStatus(): VaultStatus {
        val uri = treeUri ?: return VaultStatus.Missing
        val hasPerm = runCatching {
            app.contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission && it.isWritePermission
            }
        }.getOrDefault(false)
        return if (hasPerm) VaultStatus.Connected else VaultStatus.PermissionLost
    }

    fun hasVault(): Boolean = vaultStatus() == VaultStatus.Connected

    fun remember(uri: Uri) {
        runCatching {
            app.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        treeUri = uri
    }

    fun disconnect() {
        val uri = treeUri
        if (uri != null) {
            runCatching {
                app.contentResolver.releasePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        treeUri = null
    }

    // ---- what the home screen asks for ----

    /** Every to-do note under `Todo/` (not the `_lists.md` bookkeeping), with its SafeEdit snapshot. */
    fun todoFiles(): List<VaultTodoFile> =
        markdownNames("Todo")
            .filter { !it.startsWith("_") }
            .mapNotNull { name ->
                val rel = "Todo/$name"
                readText(rel)?.let { text -> VaultTodoFile(rel, text, SafeEdit.Snapshot(text)) }
            }

    /** Text of every to-do note under `Todo/` (not the `_lists.md` bookkeeping). */
    fun todoNotes(): List<String> = todoFiles().map { it.text }

    /** List definitions from `Todo/_lists.md`, falling back to Kula's starter lists. */
    fun todoLists(): TodoFormat.ListsState =
        TodoFormat.parseListsState(readText(TodoFormat.LISTS_PATH).orEmpty())

    /** Most recent captures under `Inbox/`, newest first by filename stem. */
    fun recentCaptures(limit: Int = 30): List<VaultCapture> =
        inboxNames()
            // Cards already sent somewhere are found there; looking past them is bounded, so a long Inbox stays quick.
            .take(limit * 3)
            .mapNotNull { rel -> readText(rel)?.let { text -> VaultCapture(rel, CaptureFormat.parseCaptureItem(text, rel)) } }
            .filter { it.item.status != "routed" && it.item.status != "archived" }
            .take(limit)
            .toList()

    /** Everything in the Inbox, newest first: what still needs a place, and what was sent on in the last [days] days. */
    fun inboxCards(days: Long = 7, limit: Int = 120): List<InboxCard> {
        val from = java.time.LocalDate.now().minusDays(days).toString()
        return inboxNames().take(limit)
            .mapNotNull { rel -> readText(rel)?.let { InboxCard.parse(rel, it) } }
            .filter { it.to.isEmpty() || it.day >= from }
            .toList()
    }

    private fun inboxNames(): Sequence<String> =
        markdownNames("Inbox").asSequence().filter { !it.startsWith("_") }
            .sortedByDescending { if (it.endsWith(".md", ignoreCase = true)) it.dropLast(3) else it }
            .map { "Inbox/$it" }

    /**
     * Every note in Keep, archived and binned ones too, in Kula's order. A note is only opened again when its file changed,
     * so a large Keep stays quick.
     */
    fun keepNotes(): List<KeepNote> {
        val tree = treeUri ?: return emptyList()
        val dir = findChild(tree, "Keep") ?: return emptyList()
        val out = mutableListOf<KeepNote>()
        app.contentResolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir)),
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE,
            ),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                if (!name.endsWith(".md", ignoreCase = true) || name.startsWith("_") || name.startsWith(".") || name.contains(".sync-conflict-")) continue
                val stamp = "$tree|${c.getLong(2)}|${c.getLong(3)}"
                val rel = "Keep/$name"
                val known = keepRead[rel]?.takeIf { it.first == stamp && c.getLong(2) > 0 }?.second
                val note = known ?: runCatching {
                    app.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)))?.bufferedReader()?.use { it.readText() }
                }.getOrNull()?.let { KeepNote(rel, it) }?.also { keepRead[rel] = stamp to it } ?: continue
                out += note
            }
        }
        return out.sortedWith(KeepNote.ORDER)
    }

    /** Puts [after] in a note's file only if it still says [before]; anything changed elsewhere is never overwritten. */
    fun swapNote(rel: String, before: String, after: String): SaveResult {
        statusErrorOrNull()?.let { return it }
        return synchronized(writeLock) {
            when {
                readText(rel) != before -> SaveResult.Conflict
                before == after || writeExisting(rel, after, "keep", before) -> SaveResult.Saved.also { keepRead.remove(rel) }
                else -> SaveResult.IoError("Write failed")
            }
        }
    }

    /** Saves a day's plan, only while the note still says [before] (null: only while there is none). */
    fun savePlan(rel: String, before: String?, after: String): SaveResult {
        statusErrorOrNull()?.let { return it }
        return synchronized(writeLock) {
            when {
                readText(rel) != before -> SaveResult.Conflict
                if (before == null) createNew(rel, after, "day plan") else writeExisting(rel, after, "day plan", before) -> SaveResult.Saved
                else -> SaveResult.IoError("Write failed")
            }
        }
    }

    fun newKeepNote(body: String, onSaved: (rel: String) -> Unit = {}): SaveResult {
        statusErrorOrNull()?.let { return it }
        return synchronized(writeLock) {
            val now = java.time.OffsetDateTime.now()
            val rank = RankFormat.nextAfter(keepNotes().map { it.card.rank })
            val kind = if (KeepFormat.checklistPreview(body).isNotEmpty()) "list" else "note"
            val text = KeepFormat.newCardText(kind = kind, rank = rank, created = CaptureFormat.localCreatedIso(now), body = body).replaceFirst("source: satchel", "source: calm-ports")
            val rel = VaultLogic.uniqueRelPath("Keep/${CaptureFormat.captureStamp(now)}-${CaptureFormat.captureSlug(body, 24)}.md") { uriFor(it) != null }
            if (createNew(rel, text, "new note")) SaveResult.Saved.also { onSaved(rel) } else SaveResult.IoError("Could not save to Keep")
        }
    }

    /** A photo or file a note points to. Some notes hold only its name, for a file beside the note. */
    fun noteFile(rel: String): Uri? = uriFor(rel) ?: uriFor("Keep/$rel") ?: uriFor("Inbox/$rel")

    /**
     * How a memo gets anywhere: it is written to the Inbox first, then [send] puts it in its place and the card records that.
     * If sending fails the card stays in the Inbox, still needing a place, so nothing said is lost.
     */
    fun throughInbox(text: String, to: String, line: String = "", into: String = "", labels: List<String> = emptyList(), send: (rel: String) -> SaveResult): Filed {
        var rel = ""
        val saved = addCaptureResult(text, source = "calm-ports-memo", labels = labels) { rel = it }
        if (saved != SaveResult.Saved) return Filed(saved, "")
        if (to.isEmpty()) return Filed(SaveResult.Saved, rel)
        val r = runCatching { send(rel) }.getOrElse { SaveResult.IoError(it.message.orEmpty()) }
        if (r == SaveResult.Saved) changeFile(rel, "sent on") { InboxCard.sent(it, to, line, CaptureFormat.localCreatedIso(), into) }
        return Filed(r, rel)
    }

    /** Sends a card that is already in the Inbox to [to], taking it back out of where it went before. */
    fun moveCard(card: InboxCard, to: String, line: String, into: String = "", send: (rel: String) -> SaveResult): SaveResult {
        val back = takeBack(card)
        if (back != SaveResult.Saved) return back
        if (to.isEmpty()) return changeFile(card.rel, "back to inbox") { InboxCard.waiting(it) }
        val r = runCatching { send(card.rel) }.getOrElse { SaveResult.IoError(it.message.orEmpty()) }
        if (r != SaveResult.Saved) { changeFile(card.rel, "back to inbox") { InboxCard.waiting(it) }; return r }
        return changeFile(card.rel, "sent on") { InboxCard.sent(it, to, line, CaptureFormat.localCreatedIso(), into) }
    }

    /** Removes what a card became. Something already changed or finished is left as it is, and the move does not happen. */
    private fun takeBack(card: InboxCard): SaveResult = when {
        card.to == InboxCard.TODO && card.line.isNotEmpty() -> removeTodoLine(card.line)
        card.to == InboxCard.TODO -> SaveResult.Conflict
        card.to == InboxCard.KEEP && card.into.isNotEmpty() -> {
            val now = readText(card.into)
            val next = now?.let { n -> readText(card.rel)?.let { KeepNote.withoutAdded(n, card.added.ifEmpty { InboxCard.contents(it) }) } }
            if (now == null || next == null) SaveResult.Conflict else swapNote(card.into, now, next)
        }
        card.to == InboxCard.KEEP -> {
            val rel = "Keep/" + card.rel.substringAfterLast('/')
            if (uriFor(rel) == null) SaveResult.Conflict else changeFile(rel, "moved out of keep") { KeepFormat.withArchived(it, true) }
        }
        card.to == InboxCard.READ && card.line.isNotEmpty() -> {
            val entry = readList().firstOrNull { it.raw == card.line }
            if (entry != null && removeFromRead(entry)) SaveResult.Saved else SaveResult.Conflict
        }
        else -> SaveResult.Saved
    }

    /** Adds what an Inbox card holds, or only [added], to the end of a note that is already in Keep. */
    fun addToKeepNote(note: String, card: String, added: String = ""): SaveResult {
        val words = added.ifEmpty { readText(card)?.let(InboxCard::contents) ?: return SaveResult.Conflict }
        return changeFile(note, "add to note") { KeepNote.withAdded(it, words) }
    }

    /** Makes the Keep card for an Inbox card, or brings back the one it had. [labels] are the ones chosen for it, if that was asked. */
    fun keepFromInbox(rel: String, labels: List<String>? = null): SaveResult {
        val text = readText(rel) ?: return SaveResult.Conflict
        val to = "Keep/" + rel.substringAfterLast('/')
        if (uriFor(to) != null) return changeFile(to, "back in keep") { t -> Frontmatter.setFields(t, mapOf("archived" to "false")).let { if (labels == null) it else KeepFormat.withLabels(it, labels) } }
        return synchronized(writeLock) {
            if (createNew(to, KeepFormat.withRank(InboxCard.keepText(text, CaptureFormat.localCreatedIso()).let { if (labels == null) it else KeepFormat.withLabels(it, labels) }, RankFormat.nextAfter(keepNotes().map { it.card.rank })), "keep it")) SaveResult.Saved else SaveResult.IoError("Could not save to Keep")
        }
    }

    fun changeFile(rel: String, reason: String, change: (String) -> String): SaveResult {
        statusErrorOrNull()?.let { return it }
        return synchronized(writeLock) {
            val now = readText(rel) ?: return@synchronized SaveResult.Conflict
            val next = change(now)
            if (next == now || writeExisting(rel, next, reason, now)) SaveResult.Saved else SaveResult.IoError("Write failed")
        }
    }

    /**
     * Scans OCR and text files across the Kula vault (skipping `Todo/`, `Inbox/`, hidden folders,
     * and `_` bookkeeping files) for offline universal search.
     */
    fun ocrDocuments(limit: Int = 200, maxDepth: Int = 5): List<VaultOcrDoc> {
        val tree = treeUri ?: return emptyList()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return emptyList()
        val out = ArrayList<VaultOcrDoc>()
        val proj = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )

        fun walk(parentDocId: String, relPrefix: String, depth: Int) {
            if (depth > maxDepth || out.size >= limit) return
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
            val rows = ArrayList<Triple<String, String, String>>()
            runCatching {
                app.contentResolver.query(childrenUri, proj, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2).orEmpty()
                        rows.add(Triple(id, name, mime))
                    }
                }
            }
            val namesInDir = rows.map { it.second }.toSet()
            for ((id, name, mime) in rows) {
                if (out.size >= limit) break
                val rel = if (relPrefix.isEmpty()) name else "$relPrefix/$name"
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (!com.rohan.calmports.home.VaultOcr.shouldSkipDir(name)) {
                        walk(id, rel, depth + 1)
                    }
                } else if (com.rohan.calmports.home.VaultOcr.isCandidateFile(name)) {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    val raw = readTextBounded(docUri, com.rohan.calmports.home.VaultOcr.MAX_FILE_BYTES) ?: continue
                    val body = com.rohan.calmports.home.VaultOcr.extractText(name, raw)
                    if (body.isBlank()) continue
                    val pairedBase = com.rohan.calmports.home.VaultOcr.pairedBaseName(name)
                    val pairedRel = if (pairedBase != null && pairedBase in namesInDir) {
                        if (relPrefix.isEmpty()) pairedBase else "$relPrefix/$pairedBase"
                    } else {
                        ""
                    }
                    out.add(
                        VaultOcrDoc(
                            rel = rel,
                            title = com.rohan.calmports.home.VaultOcr.displayTitle(name),
                            body = body,
                            sourceRel = pairedRel,
                        ),
                    )
                }
            }
        }

        walk(rootDocId, "", 0)
        return out
    }

    private fun readTextBounded(uri: Uri, maxBytes: Int): String? = runCatching {
        app.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(maxBytes)
            var total = 0
            while (total < maxBytes) {
                val n = input.read(buf, total, maxBytes - total)
                if (n <= 0) break
                total += n
            }
            String(buf, 0, total, Charsets.UTF_8)
        }
    }.getOrNull()

    /** Appends a to-do line to `Todo/To-do.md`, creating it the way Satchel does. */
    fun addTodoLineResult(line: String): SaveResult {
        statusErrorOrNull()?.let { return it }
        synchronized(writeLock) {
            val rel = TodoFormat.NEW_TODO_PATH
            val existing = readText(rel)
            return if (existing == null) {
                if (createNew(rel, VaultLogic.appendLineSafely(null, line), "add to-do")) {
                    SaveResult.Saved
                } else {
                    SaveResult.IoError("Could not create to-do note")
                }
            } else {
                writeExistingWithSafeEdit(rel, SafeEdit.Snapshot(existing), "add to-do") { cur ->
                    VaultLogic.appendLineSafely(cur, line)
                }
            }
        }
    }

    fun addTodoLine(line: String): Boolean = addTodoLineResult(line) == SaveResult.Saved

    /** Takes back a to-do that was just added. */
    fun removeTodoLine(line: String): SaveResult = changeTodo(TodoFormat.NEW_TODO_PATH, "undo add to-do") { Templates.without(it, line) }

    /** Opens a to-do again that was just ticked. */
    fun reopenTodo(rel: String, ticked: String, raw: String): SaveResult = changeTodo(rel, "undo tick to-do") { Templates.reopened(it, ticked, raw) }

    /** Ticks a to-do that was just opened again, with the day it had before. */
    fun tickAgain(rel: String, raw: String, ticked: String): SaveResult = changeTodo(rel, "undo reopen to-do") { Templates.tickedAgain(it, raw, ticked) }

    /** Ticks a to-do as it stands now, for when the list was read a while ago. */
    fun tickNow(rel: String, raw: String): SaveResult = changeTodo(rel, "tick to-do") { TodoFormat.tickByText(it, raw) }

    private fun changeTodo(rel: String, reason: String, change: (String) -> String?): SaveResult {
        statusErrorOrNull()?.let { return it }
        return synchronized(writeLock) {
            val now = readText(rel) ?: return@synchronized SaveResult.Conflict
            writeExistingWithSafeEdit(rel, SafeEdit.Snapshot(now), reason, change)
        }
    }

    /** Marks the matching open task in [rel] as done using SafeEdit conflict checks. */
    fun tickTodo(rel: String, expected: SafeEdit.Snapshot, matchText: String): SaveResult {
        statusErrorOrNull()?.let { return it }
        return writeExistingWithSafeEdit(rel, expected, "tick to-do") { cur ->
            TodoFormat.tickByText(cur, matchText)
        }
    }

    /** Sets (or clears) the due date on the matching open task in [rel] using SafeEdit conflict checks. */
    fun rescheduleTodo(rel: String, expected: SafeEdit.Snapshot, matchText: String, newDue: String): SaveResult {
        statusErrorOrNull()?.let { return it }
        return writeExistingWithSafeEdit(rel, expected, "reschedule to-do") { cur ->
            TodoFormat.setDueByText(cur, matchText, newDue)
        }
    }

    private fun writeExistingWithSafeEdit(
        rel: String,
        expected: SafeEdit.Snapshot,
        reason: String,
        transform: (String) -> String?,
    ): SaveResult = synchronized(writeLock) {
        val current = readText(rel) ?: return SaveResult.Conflict
        when (val result = SafeEdit.apply(expected, current, transform)) {
            is SafeEdit.Result.Written ->
                if (writeExisting(rel, result.text, reason, current)) {
                    SaveResult.Saved
                } else {
                    SaveResult.IoError("Write failed")
                }
            SafeEdit.Result.ChangedOnOtherDevice -> SaveResult.Conflict
            SafeEdit.Result.TransformMissed -> SaveResult.Conflict
        }
    }

    /**
     * Kula's capture: one new file in `Inbox/`, never touching an existing one. The kind (note, link, list)
     * is guessed the way Kula guesses it; [why] is the "why I kept it" line.
     */
    fun addCaptureResult(
        text: String,
        why: String = "",
        source: String = "calm-ports",
        labels: List<String> = emptyList(),
        onSaved: (rel: String) -> Unit = {},
    ): SaveResult {
        val body = text.trim()
        if (body.isEmpty()) return SaveResult.IoError("Nothing to save")
        statusErrorOrNull()?.let { return it }
        val now = OffsetDateTime.now()
        val (_, note) = VaultLogic.captureNoteWithBody(body, why, source, labels, now)
        val baseRel = CaptureFormat.captureRelPath(body, deviceTag, now)
        return synchronized(writeLock) {
            val rel = VaultLogic.uniqueRelPath(baseRel) { uriFor(it) != null }
            if (createNew(rel, note, "quick capture")) {
                onSaved(rel)
                if (Links.shared(body).isNotEmpty()) LinkJob.soon(app)
                SaveResult.Saved
            } else {
                SaveResult.IoError("Could not create capture")
            }
        }
    }

    fun addCapture(text: String, why: String = "", source: String = "calm-ports"): Boolean =
        addCaptureResult(text, why, source) == SaveResult.Saved

    fun addNote(text: String): Boolean = addCapture(text)

    /** Copies a local recorded `.m4a` voice memo into `Inbox/Audio/` without overwriting existing files. */
    fun saveAudioToInbox(audioFile: java.io.File, baseStem: String): String? = synchronized(writeLock) {
        if (!audioFile.exists() || audioFile.length() == 0L) return@synchronized null
        val tree = treeUri ?: return@synchronized null
        val cleanStem = baseStem.replace(Regex("[^A-Za-z0-9_-]+"), "-").trim('-').ifEmpty { "memo" }
        val baseRel = "Inbox/Audio/$cleanStem.m4a"
        val rel = VaultLogic.uniqueRelPath(baseRel) { uriFor(it) != null }
        val fileName = rel.substringAfterLast('/')
        val parent = ensureDir(tree, "Inbox/Audio") ?: return@synchronized null
        val created = runCatching {
            DocumentsContract.createDocument(app.contentResolver, parent, "audio/mp4", fileName)
        }.getOrNull() ?: return@synchronized null
        val copied = runCatching {
            audioFile.inputStream().use { input ->
                app.contentResolver.openOutputStream(created, "w")?.use { output -> input.copyTo(output) } != null
            }
        }.getOrDefault(false)
        if (!copied) {
            runCatching { DocumentsContract.deleteDocument(app.contentResolver, created) }
            return@synchronized null
        }
        val savedName = displayName(created) ?: fileName
        "Inbox/Audio/$savedName"
    }

    // ---- To read ----

    fun readList(): List<ReadEntry> = ReadList.parse(readText(ReadList.PATH))

    /** Drops a link or a line of text into To read, returning a structured [SaveResult]. */
    fun addToReadResult(text: String, subject: String = ""): SaveResult {
        statusErrorOrNull()?.let { return it }
        val lines = ReadList.linesFor(text, subject, TodoFormat.today())
        if (lines.isEmpty()) return SaveResult.IoError("Nothing to save")
        return if (changeReadList("add to read") { note -> lines.fold(note) { n, line -> ReadList.add(n, line) } }) {
            if (ReadList.linkIn(text).isNotEmpty()) LinkJob.soon(app)
            SaveResult.Saved
        } else {
            SaveResult.IoError("Could not update To read")
        }
    }

    /** Drops a link or a line of text into To read. */
    fun addToRead(text: String, subject: String = ""): Boolean =
        addToReadResult(text, subject) == SaveResult.Saved

    /** Copies a shared or picked file into the vault and lists it. */
    fun addFileToRead(source: Uri): Boolean = synchronized(writeLock) {
        // Only content handed over by another app: a file:// path could point at this app's own private files.
        if (source.scheme != "content") return false
        val tree = treeUri ?: return false
        val resolver = app.contentResolver
        val name = displayName(source)?.replace(Regex("[\\\\/:*?\"<>|#^\\[\\]]+"), " ")?.trim()?.ifEmpty { null } ?: "file"
        val parent = ensureDir(tree, ReadList.FILES_DIR) ?: return false
        val created = runCatching {
            DocumentsContract.createDocument(
                resolver, parent, resolver.getType(source) ?: "application/octet-stream", name,
            )
        }.getOrNull() ?: return false
        val copied = runCatching {
            val input = resolver.openInputStream(source) ?: return@runCatching false
            val output = resolver.openOutputStream(created, "w") ?: return@runCatching false
            input.use { i -> output.use { o -> i.copyTo(o) } }
            true
        }.getOrDefault(false)
        // The provider may have renamed it to avoid replacing another file.
        val saved = displayName(created) ?: name
        val listed = copied && changeReadList("add file to read") {
            ReadList.add(it, ReadList.fileLine("${ReadList.FILES_DIR}/$saved", saved, TodoFormat.today()))
        }
        if (!listed) runCatching { DocumentsContract.deleteDocument(resolver, created) }
        listed
    }

    fun setRead(entry: ReadEntry, done: Boolean): Boolean =
        changeReadList(if (done) "mark read" else "mark unread") { it?.let { note -> ReadList.setDone(note, entry, done) } }

    /**
     * Every link still waiting: unread ones on To read, plus any card among the newest [cards] in Kula's Inbox with a link in it,
     * whether it was saved as a link or as words around one. Cards already sent somewhere are left out.
     */
    fun savedLinks(cards: Int = 120): List<SavedLink> = Links.merge(
        readList(),
        recentCaptures(cards).mapNotNull { (rel, item) ->
            val shared = item.url.ifEmpty { Links.shared(item.body) }
            val url = shared.ifEmpty { ReadList.linkIn(item.body) }
            if (url.isEmpty() || item.status != "new") return@mapNotNull null
            val text = item.body.replace(item.url, " ").replace(url, " ").replace(Regex("\\s+"), " ").trim()
            val bare = item.title.replace(Regex("https?://\\S+"), " ").trim().trimEnd(':', '-').trim()
            val title = if (bare.isEmpty() || Links.isBare(item.title, url)) "" else if (shared.isEmpty()) bare else Links.face(bare).title
            SavedLink(
                url, title,
                words = listOf(title, text.take(600), item.why, item.description).filter { it.isNotBlank() }.joinToString(" "),
                mark = item.labels.firstOrNull { it in Links.marks }.orEmpty(),
                added = item.created.take(10), cards = listOf(rel),
                about = item.description, shared = shared.isNotEmpty(),
                notes = if (Regex("(?m)^## ").containsMatchIn(item.body)) item.body.replace(url, "").trim() else "",
            )
        },
    )

    /**
     * Pages kept in `Saved/`, by link. Each note is opened once; its address never changes, so it is remembered after that.
     */
    fun savedPages(): Map<String, String> {
        val seen = app.getSharedPreferences("calm_saved", Context.MODE_PRIVATE)
        val names = markdownNames("Saved")
        val known = seen.all
        val edit = seen.edit()
        (known.keys - names.toSet()).forEach { edit.remove(it) }
        val out = HashMap<String, String>()
        for (name in names.sorted()) {
            val key = known[name] as? String ?: run {
                val text = readText("Saved/$name") ?: return@run null
                Frontmatter.split(text).first["url"].orEmpty().let { if (it.isEmpty()) "" else Links.key(it) }.also { edit.putString(name, it) }
            }
            if (!key.isNullOrEmpty()) out[key] = "Saved/$name"
        }
        edit.apply()
        return out
    }

    fun savedPage(url: String): Reading? = savedPages()[Links.key(url)]?.let(::readText)?.let(VaultLogic::reading)

    fun savePage(url: String, page: Article): Boolean = synchronized(writeLock) {
        if (vaultStatus() != VaultStatus.Connected || Links.key(url) in savedPages()) return false
        val (rel, note) = VaultLogic.savedPageNote(url, page)
        createNew(VaultLogic.uniqueRelPath(rel) { uriFor(it) != null }, note, "save page")
    }

    /**
     * Puts a link in a group (or none), and names it when [title] is given, everywhere it is saved.
     * An Inbox card stays where it is and gets a label, which Kula uses to suggest where it goes.
     */
    fun markLink(link: SavedLink, mark: String?, title: String? = null): Boolean = synchronized(writeLock) {
        val list = link.entry == null || changeReadList("sort link") { it?.let { note -> ReadList.mark(note, link.url, mark, title) } }
        // Not short-circuited: one card that can't be written must not stop the others.
        val cards = link.cards.map { rel ->
            runCatching {
                val before = readText(rel) ?: return@runCatching false
                val after = VaultLogic.sortCard(before, Links.marks, mark, title)
                after == before || writeExisting(rel, after, "sort link", before)
            }.getOrDefault(false)
        }
        list && cards.all { it }
    }

    /** Writes down what a link turned out to be, everywhere it is saved. */
    fun describeLink(link: SavedLink, url: String, title: String?, who: String, about: String): Boolean = synchronized(writeLock) {
        val list = link.entry == null || title == null ||
            changeReadList("name link") { it?.let { note -> ReadList.mark(note, link.url, link.mark.ifEmpty { null }, title) } }
        val cards = !link.shared || link.cards.map { rel ->
            changeFile(rel, "name link") { VaultLogic.describeCard(it, url, title, who, about) } == SaveResult.Saved
        }.all { it }
        list && cards
    }

    /**
     * Deletes a card and what it became, as long as that is still as it was sent: something finished or edited since is left.
     * The card's note is only put away in the vault, so it can be brought back with [Deleted.back].
     */
    fun deleteCard(card: InboxCard): Deleted = synchronized(writeLock) {
        val before = readText(card.rel) ?: return Deleted(SaveResult.Conflict)
        val listed = if (card.url.isEmpty()) emptyList() else readList().filter { !it.done && it.url.isNotEmpty() && Links.key(it.url) == Links.key(card.url) }
        val mine = card.to == InboxCard.TODO || card.to == InboxCard.KEEP || card.to == InboxCard.READ && card.line.isNotEmpty()
        val out = if (mine) takeBack(card) else SaveResult.Conflict
        if (out != SaveResult.Saved && out != SaveResult.Conflict) return Deleted(out)
        val taken = out == SaveResult.Saved
        val put = changeFile(card.rel, "delete", InboxCard::letGo)
        if (put != SaveResult.Saved) { if (taken) putBack(card); return Deleted(put) }
        val gone = listed.filter { it.raw != card.line && removeFromRead(it) }
        Deleted(SaveResult.Saved, taken) {
            val r = changeFile(card.rel, "undo delete") { before }
            gone.forEach { e -> changeReadList("undo delete") { ReadList.add(it, e.raw) } }
            if (r == SaveResult.Saved && taken) putBack(card) else r
        }
    }

    private fun putBack(card: InboxCard): SaveResult = when (card.to) {
        InboxCard.TODO -> addTodoLineResult(card.line)
        InboxCard.KEEP -> if (card.into.isNotEmpty()) addToKeepNote(card.into, card.rel, card.added) else changeFile("Keep/" + card.rel.substringAfterLast('/'), "undo delete") { KeepFormat.withArchived(it, false) }
        else -> if (changeReadList("undo delete") { ReadList.add(it, card.line) }) SaveResult.Saved else SaveResult.IoError("Could not update To read")
    }

    /** Takes a to-do off its list with the steps under it, and puts away the memo it came from. */
    fun deleteTodo(rel: String, raw: String, card: InboxCard?): Deleted = synchronized(writeLock) {
        val before = readText(rel) ?: return Deleted(SaveResult.Conflict)
        val after = Templates.withoutTask(before, raw) ?: return Deleted(SaveResult.Conflict)
        if (!writeExisting(rel, after, "delete to-do", before)) return Deleted(SaveResult.IoError("Write failed"))
        val memo = card?.let { readText(it.rel) }
        val put = memo != null && changeFile(card.rel, "delete", InboxCard::letGo) == SaveResult.Saved
        Deleted(SaveResult.Saved, true) {
            val r = swapNote(rel, after, before)
            if (r == SaveResult.Saved && put) changeFile(card!!.rel, "undo delete") { memo!! } else r
        }
    }

    /**
     * Puts a card's words right, here and in what it became: the to-do keeps its day unless the new words name another, and the
     * note is changed only where these words are. [task] gives the to-do's new line from its old one, [added] what the note gets.
     */
    fun reword(card: InboxCard, words: String, task: (raw: String, done: Boolean) -> String?, added: String = ""): SaveResult = synchronized(writeLock) {
        val text = readText(card.rel) ?: return SaveResult.Conflict
        var next = InboxCard.withWords(text, words)
        if (card.to == InboxCard.TODO && card.line.isNotEmpty()) {
            val raw = card.line.removePrefix("- [ ] ").trim()
            val title = com.rohan.calmports.home.Agenda.stripMeta(TodoFormat.parseTaskText(raw).title)
            val all = todoFiles().flatMap { f -> TodoFormat.listTasks(f.text).map { f to it } }
            val same = all.filter { (_, t) -> com.rohan.calmports.home.Agenda.stripMeta(TodoFormat.parseTaskText(t.text).title) == title }
            val hits = same.filter { !it.second.done && it.second.text.trim() == raw }.ifEmpty { same.filter { !it.second.done } }.ifEmpty { same }
            if (hits.size > 1) return SaveResult.Conflict
            // Taken off the list since: only the memo is left to put right.
            hits.singleOrNull()?.let { (f, t) ->
                val new = task(t.text, t.done) ?: return SaveResult.Conflict
                val lines = f.text.replace("\r\n", "\n").split('\n').toMutableList()
                lines[t.lineIndex] = "${t.indent}- [${if (t.done) "x" else " "}] $new"
                if (!writeExisting(f.rel, lines.joinToString("\n"), "reword to-do", f.text)) return SaveResult.IoError("Write failed")
                next = InboxCard.withLine(next, "- [ ] " + TodoFormat.untickedText(new))
            }
        } else if (card.to == InboxCard.KEEP) {
            val note = readText(card.keepRel) ?: return SaveResult.Conflict
            val old = card.added.ifEmpty { InboxCard.contents(text) }
            val new = KeepNote.replaced(note, old, added.ifEmpty { InboxCard.contents(next) }) ?: return SaveResult.Conflict
            val r = swapNote(card.keepRel, note, new)
            if (r != SaveResult.Saved) return r
            next = InboxCard.withLine(next, InboxCard.oneLine(added))
        }
        changeFile(card.rel, "reword") { next }
    }

    /** Deletes a link everywhere it is saved: its line on the list, and every Inbox card holding it. */
    fun deleteLink(link: SavedLink): Deleted = synchronized(writeLock) {
        val before = link.cards.associateWith { readText(it) }
        val gone = before.filter { (rel, text) -> text != null && changeFile(rel, "delete", InboxCard::letGo) == SaveResult.Saved }
        val listed = link.entry != null && removeFromRead(link.entry)
        val back = {
            gone.forEach { (rel, text) -> changeFile(rel, "undo delete") { text!! } }
            if (!listed || changeReadList("undo delete") { ReadList.add(it, link.entry!!.raw) }) SaveResult.Saved else SaveResult.IoError("Could not update To read")
        }
        if (gone.size == link.cards.size && (listed || link.entry == null)) return Deleted(SaveResult.Saved, listed, back)
        back()
        Deleted(SaveResult.Conflict)
    }

    /** Takes the line off the list. A dropped file stays in the vault. */
    fun removeFromRead(entry: ReadEntry): Boolean =
        changeReadList("remove from to read") { it?.let { note -> ReadList.remove(note, entry) } }

    /** A dropped file, for opening in another app. */
    fun fileUri(rel: String): Uri? = uriFor(rel)

    private fun changeReadList(reason: String, change: (String?) -> String?): Boolean = synchronized(writeLock) {
        runCatching {
            val existing = readText(ReadList.PATH)
            val next = change(existing) ?: return@runCatching false
            when {
                next == existing -> true
                // createNew refuses if the note exists but could not be read, so nothing is overwritten.
                existing == null -> createNew(ReadList.PATH, next, reason)
                else -> writeExisting(ReadList.PATH, next, reason, existing)
            }
        }.getOrDefault(false)
    }

    private fun displayName(uri: Uri): String? = runCatching {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun statusErrorOrNull(): SaveResult? = when (vaultStatus()) {
        VaultStatus.Connected -> null
        VaultStatus.Missing -> SaveResult.NoVault
        VaultStatus.PermissionLost -> SaveResult.PermissionLost
    }

    // ---- storage access ----

    private fun markdownNames(relDir: String): List<String> {
        val tree = treeUri ?: return emptyList()
        val dir = findChild(tree, relDir) ?: return emptyList()
        val out = mutableListOf<String>()
        runCatching {
            app.contentResolver.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir)),
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    if (name.startsWith(".") || name.contains(".sync-conflict-")) continue
                    if (c.getString(1) == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    if (name.endsWith(".md", ignoreCase = true)) out += name
                }
            }
        }
        return out
    }

    fun readText(rel: String): String? {
        val uri = uriFor(rel) ?: return null
        return runCatching { app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
    }

    /** Create only: refuses if the file already exists. */
    private fun createNew(rel: String, text: String, reason: String): Boolean = runCatching {
        if (uriFor(rel) != null) return@runCatching false
        val tree = treeUri ?: return@runCatching false
        val parts = rel.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return@runCatching false
        val parent = ensureDir(tree, parts.dropLast(1).joinToString("/")) ?: return@runCatching false
        val created = DocumentsContract.createDocument(app.contentResolver, parent, "text/markdown", parts.last()) ?: return@runCatching false
        app.contentResolver.openOutputStream(created, "w")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: return@runCatching false
        recordJournal(Journal.Entry(path = rel, op = "create", reason = reason, before = null, after = text, created = true, tool = TOOL, device = deviceTag))
        tellSync(rel)
        true
    }.getOrDefault(false)

    private fun writeExisting(rel: String, text: String, reason: String, before: String): Boolean = runCatching {
        val uri = uriFor(rel) ?: return@runCatching false
        keepRead.remove(rel)
        app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: return@runCatching false
        recordJournal(Journal.Entry(path = rel, op = "edit", reason = reason, before = before, after = text, tool = TOOL, device = deviceTag))
        tellSync(rel)
        true
    }.getOrDefault(false)

    /** A card changed: send it to the laptop now. Satchel is told too, for its own list; nothing happens if it isn't installed. */
    private fun tellSync(rel: String) {
        if (rel.substringBefore('/') !in SYNCED) return
        KulaSync.soon(app)
        runCatching { app.sendBroadcast(Intent("com.rohanw.kulasatchel.CARDS_CHANGED").setPackage("com.rohanw.kulasatchel")) }
    }

    /** One journal line plus blobs. Never throws: history must not block the save. */
    private fun recordJournal(entry: Journal.Entry): Boolean = synchronized(journalLock) {
        runCatching {
            val prepared = Journal.prepare(entry)
            for ((blobRel, bytes) in prepared.blobRels) {
                if (uriFor(blobRel) != null) continue
                writeBytesCreate(blobRel, bytes) || return@runCatching false
            }
            appendText(prepared.dayRel, prepared.jsonLine + "\n")
        }.getOrDefault(false)
    }

    private fun writeBytesCreate(rel: String, bytes: ByteArray): Boolean {
        if (uriFor(rel) != null) return true
        val tree = treeUri ?: return false
        val parts = rel.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return false
        val parent = ensureDir(tree, parts.dropLast(1).joinToString("/")) ?: return false
        val created = DocumentsContract.createDocument(app.contentResolver, parent, "application/octet-stream", parts.last()) ?: return false
        app.contentResolver.openOutputStream(created, "w")?.use { it.write(bytes) } ?: return false
        return true
    }

    private fun appendText(rel: String, chunk: String): Boolean = synchronized(journalLock) {
        val existing = uriFor(rel)
        if (existing != null) {
            val prev = app.contentResolver.openInputStream(existing)?.bufferedReader()?.use { it.readText() }.orEmpty()
            app.contentResolver.openOutputStream(existing, "wt")?.use { it.write((prev + chunk).toByteArray(Charsets.UTF_8)) } ?: return@synchronized false
            return@synchronized true
        }
        writeBytesCreate(rel, chunk.toByteArray(Charsets.UTF_8))
    }

    // ---- For sync: whole files, no History entry (the other device already wrote one). A folder that can't be listed is an
    // error, never "empty": empty would be read as every note having been deleted.

    fun folderId(): String? = treeUri?.toString()

    fun syncScan(roots: List<String>): List<CardSync.Found> {
        val tree = checkNotNull(treeUri) { "Choose your Kula folder again in Setup." }
        val out = mutableListOf<CardSync.Found>()
        found.clear()
        fun list(dir: Uri): List<Array<String>> {
            val c = checkNotNull(
                app.contentResolver.query(
                    DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir)),
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE,
                    ),
                    null, null, null,
                ),
            ) { "The Kula folder couldn't be read just now." }
            return c.use { buildList { while (it.moveToNext()) add(Array(5) { i -> it.getString(i).orEmpty() }) } }
        }
        fun walk(dir: Uri, rel: String) {
            for ((id, name, mime, modified, size) in list(dir)) {
                if (name.isEmpty() || name.startsWith(".") || name.startsWith("~")) continue
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) walk(DocumentsContract.buildDocumentUriUsingTree(tree, id), "$rel/$name")
                else {
                    found["$rel/$name"] = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    out += CardSync.Found("$rel/$name", modified.toLongOrNull() ?: 0, size.toLongOrNull() ?: 0)
                }
            }
        }
        for ((id, name, mime) in list(root(tree))) {
            if (name in roots && mime == DocumentsContract.Document.MIME_TYPE_DIR) walk(DocumentsContract.buildDocumentUriUsingTree(tree, id), name)
        }
        return out
    }

    /** Where the last scan saw each file, so a first sync of many notes doesn't search the folder again for every one. */
    private val found = HashMap<String, Uri>()

    fun syncRead(rel: String): ByteArray? {
        fun bytes(uri: Uri) = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        found[rel]?.let { at -> runCatching { bytes(at) }.getOrNull()?.let { return it } }
        return uriFor(rel)?.let(::bytes)
    }

    /** Replaces the file only while it still holds [before] (null: only while there is none). */
    fun syncWrite(rel: String, bytes: ByteArray, before: ByteArray?): CardSync.Found? = synchronized(writeLock) {
        val existing = uriFor(rel)
        if (existing == null != (before == null) || before != null && !before.contentEquals(syncRead(rel))) return null
        keepRead.remove(rel)
        val uri = existing ?: run {
            val tree = treeUri ?: return null
            val parent = ensureDir(tree, rel.substringBeforeLast('/')) ?: return null
            val name = rel.substringAfterLast('/')
            val made = DocumentsContract.createDocument(app.contentResolver, parent, "application/octet-stream", name) ?: return null
            // Android adds "(1)" when the name is taken after all. That would be a second copy of the note, so undo it.
            if (childNamed(tree, parent, name) != made) { runCatching { DocumentsContract.deleteDocument(app.contentResolver, made) }; return null }
            made
        }
        app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: return null
        app.contentResolver.query(
            uri, arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE), null, null, null,
        )?.use { c -> if (c.moveToFirst()) CardSync.Found(rel, c.getLong(0), c.getLong(1)) else null }
    }

    fun syncDelete(rel: String, before: ByteArray): Boolean = synchronized(writeLock) {
        if (!before.contentEquals(syncRead(rel))) return false
        uriFor(rel)?.let { DocumentsContract.deleteDocument(app.contentResolver, it) } ?: false
    }

    private fun uriFor(rel: String): Uri? = treeUri?.let { findChild(it, rel) }

    private fun root(tree: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun ensureDir(tree: Uri, rel: String): Uri? {
        var parent = root(tree)
        for (part in rel.split('/').filter { it.isNotEmpty() }) {
            parent = childNamed(tree, parent, part)
                ?: runCatching {
                    DocumentsContract.createDocument(app.contentResolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, part)
                }.getOrNull()
                ?: return null
        }
        return parent
    }

    private fun findChild(tree: Uri, rel: String): Uri? {
        var parent = root(tree)
        for (part in rel.split('/').filter { it.isNotEmpty() }) parent = childNamed(tree, parent, part) ?: return null
        return parent
    }

    private fun childNamed(tree: Uri, parent: Uri, name: String): Uri? = runCatching {
        app.contentResolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent)),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == name) return@use DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
            }
            null
        }
    }.getOrNull()

    private companion object {
        /** The folders Satchel keeps in step live. */
        private val SYNCED = setOf("Inbox", "Todo", "Keep", "Read")

        const val KEY = "tree_uri"
        const val TOOL = "calm-ports"
        // Shared by every Vault: capture, To read and the home screen each make their own.
        val writeLock = Any()
        val journalLock = Any()
        /** Keep notes already read, with the file's date and size at the time. */
        private val keepRead = java.util.concurrent.ConcurrentHashMap<String, Pair<String, KeepNote>>()
    }
}

/** One indexed OCR or text file inside the Kula vault. */
data class VaultOcrDoc(
    val rel: String,
    val title: String,
    val body: String,
    val sourceRel: String = "",
)

/** What came of deleting something. [taken]: it was removed from the place it had gone to as well. */
class Deleted(val result: SaveResult, val taken: Boolean = false, val back: () -> SaveResult = { SaveResult.Conflict })

/** What happened to a memo, and the Inbox card that holds it. */
data class Filed(val result: SaveResult, val rel: String)
