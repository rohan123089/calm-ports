package com.rohan.calmports.vault

import com.rohan.calmports.kula.CaptureFormat
import com.rohan.calmports.kula.Frontmatter
import com.rohan.calmports.kula.KeepFormat
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.read.LinkGroup
import com.rohan.calmports.read.Links

/**
 * One card in the Inbox: what came in, and where it went. This is Kula's own `Inbox/` note with Kula's own trail,
 * so the laptop shows the same thing. Pure text work, unit-tested directly.
 */
data class InboxCard(
    val rel: String,
    val title: String,
    val words: String,
    /** Where it was sent: "To-do", "Keep", "To read", "Calendar", an agent's name. Empty while it still needs a place. */
    val to: String = "",
    /** The exact line it became in that place, so it can be moved again. */
    val line: String = "",
    val created: String = "",
    /** The Keep note it was added to. Empty when it has a note of its own. */
    val into: String = "",
    /** The link it is about, when it is one. */
    val url: String = "",
    /** Who made it, and the site or file it is. */
    val from: String = "",
    /** What there is to say beyond the title. */
    val about: String = "",
    val group: LinkGroup? = null,
    /** A photo or file it holds. */
    val file: String = "",
    /** False while a link is still only an address. */
    val named: Boolean = true,
    /** Labels it was given, without the marks that sort links. */
    val labels: List<String> = emptyList(),
    /** It came without a word, so [words] is only a name for its file. */
    val wordless: Boolean = false,
) {
    /** The note in Keep that holds it, once it is there. */
    /** The words that were put in the note, when they are not simply the card's own. Kept on one line in the file. */
    val added: String get() = if (into.isEmpty()) "" else spread(line)
    val keepRel: String get() = into.ifEmpty { "Keep/" + rel.substringAfterLast('/') }

    val day: String get() = created.take(10)

    /**
     * The small tag beside it. [open] holds the to-dos still open; one that is no longer there is finished.
     * [notes] holds the names of Keep notes, by file.
     */
    fun tag(today: String, open: Set<String>?, notes: Map<String, String> = emptyMap()): String {
        if (to.isEmpty()) return "Needs a place"
        if (to == KEEP && into.isNotEmpty()) return notes[into]?.let { "$to, ${if (it.length > 18) it.take(17).trimEnd() + "\u2026" else it}" } ?: to
        if (to == READ) return group?.label ?: to
        if (to != TODO || line.isEmpty()) return to
        val task = TodoFormat.parseTaskText(line.removePrefix("- [ ] "))
        if (open != null && task.title !in open) return "Done"
        return listOf(to, TodoFormat.dayLabel(task.due, today)).filter { it.isNotEmpty() }.joinToString(", ")
    }

    companion object {
        const val TODO = "To-do"
        const val KEEP = "Keep"
        const val READ = "To read"
        const val CALENDAR = "Calendar"
        val PLACES = setOf(TODO, READ, KEEP, CALENDAR)

        private val FILE = Regex("!?\\[\\[([^\\]|]+\\.\\w{2,5})(?:\\|[^\\]]*)?]]")
        private val TRAIL = Regex("\\{\\s*to:\\s*\"?([^,\"}]+)\"?\\s*,\\s*as:")

        /** Null for a card that was thrown away. */
        fun parse(rel: String, text: String): InboxCard? {
            val item = CaptureFormat.parseCaptureItem(text, rel)
            if (item.status == "archived") return null
            val (fm, body) = Frontmatter.split(text)
            // Links are shown and sorted in To read, so one here already has its place. Finished there means finished here.
            val mark = item.labels.firstOrNull { it in Links.marks }
            if (mark == Links.LET_GO) return null
            val sent = item.status == "routed"
            val said = body.lines().filterNot { it.trim().startsWith("![[") }.joinToString("\n").trim()
            // What Satchel writes when a file came with no words.
            val wordless = said.lowercase() in setOf("shared file", "shared photo", "shared image")
            val url = item.url.ifEmpty { Links.shared(said) }
            // Satchel names the file at the top of the card, not in its words. On a link those are only its picture.
            val file = FILE.find(body)?.groupValues?.get(1)
                ?: listOf("file", "image", "audio").takeIf { url.isEmpty() }?.firstNotNullOfOrNull { k -> fm[k]?.takeIf { it.startsWith("Inbox/") || it.startsWith("Keep/") } }.orEmpty()
            val face = if (url.isEmpty()) Links.Face(item.title) else Links.face((fm["title"] ?: item.title).replace(Regex("https?://\\S+"), " "))
            val named = url.isEmpty() || !Links.isBare(face.title, url)
            val title = when {
                !named -> Links.slugName(url).ifEmpty { if (Links.short(url)) "Shared link" else Links.plainName(url) }
                wordless -> fileName(file)
                else -> face.title
            }
            val words = if (wordless) title else said
            val site = if (url.isEmpty() || Links.short(url)) "" else Links.host(url)
            val about = Links.about(words, title).ifEmpty { Links.about(item.description, title) }
            return InboxCard(
                rel, title, words, url = url, file = file, named = named, about = about,
                from = listOf(face.who.ifEmpty { fm["author"].orEmpty() }, site).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty {
                    if (!wordless) "" else if (file.isEmpty()) "Shared, but its file never arrived"
                    else listOfNotNull(if (item.source == "satchel") "Shared to Satchel" else null, fm["size"]).joinToString(", ")
                },
                group = LinkGroup.of(mark.orEmpty()) ?: if (url.isEmpty()) null else Links.guess("$title $about", url),
                to = if (sent) named(TRAIL.findAll(text.removeSuffix(body)).lastOrNull()?.groupValues?.get(1)?.trim().orEmpty()) else if (url.isNotEmpty() || mark != null) READ else "",
                line = if (sent) fm["filed_line"].orEmpty() else "",
                created = item.created,
                labels = item.labels.filter { it !in Links.marks },
                wordless = wordless,
                into = if (sent) fm["filed_in"].orEmpty() else "",
            )
        }

        /** What to call a file: its own name, or what it is when Satchel saved it as just "file.pdf". */
        private fun fileName(file: String): String {
            val name = file.substringAfterLast('/')
            val ext = name.substringAfterLast('.', "")
            return when (name.substringBeforeLast('.')) {
                "" -> "Shared file"
                "file" -> if (ext.isEmpty() || ext == "bin") "Shared file" else "${ext.uppercase()} file"
                "image" -> "Shared photo"
                "audio" -> "Shared recording"
                else -> name
            }
        }

        /** Kula writes a note's path or a list's name; the first word people know is enough. */
        private fun named(to: String) = when {
            to.isEmpty() -> "Sorted"
            to.startsWith("Todo") || to.equals("to-do", true) || to.equals("todo", true) -> TODO
            to.startsWith("Read") || to.startsWith("Saved") -> READ
            else -> to.substringAfterLast('/').removeSuffix(".md")
        }

        /** The word Kula and Satchel use in the trail for each place. */
        private fun kindOf(to: String) = when (to) { TODO -> "task"; KEEP -> "keep"; READ -> "read-later"; CALENDAR -> "event"; else -> "sent" }

        /** The card after it was sent on. Its words are never touched. */
        fun sent(text: String, to: String, line: String, nowIso: String, into: String = ""): String =
            Frontmatter.setFields(
                Frontmatter.appendRouted(text, "  - { to: $to, as: ${kindOf(to)}, ts: ${CaptureFormat.yamlValue(nowIso)}, by: calm-ports }"),
                mapOf("status" to "routed", "filed_line" to CaptureFormat.yamlValue(line)) + filedIn(text, into),
            )

        /** Only written on cards that were ever added to a note, so the others stay as Kula made them. */
        private fun filedIn(text: String, into: String): Map<String, String> =
            if (into.isEmpty() && "filed_in" !in Frontmatter.split(text).first) emptyMap() else mapOf("filed_in" to CaptureFormat.yamlValue(into))

        /** The card with its words put right. Photos and recordings in it stay, and so does everything else about it. */
        fun withWords(text: String, words: String): String {
            val (fm, body) = Frontmatter.split(text)
            val out = KeepFormat.withMarkdownBody(text, KeepFormat.withEmbedsKept(body, words.trim()))
            return if ("title" in fm) Frontmatter.setFields(out, mapOf("title" to CaptureFormat.yamlValue(words.trim().lines().first().trim()))) else out
        }

        /** Several lines kept as one, for a field in the card, and back again. */
        fun oneLine(words: String): String = words.replace("\n", " \u23CE ")
        fun spread(line: String): String = line.replace(" \u23CE ", "\n")

        fun withLine(text: String, line: String): String = Frontmatter.setFields(text, mapOf("filed_line" to CaptureFormat.yamlValue(line)))

        /** Everything in the card that goes along when it is added to a note, photos and recordings too. */
        fun contents(text: String): String = Frontmatter.split(text).second.trim()

        /** The memo each to-do came from, by the to-do's words. The newest wins. */
        fun todoSources(cards: List<InboxCard>): Map<String, InboxCard> =
            cards.filter { it.to == TODO && it.line.isNotEmpty() }.asReversed().associateBy { TodoFormat.parseTaskText(it.line.removePrefix("- [ ] ")).title }

        fun waiting(text: String): String = Frontmatter.setFields(text, mapOf("status" to "new", "filed_line" to "\"\"") + filedIn(text, ""))

        fun letGo(text: String): String = Frontmatter.setFields(text, mapOf("status" to "archived"))

        /** The Keep card made from an Inbox card: Kula's fields, the same words. */
        fun keepText(text: String, nowIso: String): String {
            val item = CaptureFormat.parseCaptureItem(text)
            val kind = item.kind.takeIf { it in setOf("note", "list", "link", "photo", "file", "voice") } ?: "note"
            val (_, body) = Frontmatter.split(text)
            val skip = Regex("^(tags|privacy|date|status|filed_line|filed_in|type|kind|labels):")
            val head = text.removeSuffix(body).lines().filter { it.isNotBlank() && it != "---" && !skip.containsMatchIn(it) }
            val labels = item.labels.joinToString(", ", "[", "]") { CaptureFormat.yamlValue(it) }
            val fields = listOf("type: keep-card", "keep: true", "kind: $kind", "color: plain", "pinned: false", "archived: false", "labels: $labels")
            return Frontmatter.appendRouted("---\n${(fields + head).joinToString("\n")}\n---\n$body", "  - { to: Keep, as: keep, ts: ${CaptureFormat.yamlValue(nowIso)}, by: calm-ports }")
        }
    }
}
