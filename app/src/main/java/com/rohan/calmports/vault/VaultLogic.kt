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

    /** A page kept for reading: the same `Saved/` note Satchel writes, so Satchel's Read tab and Kula show it too. */
    fun savedPageNote(url: String, page: com.rohan.calmports.read.Article, now: OffsetDateTime = OffsetDateTime.now()): Pair<String, String> {
        val title = page.title.ifBlank { com.rohan.calmports.read.Links.slugName(url).ifEmpty { com.rohan.calmports.read.Links.plainName(url) } }
        val y = CaptureFormat::yamlValue
        val rel = "Saved/${CaptureFormat.captureStamp(now)}-calm-ports-${CaptureFormat.captureSlug(title)}.md"
        val head = listOfNotNull(
            "type: saved-page", "tags: [type/saved-page]", "date: ${CaptureFormat.localDate(now)}", "created: ${CaptureFormat.localCreatedIso(now)}",
            "source: calm-ports", "status: new", "url: ${y(url)}", "title: ${y(title)}", "site: ${y(page.site)}",
            page.byline.takeIf { it.isNotEmpty() }?.let { "author: ${y(it)}" }, "locked: true".takeIf { page.locked }, "privacy: open",
        )
        return rel to "---\n${head.joinToString("\n")}\n---\n\n$title\n\n${page.markdown.trim()}\n"
    }

    /** A `Saved/` note as something to read, whichever app wrote it. */
    fun reading(note: String): com.rohan.calmports.read.Reading {
        val (fm, text) = com.rohan.calmports.kula.Frontmatter.split(note)
        val title = fm["title"].orEmpty().ifBlank { text.trim().lineSequence().first() }
        // The title is repeated as the first line, and once more as a heading by Satchel.
        var body = text.trim()
        repeat(2) { if (body.removePrefix("# ").startsWith(title)) body = body.removePrefix("# ").removePrefix(title).trim() }
        val minutes = (body.split(Regex("\\s+")).size / 230).coerceAtLeast(1)
        val length = if (fm["locked"] == "true") "Only the opening: the rest is for subscribers" else "$minutes min"
        return com.rohan.calmports.read.Reading(title, listOf(fm["author"].orEmpty(), fm["site"].orEmpty().removePrefix("www."), length).filter { it.isNotEmpty() }.joinToString(", "), body)
    }

    private val LABEL_BLOCK = Regex("^labels:[ \\t]*\\r?\\n((?:[ \\t]*- .*(?:\\r?\\n|$))+)", RegexOption.MULTILINE)

    /** An Inbox card with its group label swapped for [mark] (other labels kept), and a [title] when one is given. */
    fun sortCard(text: String, groups: List<String>, mark: String?, title: String?): String {
        // Labels written one per line would be cut in half by a one-line change, so they are put on one line first.
        val flat = LABEL_BLOCK.replace(text) { m ->
            m.groupValues[1].lines().map { it.trim().removePrefix("- ").trim() }.filter { it.isNotEmpty() }.joinToString(", ", "labels: [", "]\n")
        }
        val old = CaptureFormat.parseCaptureItem(flat).labels
        val labels = old.filter { it !in groups } + listOfNotNull(mark)
        val name = title?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val fields = buildMap {
            if (labels != old) put("labels", labels.joinToString(", ", "[", "]") { CaptureFormat.yamlValue(it) })
            if (name.isNotEmpty()) put("title", CaptureFormat.yamlValue(name))
        }
        return if (fields.isEmpty()) text else com.rohan.calmports.kula.Frontmatter.setFields(flat, fields)
    }

    /** An Inbox card with what its link turned out to be. Only what is known is written; the words below are never touched. */
    fun describeCard(text: String, url: String, title: String?, who: String, about: String): String {
        fun one(s: String) = s.replace(Regex("\\s+"), " ").trim()
        val had = com.rohan.calmports.kula.Frontmatter.split(text).first
        val fields = buildMap {
            if (url.isNotEmpty() && had["url"] != url) put("url", CaptureFormat.yamlValue(url))
            if (!title.isNullOrBlank()) put("title", CaptureFormat.yamlValue(one(title)))
            if (who.isNotBlank() && had["author"].isNullOrEmpty()) put("author", CaptureFormat.yamlValue(one(who)))
            if (about.isNotBlank() && had["description"].isNullOrEmpty()) put("description", CaptureFormat.yamlValue(one(about)))
        }
        return if (fields.isEmpty()) text else com.rohan.calmports.kula.Frontmatter.setFields(text, fields)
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
