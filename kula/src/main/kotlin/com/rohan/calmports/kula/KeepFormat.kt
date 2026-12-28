// Copied from Kula Satchel (rohan123089/chrome_like_offline_pdf_editor_with_ocr, satchel/format/.../vault/KeepFormat.kt) so Calm ports reads and writes the vault exactly as Kula does.
// Only the package name changed. Keep in step with the original; do not fork the format.
package com.rohan.calmports.kula

/**
 * Keep card parse / light edits. Matches desktop `js/keep/cardModel.js` and Contracts.
 */
object KeepFormat {
    val COLORS = listOf("butter", "blush", "sage", "sky", "lilac", "teal", "rose", "plain")

    data class Card(
        val kind: String,
        val color: String,
        val pinned: Boolean,
        val archived: Boolean,
        val trashed: Boolean,
        val labels: List<String>,
        val rank: String,
        val created: String,
        val title: String,
        val body: String,
        val props: Map<String, String>,
    )

    fun parseCard(text: String): Card {
        val (fm, body) = Frontmatter.split(text)
        val lines = body.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val title = lines.firstOrNull { !EMBED_LINE.matches(it) }?.replace(Regex("^#+\\s*"), "").orEmpty()
        return Card(
            kind = fm["kind"] ?: "note",
            color = fm["color"] ?: "plain",
            pinned = fm["pinned"] == "true",
            archived = fm["archived"] == "true",
            trashed = fm["trashed"] == "true",
            labels = Frontmatter.parseList(fm["labels"]),
            rank = fm["rank"].orEmpty().trim('"'),
            created = fm["created"].orEmpty(),
            title = title,
            body = body,
            props = fm,
        )
    }

    fun withTrashed(text: String, trashed: Boolean): String =
        Frontmatter.setFields(text, mapOf("trashed" to if (trashed) "true" else "false"))

    fun withPinned(text: String, pinned: Boolean): String =
        Frontmatter.setFields(text, mapOf("pinned" to if (pinned) "true" else "false"))

    fun withColor(text: String, color: String): String {
        val c = if (color in COLORS) color else "plain"
        return Frontmatter.setFields(text, mapOf("color" to c))
    }

    fun withLabels(text: String, labels: List<String>): String {
        val joined = labels.joinToString(", ") { CaptureFormat.yamlValue(it) }
        return Frontmatter.setFields(text, mapOf("labels" to "[$joined]"))
    }

    fun withArchived(text: String, archived: Boolean): String =
        Frontmatter.setFields(text, mapOf("archived" to if (archived) "true" else "false"))

    fun withKind(text: String, kind: String): String {
        val k = if (kind in listOf("note", "list", "link", "photo", "file", "voice")) kind else "note"
        return Frontmatter.setFields(text, mapOf("kind" to k))
    }

    /** Brand-new Keep card text (same fields as desktop `newCardText`). */
    fun newCardText(
        kind: String = "note",
        color: String = "plain",
        labels: List<String> = emptyList(),
        rank: String = "",
        created: String = "",
        body: String = "",
        extra: Map<String, String> = emptyMap(),
    ): String {
        val k = if (kind in listOf("note", "list", "link", "photo", "file", "voice")) kind else "note"
        val c = if (color in COLORS) color else "plain"
        val lines = mutableListOf(
            "type: keep-card",
            "keep: true",
            "kind: $k",
            "color: $c",
            "pinned: false",
            "archived: false",
            "labels: [${labels.joinToString(", ") { CaptureFormat.yamlValue(it) }}]",
        )
        if (rank.isNotBlank()) lines += "rank: ${CaptureFormat.yamlValue(rank)}"
        if (created.isNotBlank()) lines += "created: $created"
        lines += "source: satchel"
        for ((key, value) in extra) {
            if (value.isNotBlank()) lines += "$key: ${CaptureFormat.yamlValue(value)}"
        }
        val trimmed = body.trimEnd()
        val suffix = if (trimmed.isEmpty()) "\n" else if (trimmed.endsWith("\n")) trimmed else "$trimmed\n"
        return "---\n${lines.joinToString("\n")}\n---\n$suffix"
    }

    /** Turn plain note body lines into open checklist items; sets kind to list. */
    fun asChecklist(text: String): String {
        val card = parseCard(text)
        if (card.kind == "list" || checklistPreview(text).isNotEmpty()) {
            return withKind(text, "list")
        }
        val title = card.title
        val rest = bodyWithoutTitle(card)
        val items = rest.lineSequence()
            .map { it.replace(Regex("""^\s*(?:[-*]\s+(?:\[[ xX]\]\s+)?)?"""), "").trim() }
            .filter { it.isNotEmpty() }
            .map { "- [ ] $it" }
            .toList()
        val nextBody = when {
            title.isNotBlank() && items.isNotEmpty() -> "$title\n\n${items.joinToString("\n")}"
            title.isNotBlank() -> "$title\n"
            items.isNotEmpty() -> items.joinToString("\n")
            else -> ""
        }
        return withKind(withMarkdownBody(text, nextBody), "list")
    }

    /** Reminder stamp as stored on the card (`remind:`). Empty clears. */
    fun withRemind(text: String, remind: String, remindAtIso: String = ""): String {
        val v = remind.trim()
        return if (v.isEmpty()) {
            Frontmatter.setFields(text, mapOf("remind" to "\"\"", "remind_at" to "\"\""))
        } else {
            val fields = mutableMapOf("remind" to CaptureFormat.yamlValue(v))
            if (remindAtIso.isNotBlank()) fields["remind_at"] = CaptureFormat.yamlValue(remindAtIso)
            Frontmatter.setFields(text, fields)
        }
    }

    fun withRank(text: String, rank: String): String =
        Frontmatter.setFields(text, mapOf("rank" to CaptureFormat.yamlValue(rank)))

    data class Attachment(
        val rel: String,
        val label: String,
        val kind: String, // photo | file | voice | link
    )

    /** Attachment paths from frontmatter + wiki/embed links in the body. */
    fun attachmentsOf(text: String): List<Attachment> {
        val card = parseCard(text)
        val out = LinkedHashMap<String, Attachment>()
        fun put(relRaw: String, kindHint: String) {
            val rel = relRaw.trim().trim('"').removePrefix("./")
            if (rel.isEmpty()) return
            val name = rel.substringAfterLast('/')
            val kind = when {
                kindHint.isNotBlank() -> kindHint
                rel.matches(Regex("""(?i).+\.(png|jpe?g|gif|webp|heic)$""")) -> "photo"
                rel.matches(Regex("""(?i).+\.(m4a|mp3|wav|ogg|aac)$""")) -> "voice"
                else -> "file"
            }
            if (!out.containsKey(rel)) out[rel] = Attachment(rel, name, kind)
        }
        card.props["image"]?.let { put(it, "photo") }
        card.props["file"]?.let { put(it, "file") }
        card.props["audio"]?.let { put(it, "voice") }
        val wiki = Regex("""!?\[\[([^\]|#]+)(?:[|#][^\]]*)?\]\]""")
        for (m in wiki.findAll(card.body)) put(m.groupValues[1].trim(), "")
        return out.values.toList()
    }

    /** Linked-page crumb when this card mirrors another note (`path:` / `linked: true`). */
    fun linkedPathOf(card: Card): String {
        if (card.props["linked"] == "true") {
            return card.props["path"].orEmpty().trim().trim('"')
                .ifBlank { card.props["source_path"].orEmpty().trim().trim('"') }
        }
        return card.props["path"].orEmpty().trim().trim('"')
            .ifBlank { card.props["source_path"].orEmpty().trim().trim('"') }
    }

    fun crumbOf(path: String): String {
        val parts = path.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return ""
        val leaf = parts.last().removeSuffix(".md")
        return if (parts.size == 1) leaf
        else parts.dropLast(1).takeLast(2).joinToString(" › ") + " › " + leaf
    }

    /** Replace markdown body (everything after frontmatter). */
    fun withMarkdownBody(text: String, body: String): String {
        val m = Regex("^---\\r?\\n([\\s\\S]*?)\\r?\\n---[ \\t]*(?:\\r?\\n|$)").find(text)
        val trimmed = body.trimEnd()
        val suffix = if (trimmed.isEmpty()) "\n" else if (trimmed.endsWith("\n")) trimmed else "$trimmed\n"
        return if (m == null) suffix else text.substring(0, m.range.last + 1) + suffix
    }

    data class ChecklistLine(val done: Boolean, val text: String, val nested: Int)

    /** Checklist rows from card/capture body for wall and editor previews. */
    fun checklistPreview(text: String): List<ChecklistLine> {
        val (_, body) = Frontmatter.split(text)
        val open = Regex("^(\\s*)- \\[ \\] (.*)$")
        val closed = Regex("^(\\s*)- \\[[xX]\\] (.*)$")
        val out = mutableListOf<ChecklistLine>()
        for (raw in body.lineSequence()) {
            val line = raw.trimEnd()
            val m = open.matchEntire(line) ?: closed.matchEntire(line) ?: continue
            val done = closed.matchEntire(line) != null
            val indent = m.groupValues[1].length
            out += ChecklistLine(done, m.groupValues[2].trim(), indent / 2)
        }
        return out
    }

    fun bodyWithoutTitle(card: Card): String {
        val lines = card.body.lineSequence().toList()
        if (lines.isEmpty()) return ""
        return lines.drop(1).joinToString("\n").trim()
    }

    /** http(s) URLs typed in note text, in order, without trailing punctuation. */
    fun urlsIn(text: String): List<String> =
        Regex("""https?://[^\s<>\])"']+""").findAll(text)
            .map { it.value.trimEnd('.', ',', ';', ':', '!', '?') }
            .distinct().toList()

    /** A body line that is only an embed (`![[path]]`): an attachment, never shown as editable text. */
    private val EMBED_LINE = Regex("""^\s*!\[\[([^\]|#]+)(?:[|#][^\]]*)?\]\]\s*$""")

    /** Body text after the title for the editor: embed lines hidden (they live in the file, not the text box). */
    fun editableBody(card: Card): String {
        val lines = card.body.lineSequence().toList()
        val titleIdx = lines.indexOfFirst { it.isNotBlank() && !EMBED_LINE.matches(it) }
        if (titleIdx < 0) return ""
        return lines.drop(titleIdx + 1).filterNot { EMBED_LINE.matches(it) }.joinToString("\n").trim()
    }

    /** Embed lines (`![[path]]`) present in a body, in order. */
    fun embedLines(body: String): List<String> =
        body.lineSequence().filter { EMBED_LINE.matches(it) }.map { it.trim() }.toList()

    /**
     * New body from the editor + the embeds the file already had, so saving never drops attachments
     * the editor can't see.
     */
    fun withEmbedsKept(currentBody: String, newBody: String): String {
        val have = embedLines(newBody).toSet()
        val missing = embedLines(currentBody).filter { it !in have }
        if (missing.isEmpty()) return newBody
        val base = newBody.trimEnd()
        return (if (base.isEmpty()) "" else base + "\n\n") + missing.joinToString("\n")
    }

    /** Attachments shown on a note: frontmatter image/audio/file + `![[embed]]` lines. Typed `[[links]]` are not attachments. */
    fun embedsOf(text: String): List<Attachment> {
        val card = parseCard(text)
        val out = LinkedHashMap<String, Attachment>()
        fun put(relRaw: String, kindHint: String) {
            val rel = relRaw.trim().trim('"').removePrefix("./")
            if (rel.isEmpty() || out.containsKey(rel)) return
            val kind = when {
                kindHint.isNotBlank() -> kindHint
                rel.matches(Regex("""(?i).+\.(png|jpe?g|gif|webp|heic)$""")) -> "photo"
                rel.matches(Regex("""(?i).+\.(m4a|mp3|wav|ogg|aac)$""")) -> "voice"
                else -> "file"
            }
            out[rel] = Attachment(rel, rel.substringAfterLast('/'), kind)
        }
        card.props["image"]?.let { put(it, "photo") }
        card.props["audio"]?.let { put(it, "voice") }
        card.props["file"]?.let { put(it, "") }
        for (line in embedLines(card.body)) {
            EMBED_LINE.find(line)?.let { put(it.groupValues[1].trim(), "") }
        }
        return out.values.toList()
    }

    fun composeBody(title: String, afterTitle: String): String {
        val t = title.trim()
        val rest = afterTitle.trim()
        return when {
            t.isEmpty() && rest.isEmpty() -> ""
            t.isEmpty() -> rest
            rest.isEmpty() -> t
            else -> "$t\n\n$rest"
        }
    }

    /** Append an open checklist item at the end of the markdown body (after title). */
    fun appendChecklistItem(text: String, itemText: String): String {
        val item = itemText.trim()
        if (item.isEmpty()) return text
        val card = parseCard(text)
        val after = bodyWithoutTitle(card).trimEnd()
        val line = "- [ ] $item"
        val nextBody = when {
            after.isEmpty() -> "${card.title}\n\n$line"
            else -> "${card.title}\n\n$after\n$line"
        }
        return withMarkdownBody(text, nextBody)
    }

    /** Tick one checklist line by exact item text; returns null if not found uniquely. */
    fun tickChecklistItem(text: String, itemText: String, done: Boolean = true): String? {
        val needle = itemText.trim()
        val lines = text.replace("\r\n", "\n").lines().toMutableList()
        val open = Regex("^(\\s*)- \\[ \\] (.*)$")
        val closed = Regex("^(\\s*)- \\[[xX]\\] (.*)$")
        var matchAt = -1
        for ((i, line) in lines.withIndex()) {
            val m = if (done) open.matchEntire(line) else closed.matchEntire(line)
            if (m != null && m.groupValues[2].trim() == needle) {
                if (matchAt >= 0) return null
                matchAt = i
            }
        }
        if (matchAt < 0) return null
        val m = (if (done) open else closed).matchEntire(lines[matchAt])!!
        val mark = if (done) "x" else " "
        lines[matchAt] = "${m.groupValues[1]}- [$mark] ${m.groupValues[2]}"
        return lines.joinToString("\n")
    }

    /** Keep-it transform from an Inbox capture (same fields as desktop keepCardText, plain color). */
    fun keepCardFromCapture(captureText: String, rank: String, nowIso: String, by: String = "satchel"): String {
        val item = CaptureFormat.parseCaptureItem(captureText)
        val kind = if (item.kind in listOf("note", "list", "link", "photo", "file", "voice")) item.kind else "note"
        val labels = item.labels
        var out = Frontmatter.setFields(
            captureText,
            mapOf(
                "type" to "keep-card",
                "keep" to "true",
                "kind" to kind,
                "color" to "plain",
                "pinned" to "false",
                "archived" to "false",
                "labels" to "[${labels.joinToString(", ") { CaptureFormat.yamlValue(it) }}]",
                "rank" to CaptureFormat.yamlValue(rank),
                "status" to "routed",
            ),
        )
        out = Frontmatter.appendRouted(
            out,
            "  - { to: Keep, as: keep, ts: ${CaptureFormat.yamlValue(nowIso)}, by: $by }",
        )
        return out
    }
}
