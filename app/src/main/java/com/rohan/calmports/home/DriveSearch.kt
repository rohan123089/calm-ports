package com.rohan.calmports.home

import android.accounts.Account
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One connected Google Drive account (no tokens or secrets stored on disk). */
data class DriveAccount(
    val email: String,
    val label: String = "",
) {
    val displayName: String get() = label.trim().ifEmpty { email.substringBefore('@').ifBlank { email } }
}

/** One file or folder returned by Google Drive API v3 `files.list`. */
data class DriveFile(
    val accountEmail: String,
    val accountLabel: String,
    val id: String,
    val name: String,
    val mimeType: String,
    val modifiedDate: String,
    val webViewLink: String,
)

/** Result of searching connected Google Drive accounts. */
data class DriveBatchResult(
    val files: List<DriveFile> = emptyList(),
    val reconnectEmails: Set<String> = emptySet(),
    val hadError: Boolean = false,
)

/**
 * Pure Kotlin helpers for Google Drive API v3 search queries, JSON parsing (no Android `org.json`
 * stub issues in JVM tests), and account list serialization.
 */
object DriveFormat {
    private const val MAX_RESULTS_PER_ACCOUNT = 6

    fun escapeQuery(raw: String): String =
        raw.trim().replace("\\", "\\\\").replace("'", "\\'")

    fun buildSearchUrl(query: String, pageSize: Int = MAX_RESULTS_PER_ACCOUNT): String {
        val q = "trashed=false and name contains '${escapeQuery(query)}'"
        val encodedQ = URLEncoder.encode(q, "UTF-8")
        val fields = URLEncoder.encode("files(id,name,mimeType,modifiedTime,webViewLink)", "UTF-8")
        return "https://www.googleapis.com/drive/v3/files" +
            "?q=$encodedQ" +
            "&fields=$fields" +
            "&includeItemsFromAllDrives=true" +
            "&supportsAllDrives=true" +
            "&orderBy=modifiedTime+desc" +
            "&pageSize=$pageSize"
    }

    fun friendlyType(mimeType: String): String = when {
        mimeType == "application/vnd.google-apps.folder" -> "Folder"
        mimeType == "application/vnd.google-apps.document" -> "Doc"
        mimeType == "application/vnd.google-apps.spreadsheet" -> "Sheet"
        mimeType == "application/vnd.google-apps.presentation" -> "Slides"
        mimeType == "application/vnd.google-apps.form" -> "Form"
        mimeType == "application/vnd.google-apps.drawing" -> "Drawing"
        mimeType == "application/pdf" -> "PDF"
        mimeType.startsWith("image/") -> "Image"
        mimeType.startsWith("video/") -> "Video"
        mimeType.startsWith("audio/") -> "Audio"
        mimeType.startsWith("text/") -> "Text"
        else -> ""
    }

    /** Shows the account label or email prefix only when more than one Drive is connected. */
    fun shortAccountTag(email: String, label: String, totalAccounts: Int): String {
        if (totalAccounts <= 1) return ""
        return label.trim().ifEmpty { email.substringBefore('@').ifBlank { email } }
    }

    fun toSearchEntry(file: DriveFile, totalAccounts: Int): SearchEntry {
        val detail = listOf(
            friendlyType(file.mimeType),
            shortAccountTag(file.accountEmail, file.accountLabel, totalAccounts),
        ).filter { it.isNotBlank() }.joinToString(" \u00B7 ")
        return SearchEntry(
            id = "drive:${file.accountEmail}:${file.id}",
            kind = SearchKind.Drive,
            title = file.name,
            detail = detail,
            trailing = file.modifiedDate,
            keywords = "${file.accountEmail} ${file.accountLabel} ${friendlyType(file.mimeType)}",
        )
    }

    fun parseEmailJson(json: String): String? {
        val obj = parseJsonObject(json) ?: return null
        return obj["email"]?.takeIf { it.isNotBlank() && '@' in it }
    }

    fun parseFilesJson(json: String, accountEmail: String, accountLabel: String): List<DriveFile> {
        val objects = parseFilesArray(json) ?: return emptyList()
        return objects.mapNotNull { map ->
            val id = map["id"]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = map["name"]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val mimeType = map["mimeType"].orEmpty()
            val modifiedDate = map["modifiedTime"].orEmpty().take(10)
            val link = map["webViewLink"].orEmpty().ifBlank { "https://drive.google.com/file/d/$id/view" }
            DriveFile(
                accountEmail = accountEmail,
                accountLabel = accountLabel,
                id = id,
                name = name,
                mimeType = mimeType,
                modifiedDate = modifiedDate,
                webViewLink = link,
            )
        }
    }

    fun serializeAccounts(accounts: List<DriveAccount>): String =
        accounts
            .filter { it.email.isNotBlank() }
            .distinctBy { it.email.lowercase() }
            .joinToString("\n") { acc ->
                val cleanEmail = acc.email.trim().replace("\n", "").replace("\t", "")
                val cleanLabel = acc.label.trim().replace("\n", " ").replace("\t", " ")
                "$cleanEmail\t$cleanLabel"
            }

    fun deserializeAccounts(raw: String?): List<DriveAccount> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .mapNotNull { line ->
                if (line.isBlank()) return@mapNotNull null
                val email = line.substringBefore('\t').trim()
                if (email.isEmpty()) return@mapNotNull null
                val label = if ('\t' in line) line.substringAfter('\t').trim() else ""
                DriveAccount(email, label)
            }
            .distinctBy { it.email.lowercase() }
            .toList()
    }

    // ---- Minimal pure-Kotlin JSON string scanner for Drive API responses ----

    private fun parseFilesArray(json: String): List<Map<String, String>>? {
        val scanner = JsonScanner(json)
        scanner.skipWs()
        if (!scanner.consume('{')) return null
        scanner.skipWs()
        if (scanner.consume('}')) return emptyList()
        while (true) {
            scanner.skipWs()
            val key = scanner.readString() ?: return null
            scanner.skipWs()
            if (!scanner.consume(':')) return null
            scanner.skipWs()
            if (key == "files") {
                if (!scanner.consume('[')) return null
                val out = ArrayList<Map<String, String>>()
                scanner.skipWs()
                if (scanner.consume(']')) return out
                while (true) {
                    scanner.skipWs()
                    val item = scanner.readFlatObject() ?: return null
                    out.add(item)
                    scanner.skipWs()
                    if (scanner.consume(']')) return out
                    if (!scanner.consume(',')) return null
                }
            } else {
                if (!scanner.skipValue()) return null
            }
            scanner.skipWs()
            if (scanner.consume('}')) return emptyList()
            if (!scanner.consume(',')) return null
        }
    }

    private fun parseJsonObject(json: String): Map<String, String>? {
        val scanner = JsonScanner(json)
        scanner.skipWs()
        return scanner.readFlatObject()
    }

    private class JsonScanner(private val src: String) {
        private var pos = 0

        fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun consume(ch: Char): Boolean {
            if (pos < src.length && src[pos] == ch) {
                pos++
                return true
            }
            return false
        }

        fun readFlatObject(): Map<String, String>? {
            if (!consume('{')) return null
            val out = LinkedHashMap<String, String>()
            skipWs()
            if (consume('}')) return out
            while (true) {
                skipWs()
                val key = readString() ?: return null
                skipWs()
                if (!consume(':')) return null
                skipWs()
                if (pos < src.length && src[pos] == '"') {
                    out[key] = readString() ?: return null
                } else {
                    if (!skipValue()) return null
                }
                skipWs()
                if (consume('}')) return out
                if (!consume(',')) return null
            }
        }

        fun readString(): String? {
            if (!consume('"')) return null
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) return null
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) return null
                                val code = src.substring(pos, pos + 4).toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return null
        }

        fun skipValue(): Boolean {
            skipWs()
            if (pos >= src.length) return false
            return when (src[pos]) {
                '"' -> readString() != null
                '{' -> {
                    pos++
                    skipWs()
                    if (consume('}')) return true
                    while (true) {
                        if (readString() == null) return false
                        skipWs()
                        if (!consume(':')) return false
                        if (!skipValue()) return false
                        skipWs()
                        if (consume('}')) return true
                        if (!consume(',')) return false
                        skipWs()
                    }
                    @Suppress("UNREACHABLE_CODE")
                    false
                }
                '[' -> {
                    pos++
                    skipWs()
                    if (consume(']')) return true
                    while (true) {
                        if (!skipValue()) return false
                        skipWs()
                        if (consume(']')) return true
                        if (!consume(',')) return false
                    }
                    @Suppress("UNREACHABLE_CODE")
                    false
                }
                else -> {
                    val start = pos
                    while (pos < src.length && src[pos] != ',' && src[pos] != '}' && src[pos] != ']' && !src[pos].isWhitespace()) {
                        pos++
                    }
                    pos > start
                }
            }
        }
    }
}

/** Stores the list of connected Google Drive emails and optional labels (no tokens). */
object DriveStore {
    private const val PREFS = "calm_drive"
    private const val KEY_ACCOUNTS = "accounts"

    fun accounts(ctx: Context): List<DriveAccount> =
        DriveFormat.deserializeAccounts(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ACCOUNTS, null))

    fun save(ctx: Context, accounts: List<DriveAccount>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ACCOUNTS, DriveFormat.serializeAccounts(accounts))
            .apply()
    }

    fun add(ctx: Context, account: DriveAccount) {
        val current = accounts(ctx).filterNot { it.email.equals(account.email, ignoreCase = true) }
        save(ctx, current + account)
    }

    fun rename(ctx: Context, email: String, label: String) {
        val next = accounts(ctx).map {
            if (it.email.equals(email, ignoreCase = true)) it.copy(label = label.trim()) else it
        }
        save(ctx, next)
    }

    fun remove(ctx: Context, email: String) {
        save(ctx, accounts(ctx).filterNot { it.email.equals(email, ignoreCase = true) })
    }
}

/**
 * Google Play Services `AuthorizationClient` + Drive REST v3 helper.
 *
 * Uses `drive.metadata.readonly` (file names/links/dates only) with zero client secret or custom
 * URI scheme redirects. Play Services matches `com.rohan.calmports` + the APK's SHA-1 fingerprint
 * against the user's Android OAuth client ID in Google Cloud Console.
 */
object DriveClient {
    const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.metadata.readonly"
    const val EMAIL_SCOPE = "https://www.googleapis.com/auth/userinfo.email"
    private const val USERINFO_URL = "https://www.googleapis.com/oauth2/v2/userinfo"
    private const val TIMEOUT_MS = 5_000

    fun isPlayServicesAvailable(ctx: Context): Boolean = runCatching {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(ctx) == ConnectionResult.SUCCESS
    }.getOrDefault(false)

    fun buildAddAccountRequest(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_SCOPE), Scope(EMAIL_SCOPE)))
            .setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT)
            .build()

    fun buildReconnectRequest(email: String): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_SCOPE), Scope(EMAIL_SCOPE)))
            .setAccount(Account(email, "com.google"))
            .setPrompt(AuthorizationRequest.Prompt.CONSENT)
            .build()

    private fun buildSilentRequest(email: String): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
            .setAccount(Account(email, "com.google"))
            .build()

    suspend fun authorize(ctx: Context, request: AuthorizationRequest): AuthorizationResult =
        Identity.getAuthorizationClient(ctx).authorize(request).awaitTask()

    fun resultFromIntent(ctx: Context, data: Intent?): AuthorizationResult? =
        if (data == null) null
        else runCatching { Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(data) }.getOrNull()

    fun fetchEmail(accessToken: String): String? {
        val body = httpGet(USERINFO_URL, accessToken) ?: return null
        return DriveFormat.parseEmailJson(body)
    }

    suspend fun searchAll(ctx: Context, accounts: List<DriveAccount>, query: String): DriveBatchResult {
        val trimmed = query.trim()
        if (accounts.isEmpty() || trimmed.length < 2) return DriveBatchResult()
        val outcomes = coroutineScope {
            accounts.map { account ->
                async { searchOne(ctx, account, trimmed) }
            }.awaitAll()
        }
        val files = ArrayList<DriveFile>()
        val reconnect = LinkedHashSet<String>()
        var hadError = false
        for (o in outcomes) {
            when (o) {
                is OneOutcome.Ok -> files.addAll(o.files)
                is OneOutcome.NeedsReconnect -> reconnect.add(o.email)
                OneOutcome.Error -> hadError = true
            }
        }
        val sorted = files
            .distinctBy { "${it.accountEmail.lowercase()}:${it.id}" }
            .sortedByDescending { it.modifiedDate }
        return DriveBatchResult(sorted, reconnect, hadError)
    }

    private sealed interface OneOutcome {
        data class Ok(val files: List<DriveFile>) : OneOutcome
        data class NeedsReconnect(val email: String) : OneOutcome
        data object Error : OneOutcome
    }

    private suspend fun searchOne(ctx: Context, account: DriveAccount, query: String): OneOutcome {
        val auth = runCatching { authorize(ctx, buildSilentRequest(account.email)) }.getOrNull()
            ?: return OneOutcome.Error
        if (auth.hasResolution()) return OneOutcome.NeedsReconnect(account.email)
        val token = auth.accessToken?.takeIf { it.isNotBlank() } ?: return OneOutcome.NeedsReconnect(account.email)
        val url = DriveFormat.buildSearchUrl(query)
        val response = httpGetWithCode(url, token)
        return when (response.first) {
            200 -> OneOutcome.Ok(DriveFormat.parseFilesJson(response.second.orEmpty(), account.email, account.label))
            401, 403 -> OneOutcome.NeedsReconnect(account.email)
            else -> OneOutcome.Error
        }
    }

    fun openFile(ctx: Context, file: DriveFile): Boolean {
        val uri = runCatching { Uri.parse(file.webViewLink) }.getOrNull() ?: return false
        val driveIntent = Intent(Intent.ACTION_VIEW, uri).setPackage(WebSearch.GOOGLE_DRIVE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { ctx.startActivity(driveIntent) }.isSuccess) return true
        val browserIntent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { ctx.startActivity(browserIntent) }.isSuccess
    }

    private fun httpGet(url: String, bearerToken: String): String? {
        val (code, body) = httpGetWithCode(url, bearerToken)
        return if (code == 200) body else null
    }

    private fun httpGetWithCode(url: String, bearerToken: String): Pair<Int, String?> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            val code = conn.responseCode
            val body = if (code == 200) conn.inputStream.bufferedReader().use { it.readText() } else null
            code to body
        } catch (_: Exception) {
            -1 to null
        } finally {
            conn?.disconnect()
        }
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result -> if (cont.isActive) cont.resume(result) }
        addOnFailureListener { err -> if (cont.isActive) cont.resumeWithException(err) }
        addOnCanceledListener { if (cont.isActive) cont.cancel() }
    }
}

/** One locally synced Drive folder chosen with Android's folder picker (no OAuth required). */
data class LocalDriveFolder(
    val uri: String,
    val label: String = "",
) {
    val displayName: String get() = label.trim().ifEmpty { LocalDriveFormat.deriveFolderLabel(uri) }
}

/** One file indexed offline from a locally synced Drive folder. */
data class LocalDriveFile(
    val folderUri: String,
    val folderLabel: String,
    val fileUri: String,
    val name: String,
    val relPath: String,
    val mimeType: String,
    val modifiedDate: String,
)

/** Pure Kotlin helpers for local multi-folder Drive storage and display labels. */
object LocalDriveFormat {
    fun deriveFolderLabel(uriString: String): String {
        val decoded = runCatching {
            java.net.URLDecoder.decode(uriString.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(uriString)
        val afterColon = decoded.substringAfterLast(':', decoded)
        val last = afterColon.trimEnd('/').substringAfterLast('/', afterColon)
        return last.ifBlank { "Local folder" }
    }

    fun serializeFolders(folders: List<LocalDriveFolder>): String =
        folders
            .filter { it.uri.isNotBlank() }
            .distinctBy { it.uri }
            .joinToString("\n") { f ->
                val cleanUri = f.uri.trim().replace("\n", "").replace("\t", "")
                val cleanLabel = f.label.trim().replace("\n", " ").replace("\t", " ")
                "$cleanUri\t$cleanLabel"
            }

    fun deserializeFolders(raw: String?): List<LocalDriveFolder> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .mapNotNull { line ->
                if (line.isBlank()) return@mapNotNull null
                val uri = line.substringBefore('\t').trim()
                if (uri.isEmpty()) return@mapNotNull null
                val label = if ('\t' in line) line.substringAfter('\t').trim() else ""
                LocalDriveFolder(uri, label)
            }
            .distinctBy { it.uri }
            .toList()
    }

    fun toSearchEntry(file: LocalDriveFile, totalFolders: Int): SearchEntry {
        val folderTag = if (totalFolders > 1) file.folderLabel else ""
        val type = DriveFormat.friendlyType(file.mimeType)
        val detail = listOf(type, folderTag).filter { it.isNotBlank() }.joinToString(" \u00B7 ")
        return SearchEntry(
            id = "localdrive:${file.fileUri}",
            kind = SearchKind.Drive,
            title = file.name,
            detail = detail,
            trailing = file.modifiedDate,
            keywords = "${file.relPath} ${file.folderLabel} $type",
        )
    }
}

/** Persists multiple locally synced Drive folders via Android SAF tree URIs. */
object LocalDriveStore {
    private const val PREFS = "calm_drive"
    private const val KEY_FOLDERS = "local_folders"

    fun folders(ctx: Context): List<LocalDriveFolder> =
        LocalDriveFormat.deserializeFolders(
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_FOLDERS, null),
        )

    fun save(ctx: Context, folders: List<LocalDriveFolder>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_FOLDERS, LocalDriveFormat.serializeFolders(folders))
            .apply()
    }

    fun add(ctx: Context, uri: Uri, label: String = "") {
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val uriStr = uri.toString()
        val current = folders(ctx).filterNot { it.uri == uriStr }
        save(ctx, current + LocalDriveFolder(uriStr, label.trim()))
    }

    fun rename(ctx: Context, uri: String, label: String) {
        save(ctx, folders(ctx).map { if (it.uri == uri) it.copy(label = label.trim()) else it })
    }

    fun remove(ctx: Context, uri: String) {
        runCatching {
            ctx.contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        save(ctx, folders(ctx).filterNot { it.uri == uri })
    }
}

/** Indexes filenames offline across multiple locally synced Drive folders (SAF). */
object LocalDriveIndexer {
    private val DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

    fun indexAll(
        ctx: Context,
        folders: List<LocalDriveFolder>,
        maxPerFolder: Int = 600,
        maxDepth: Int = 6,
    ): List<LocalDriveFile> {
        if (folders.isEmpty()) return emptyList()
        val out = ArrayList<LocalDriveFile>()
        val proj = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        for (folder in folders) {
            val tree = runCatching { Uri.parse(folder.uri) }.getOrNull() ?: continue
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: continue
            var count = 0
            val label = folder.displayName

            fun walk(parentDocId: String, relPrefix: String, depth: Int) {
                if (depth > maxDepth || count >= maxPerFolder) return
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
                val dirs = ArrayList<Pair<String, String>>()
                runCatching {
                    ctx.contentResolver.query(childrenUri, proj, null, null, null)?.use { c ->
                        while (c.moveToNext() && count < maxPerFolder) {
                            val id = c.getString(0) ?: continue
                            val name = c.getString(1) ?: continue
                            if (name.startsWith('.')) continue
                            val mime = c.getString(2).orEmpty()
                            val modifiedMs = if (c.isNull(3)) 0L else c.getLong(3)
                            val rel = if (relPrefix.isEmpty()) name else "$relPrefix/$name"
                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                dirs.add(id to rel)
                            } else {
                                val fileUri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString()
                                val date = if (modifiedMs > 0L) {
                                    Instant.ofEpochMilli(modifiedMs).atZone(ZoneId.systemDefault()).toLocalDate().format(DATE_FMT)
                                } else ""
                                out.add(LocalDriveFile(folder.uri, label, fileUri, name, rel, mime, date))
                                count++
                            }
                        }
                    }
                }
                for ((dirId, dirRel) in dirs) {
                    if (count >= maxPerFolder) break
                    walk(dirId, dirRel, depth + 1)
                }
            }

            walk(rootDocId, "", 0)
        }
        return out
    }

    fun openFile(ctx: Context, file: LocalDriveFile): Boolean {
        val uri = runCatching { Uri.parse(file.fileUri) }.getOrNull() ?: return false
        val mime = file.mimeType.ifBlank { runCatching { ctx.contentResolver.getType(uri) }.getOrNull().orEmpty() }
            .ifBlank { "*/*" }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { ctx.startActivity(intent) }.isSuccess
    }
}

