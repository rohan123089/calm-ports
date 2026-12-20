// Copied from Kula Satchel (rohan123089/chrome_like_offline_pdf_editor_with_ocr, satchel/format/.../vault/Journal.kt) so Calm ports reads and writes the vault exactly as Kula does.
// Only the package name changed. Keep in step with the original; do not fork the format.
package com.rohan.calmports.kula

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.random.Random

/**
 * Desktop-compatible journal lines for vault writes.
 * Path shape: `.journal/<device>/<YYYY-MM-DD>.jsonl` plus `.journal/blobs/<sha256>`.
 * Actor for Satchel is always the string `satchel` (Rule 3).
 */
object Journal {
    const val ACTOR = "satchel"
    const val DIR = ".journal"
    const val BLOBS = "blobs"

    data class Entry(
        val path: String,
        val op: String,
        val reason: String,
        val before: String? = null,
        val after: String = "",
        val created: Boolean = false,
        val removed: Boolean = false,
        val tool: String = "satchel",
        val batchId: String = newBatchId(),
        val ts: Instant = Instant.now(),
        val device: String = "phone",
    )

    data class Prepared(
        val jsonLine: String,
        val dayRel: String,
        val blobRels: List<Pair<String, ByteArray>>,
        val batchId: String,
    )

    fun deviceFolder(raw: String): String {
        val s = raw.replace(Regex("[^A-Za-z0-9._-]+"), "_").replace(Regex("^[._]+"), "").take(60)
        return s.ifEmpty { "phone" }
    }

    fun newBatchId(): String {
        val bytes = ByteArray(6)
        Random.Default.nextBytes(bytes)
        return bytes.joinToString("") { b -> "%02x".format(b) }
    }

    fun sha1Hex(text: String): String = digest("SHA-1", text.toByteArray(Charsets.UTF_8))

    fun sha256Hex(bytes: ByteArray): String = digest("SHA-256", bytes)

    fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

    fun prepare(entry: Entry): Prepared {
        val device = deviceFolder(entry.device)
        val ts = entry.ts.atOffset(ZoneOffset.UTC).format(DateTimeFormatter.ISO_INSTANT)
        val day = ts.take(10)
        val blobs = mutableListOf<Pair<String, ByteArray>>()
        val baseHash = if (entry.before == null) {
            ""
        } else {
            val bytes = entry.before.toByteArray(Charsets.UTF_8)
            val hash = sha256Hex(bytes)
            blobs += "$DIR/$BLOBS/$hash" to bytes
            hash
        }
        val newHash = if (entry.removed) {
            ""
        } else {
            val bytes = entry.after.toByteArray(Charsets.UTF_8)
            val hash = sha256Hex(bytes)
            blobs += "$DIR/$BLOBS/$hash" to bytes
            hash
        }
        val reasonPart = if (entry.reason.isNotBlank()) {
            ""","reason":${jsonString(entry.reason.take(300))}"""
        } else {
            ""
        }
        val removedPart = if (entry.removed) ""","removed":true""" else ""
        val line = buildString {
            append("{")
            append("\"ts\":${jsonString(ts)},")
            append("\"device\":${jsonString(device)},")
            append("\"v\":1,")
            append("\"id\":${jsonString(entry.batchId)},")
            append("\"batch_id\":${jsonString(entry.batchId)},")
            append("\"actor\":${jsonString(ACTOR)},")
            append("\"task_id\":\"\",")
            append("\"rules_version\":\"\",")
            append("\"kind\":\"note\",")
            append("\"tool\":${jsonString(entry.tool)},")
            append("\"op\":${jsonString(entry.op)},")
            append("\"path\":${jsonString(entry.path)},")
            append("\"created\":${entry.created},")
            append("\"before_sha1\":${jsonString(if (entry.before == null) "" else sha1Hex(entry.before))},")
            append("\"after_sha1\":${jsonString(if (entry.removed) "" else sha1Hex(entry.after))},")
            append("\"base_hash\":${jsonString(baseHash)},")
            append("\"new_hash\":${jsonString(newHash)}")
            append(removedPart)
            append(reasonPart)
            append(""","approval":{"state":"auto"}""")
            append("}")
        }
        return Prepared(
            jsonLine = line,
            dayRel = "$DIR/$device/$day.jsonl",
            blobRels = blobs,
            batchId = entry.batchId,
        )
    }

    fun jsonString(s: String): String = buildString {
        append('"')
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
        append('"')
    }

    private fun digest(algo: String, bytes: ByteArray): String {
        val md = MessageDigest.getInstance(algo)
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
