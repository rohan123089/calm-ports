// Copied from Kula Satchel (rohan123089/chrome_like_offline_pdf_editor_with_ocr, satchel/format/.../vault/CaptureFormat.kt) so Calm ports reads and writes the vault exactly as Kula does.
// Only the package name changed. Keep in step with the original; do not fork the format.
package com.rohan.calmports.kula

import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Inbox capture filenames and Markdown bodies.
 * Matches desktop `js/capture/captureFormat.js` and Contracts in Kula-Implementation-Plan.
 * Device tag in the name so two phones never collide: Inbox/YYYY-MM-DD-HHmm-<device>-<slug>.md
 */
object CaptureFormat {
    private val WINDOWS_RESERVED = Regex("^(con|prn|aux|nul|com[1-9]|lpt[1-9])(?:\\.|$)", RegexOption.IGNORE_CASE)
    private val URL_ONLY = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)
    private val CHECKLIST = Regex("^\\s*[-*]\\s\\[[ xX]\\]\\s", RegexOption.MULTILINE)

    fun localDate(now: OffsetDateTime = OffsetDateTime.now()): String =
        now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))

    fun captureStamp(now: OffsetDateTime = OffsetDateTime.now()): String {
        val pad = { n: Int -> n.toString().padStart(2, '0') }
        return "${localDate(now)}-${pad(now.hour)}${pad(now.minute)}"
    }

    fun localCreatedIso(now: OffsetDateTime = OffsetDateTime.now()): String =
        now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX"))

    fun extractUrl(text: String): String {
        val t = text.trim()
        if (!URL_ONLY.matches(t)) return ""
        return runCatching {
            val uri = java.net.URI(t)
            require(uri.scheme.equals("http", true) || uri.scheme.equals("https", true))
            require(!uri.host.isNullOrBlank())
            t
        }.getOrDefault("")
    }

    fun guessKind(text: String): String = when {
        extractUrl(text).isNotEmpty() -> "link"
        CHECKLIST.containsMatchIn(text) -> "list"
        else -> "note"
    }

    fun captureSlug(text: String, max: Int = 40): String {
        var first = text.replace("\r\n", "\n").lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        if (extractUrl(first).isNotEmpty()) {
            first = first.replace(Regex("^https?://(www\\.)?", RegexOption.IGNORE_CASE), "")
        }
        var slug = first
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]+"), " ")
            .replace(Regex("[^\\w\\s-]+"), "")
            .trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), "-")
            .replace(Regex("-+"), "-")
            .trim('-')
            .take(max)
            .trimEnd('-')
        if (slug.isEmpty()) slug = "capture"
        if (WINDOWS_RESERVED.containsMatchIn(slug)) slug = "_$slug"
        return slug
    }

    /** Rel path with device tag between stamp and slug. */
    fun captureRelPath(text: String, deviceTag: String, now: OffsetDateTime = OffsetDateTime.now()): String {
        val tag = sanitizeDeviceTag(deviceTag)
        return "Inbox/${captureStamp(now)}-$tag-${captureSlug(text)}.md"
    }

    fun sanitizeDeviceTag(raw: String): String {
        val t = raw.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-')
            .take(16)
        return t.ifEmpty { "phone" }
    }

    fun yamlValue(v: String): String {
        val s = v.replace("\\", "\\\\").replace("\"", "\\\"")
        return if (s.isEmpty() || Regex("""[\s:#\[\]{}|>*&!%@`'"]""").containsMatchIn(s) || s == "true" || s == "false") {
            "\"$s\""
        } else s
    }

    fun captureNoteText(
        body: String,
        source: String = "satchel",
        kind: String = "note",
        url: String = "",
        why: String = "",
        labels: List<String> = emptyList(),
        preview: Map<String, String> = emptyMap(),
        now: OffsetDateTime = OffsetDateTime.now(),
    ): String {
        val text = body.replace("\r\n", "\n").trimEnd()
        val extra = mutableListOf<String>()
        if (url.isNotEmpty()) extra += "url: ${yamlValue(url)}"
        for (k in listOf("title", "description", "site", "image")) {
            preview[k]?.takeIf { it.isNotBlank() }?.let { extra += "$k: ${yamlValue(it)}" }
        }
        if (why.isNotBlank() && kind != "link") extra += "why: ${yamlValue(why.replace(Regex("\\s+"), " ").trim())}"
        if (labels.isNotEmpty()) {
            val joined = labels.map { yamlValue(it) }.joinToString(", ")
            extra += "labels: [$joined]"
        }
        return buildString {
            appendLine("---")
            appendLine("type: capture")
            appendLine("tags: [type/capture]")
            appendLine("date: ${localDate(now)}")
            appendLine("created: ${localCreatedIso(now)}")
            appendLine("source: $source")
            appendLine("status: new")
            appendLine("kind: $kind")
            extra.forEach { appendLine(it) }
            appendLine("privacy: open")
            appendLine("---")
            appendLine()
            appendLine(text)
            appendLine()
        }
    }

    data class CaptureItem(
        val title: String,
        val preview: String,
        val kind: String,
        val source: String,
        val url: String,
        val created: String,
        val status: String,
        val why: String,
        val labels: List<String>,
        val body: String,
        val description: String,
        val site: String,
        val image: String,
    )

    fun parseCaptureItem(text: String, rel: String = ""): CaptureItem {
        val (fm, body) = Frontmatter.split(text)
        val lines = body.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val kind = fm["kind"] ?: "note"
        val url = fm["url"] ?: extractUrl(lines.firstOrNull().orEmpty())
        val stem = rel.substringAfterLast('/').removeSuffix(".md")
        fun clean(l: String) = l.replace(Regex("^#+\\s*"), "").replace(Regex("^📎\\s*"), "")
            .replace(Regex("^[-*]\\s\\[[ xX]\\]\\s+"), "")
        var title = fm["title"] ?: clean(lines.firstOrNull().orEmpty()).ifEmpty { stem }
        if (title.length > 90) title = title.take(89) + "…"
        val previewLines = if (fm["title"] != null) lines else lines.drop(1)
        val preview = previewLines.take(2).joinToString(" ") { clean(it) }.let { if (it.length > 160) it.take(159) + "…" else it }
        val why = fm["why"] ?: if (kind == "link") {
            lines.filter { it != url && extractUrl(it).isEmpty() }.joinToString(" ")
        } else ""
        val labels = Frontmatter.parseList(fm["labels"])
        return CaptureItem(
            title = title,
            preview = preview,
            kind = kind,
            source = fm["source"].orEmpty(),
            url = url,
            created = fm["created"] ?: fm["date"].orEmpty(),
            status = fm["status"] ?: "new",
            why = why,
            labels = labels,
            body = body.trim(),
            description = fm["description"].orEmpty(),
            site = fm["site"].orEmpty(),
            image = fm["image"].orEmpty(),
        )
    }

    fun addBody(text: String, why: String, kind: String): String {
        val t = text.trim()
        val w = why.replace(Regex("\\s+"), " ").trim()
        return if (kind == "link" && w.isNotEmpty()) "$t\n\n$w" else t
    }

    fun withZone(zone: ZoneId = ZoneId.systemDefault()): OffsetDateTime =
        OffsetDateTime.now(zone)
}
