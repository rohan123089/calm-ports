package com.rohan.calmports.vault

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.rohan.calmports.kula.CaptureFormat
import com.rohan.calmports.kula.Journal
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.read.ReadEntry
import com.rohan.calmports.read.ReadList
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

    fun hasVault(): Boolean = treeUri != null

    fun remember(uri: Uri) {
        runCatching {
            app.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        treeUri = uri
    }

    // ---- what the home screen asks for ----

    /** Text of every to-do note under `Todo/` (not the `_lists.md` bookkeeping). */
    fun todoNotes(): List<Pair<String, String>> =
        markdownNames("Todo").filter { !it.startsWith("_") }.mapNotNull { name -> readText("Todo/$name")?.let { "Todo/$name" to it } }

    /**
     * Ticks the open to-do whose line text is [raw]. False if the note changed so that the line can no longer
     * be found exactly once; nothing is written then.
     */
    fun tickTodo(rel: String, raw: String): Boolean {
        val before = readText(rel) ?: return false
        val after = TodoFormat.tickByText(before, raw) ?: return false
        return writeExisting(rel, after, "tick to-do", before)
    }

    /** Appends a to-do line to `Todo/To-do.md`, creating it the way Satchel does. */
    fun addTodoLine(line: String): Boolean {
        val rel = TodoFormat.NEW_TODO_PATH
        val existing = readText(rel)
        return if (existing == null) {
            createNew(rel, "---\ntype: todo\n---\n\n$line\n", "add to-do")
        } else {
            val next = if (existing.endsWith("\n")) existing + line + "\n" else existing + "\n" + line + "\n"
            writeExisting(rel, next, "add to-do", existing)
        }
    }

    /**
     * Kula's capture: one new file in `Inbox/`, never touching an existing one. The kind (note, link, list)
     * is guessed the way Kula guesses it; [why] is the "why I kept it" line.
     */
    fun addCapture(text: String, why: String = "", source: String = "calm-ports"): Boolean {
        val body = text.trim()
        if (body.isEmpty()) return false
        val now = OffsetDateTime.now()
        val kind = CaptureFormat.guessKind(body)
        val rel = CaptureFormat.captureRelPath(body, deviceTag, now)
        val note = CaptureFormat.captureNoteText(
            body, source = source, kind = kind, url = CaptureFormat.extractUrl(body), why = why, now = now,
        )
        return createNew(rel, note, "quick capture")
    }

    fun addNote(text: String): Boolean = addCapture(text)

    // ---- To read ----

    fun readList(): List<ReadEntry> = ReadList.parse(readText(ReadList.PATH))

    /** Drops a link or a line of text into To read. */
    fun addToRead(text: String, subject: String = ""): Boolean {
        val line = ReadList.lineFor(text, subject, TodoFormat.today()) ?: return false
        return changeReadList("add to read") { ReadList.add(it, line) }
    }

    /** Copies a shared or picked file into the vault and lists it. */
    fun addFileToRead(source: Uri): Boolean = synchronized(LOCK) {
        // Only content handed over by another app: a file:// path could point at this app's own private files.
        if (source.scheme != "content") return false
        val tree = treeUri ?: return false
        val resolver = app.contentResolver
        val name = displayName(source)?.replace(Regex("[\\\\/:*?\"<>|#^\\[\\]]+"), " ")?.trim()?.ifEmpty { null } ?: "file"
        val parent = ensureDir(tree, ReadList.FILES_DIR) ?: return false
        val created = DocumentsContract.createDocument(
            resolver, parent, resolver.getType(source) ?: "application/octet-stream", name,
        ) ?: return false
        val copied = runCatching {
            resolver.openInputStream(source)!!.use { input -> resolver.openOutputStream(created, "w")!!.use { input.copyTo(it) } }
        }.isSuccess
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

    /** Takes the line off the list. A dropped file stays in the vault. */
    fun removeFromRead(entry: ReadEntry): Boolean =
        changeReadList("remove from to read") { it?.let { note -> ReadList.remove(note, entry) } }

    /** A dropped file, for opening in another app. */
    fun fileUri(rel: String): Uri? = uriFor(rel)

    private fun changeReadList(reason: String, change: (String?) -> String?): Boolean = synchronized(LOCK) {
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

    // ---- storage access ----

    private fun markdownNames(relDir: String): List<String> {
        val tree = treeUri ?: return emptyList()
        val dir = findChild(tree, relDir) ?: return emptyList()
        val out = mutableListOf<String>()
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
        return out
    }

    fun readText(rel: String): String? {
        val uri = uriFor(rel) ?: return null
        return runCatching { app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
    }

    /** Create only: refuses if the file already exists. */
    private fun createNew(rel: String, text: String, reason: String): Boolean {
        if (uriFor(rel) != null) return false
        val tree = treeUri ?: return false
        val parts = rel.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return false
        val parent = ensureDir(tree, parts.dropLast(1).joinToString("/")) ?: return false
        val created = DocumentsContract.createDocument(app.contentResolver, parent, "text/markdown", parts.last()) ?: return false
        app.contentResolver.openOutputStream(created, "w")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: return false
        recordJournal(Journal.Entry(path = rel, op = "create", reason = reason, before = null, after = text, created = true, tool = TOOL, device = deviceTag))
        return true
    }

    private fun writeExisting(rel: String, text: String, reason: String, before: String): Boolean {
        val uri = uriFor(rel) ?: return false
        app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: return false
        recordJournal(Journal.Entry(path = rel, op = "edit", reason = reason, before = before, after = text, tool = TOOL, device = deviceTag))
        return true
    }

    /** One journal line plus blobs. Never throws: history must not block the save. */
    private fun recordJournal(entry: Journal.Entry): Boolean = runCatching {
        val prepared = Journal.prepare(entry)
        for ((blobRel, bytes) in prepared.blobRels) {
            if (uriFor(blobRel) != null) continue
            writeBytesCreate(blobRel, bytes) || return@runCatching false
        }
        appendText(prepared.dayRel, prepared.jsonLine + "\n")
    }.getOrDefault(false)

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

    private fun appendText(rel: String, chunk: String): Boolean {
        val existing = uriFor(rel)
        if (existing != null) {
            val prev = app.contentResolver.openInputStream(existing)?.bufferedReader()?.use { it.readText() }.orEmpty()
            app.contentResolver.openOutputStream(existing, "wt")?.use { it.write((prev + chunk).toByteArray(Charsets.UTF_8)) } ?: return false
            return true
        }
        return writeBytesCreate(rel, chunk.toByteArray(Charsets.UTF_8))
    }

    private fun uriFor(rel: String): Uri? = treeUri?.let { findChild(it, rel) }

    private fun root(tree: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun ensureDir(tree: Uri, rel: String): Uri? {
        var parent = root(tree)
        for (part in rel.split('/').filter { it.isNotEmpty() }) {
            parent = childNamed(tree, parent, part)
                ?: DocumentsContract.createDocument(app.contentResolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, part)
                ?: return null
        }
        return parent
    }

    private fun findChild(tree: Uri, rel: String): Uri? {
        var parent = root(tree)
        for (part in rel.split('/').filter { it.isNotEmpty() }) parent = childNamed(tree, parent, part) ?: return null
        return parent
    }

    private fun childNamed(tree: Uri, parent: Uri, name: String): Uri? {
        app.contentResolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent)),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == name) return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
            }
        }
        return null
    }

    private companion object {
        const val KEY = "tree_uri"
        const val TOOL = "calm-ports"
        val LOCK = Any()
    }
}
