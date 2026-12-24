package com.rohan.calmports.vault

import com.rohan.calmports.kula.CaptureFormat
import com.rohan.calmports.kula.SafeEdit
import java.time.OffsetDateTime

enum class VaultStatus { Connected, Missing, PermissionLost }

sealed interface SaveResult {
    data object Saved : SaveResult
    data object NoVault : SaveResult
    data object PermissionLost : SaveResult
    data object Conflict : SaveResult
    data class IoError(val message: String = "") : SaveResult
}

data class VaultTodoFile(val rel: String, val text: String, val snapshot: SafeEdit.Snapshot)

data class VaultCapture(val rel: String, val item: CaptureFormat.CaptureItem)

object VaultLogic {
    fun captureNoteWithBody(
        body: String,
        why: String,
        source: String,
        labels: List<String> = emptyList(),
        now: OffsetDateTime = OffsetDateTime.now(),
    ): Pair<String, String> {
        val trimmed = body.trim()
        val kind = CaptureFormat.guessKind(trimmed)
        val url = CaptureFormat.extractUrl(trimmed)
        val noteBody = CaptureFormat.addBody(trimmed, why, kind)
        val note = CaptureFormat.captureNoteText(
            noteBody,
            source = source,
            kind = kind,
            url = url,
            why = why,
            labels = labels,
            now = now,
        )
        return kind to note
    }

    fun uniqueRelPath(baseRel: String, exists: (String) -> Boolean): String {
        if (!exists(baseRel)) return baseRel
        val hasMd = baseRel.endsWith(".md", ignoreCase = true)
        val stem = if (hasMd) baseRel.dropLast(3) else baseRel
        val ext = if (hasMd) baseRel.takeLast(3) else ""
        for (n in 2..99) {
            val candidate = "$stem-$n$ext"
            if (!exists(candidate)) return candidate
        }
        return "$stem-99$ext"
    }

    fun appendLineSafely(existing: String?, line: String): String {
        if (existing == null) return "---\ntype: todo\n---\n\n$line\n"
        return if (existing.endsWith("\n")) existing + line + "\n" else existing + "\n" + line + "\n"
    }

    /** A saved time in this phone's time zone, as `2026-12-24 11:45`. Kula may write it in another one. */
    fun localStamp(saved: String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
        runCatching { java.time.OffsetDateTime.parse(saved.trim()).atZoneSameInstant(zone).toLocalDateTime().toString().take(16).replace('T', ' ') }
            .getOrDefault(saved.trim().take(16).replace('T', ' '))

    fun parseLabels(raw: String): List<String> =
        raw.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
}
