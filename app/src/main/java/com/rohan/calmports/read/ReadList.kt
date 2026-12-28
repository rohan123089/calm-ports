package com.rohan.calmports.read

/** One line of the To read note. [raw] is the line exactly as written, used to change it safely. */
data class ReadEntry(
    val raw: String,
    val done: Boolean,
    val title: String,
    val url: String = "",
    /** Vault-relative path of a dropped file. */
    val file: String = "",
    val added: String = "",
    /** The group tag after a link (`#recipe`), without the hash. */
    val mark: String = "",
)

/**
 * The To read list is a plain Markdown checklist in the vault, so Kula on the desktop can read and tick it:
 * `- [ ] [Title](https://…) ➕ 2026-12-21`. Pure text work, unit-tested directly.
 */
object ReadList {
    const val PATH = "Read/To read.md"
    const val FILES_DIR = "Read/Files"
    private const val HEADER = "---\ntype: reading-list\n---\n\n"

    private val LINE = Regex("^\\s*[-*]\\s\\[([ xX])]\\s+(.*)$")
    private val ADDED = Regex("\\s*➕\\s*(\\d{4}-\\d{2}-\\d{2})")
    private val MD_LINK = Regex("\\[([^\\]]*)]\\((https?://[^\\s)]+)\\)")
    private val WIKI = Regex("\\[\\[([^\\]|]+)(?:\\|([^\\]]*))?]]")
    private val MARK = Regex("\\s+#(" + Links.marks.joinToString("|") + ")(?![\\w-])")
    private val URL = Regex("https?://[^\\s<>\"]+", RegexOption.IGNORE_CASE)

    /** An address written the way people type it: `www.example.com`, or `nytimes.com/2026/…`. */
    private val TYPED = Regex("(?<![\\w@./:-])(?:www\\.[\\w-]+\\.[^\\s<>\"]+|(?:[\\w-]+\\.)+(?:com|org|net|edu|gov|news|be)/[^\\s<>\"]+)", RegexOption.IGNORE_CASE)

    private fun links(text: String) = URL.findAll(text).toList().ifEmpty { TYPED.findAll(text).toList() }

    /** The first link in some words, ready to open, or "". */
    fun linkIn(text: String): String = links(text).firstOrNull()?.value?.let(::whole).orEmpty()

    private fun whole(found: String) = Links.unwrap(found.trimEnd('.', ',', ';').let { if (it.contains("://")) it else "https://$it" })

    fun parse(note: String?): List<ReadEntry> = note.orEmpty().lines().mapNotNull { line ->
        val m = LINE.matchEntire(line.trimEnd()) ?: return@mapNotNull null
        val done = m.groupValues[1] != " "
        val added = ADDED.find(m.groupValues[2])?.groupValues?.get(1).orEmpty()
        val body = ADDED.replace(m.groupValues[2], "").trim()
        val link = MD_LINK.find(body)
        val wiki = WIKI.find(body)
        when {
            link != null -> ReadEntry(line, done, link.groupValues[1].ifBlank { shortUrl(link.groupValues[2]) }, url = link.groupValues[2], added = added,
                mark = MARK.find(body, link.range.last + 1)?.groupValues?.get(1).orEmpty())
            wiki != null -> ReadEntry(
                line, done, wiki.groupValues[2].ifBlank { wiki.groupValues[1].substringAfterLast('/') },
                file = wiki.groupValues[1], added = added,
            )
            else -> {
                val url = URL.find(body)?.value.orEmpty()
                val rest = body.replace(url, "").trim()
                ReadEntry(line, done, rest.ifEmpty { shortUrl(url) }, url = url, added = added)
            }
        }
    }.filter { it.title.isNotEmpty() }

    fun shortUrl(url: String) =
        url.replace(Regex("^https?://(www\\.)?", RegexOption.IGNORE_CASE), "").trimEnd('/').let { if (it.length > 60) it.take(59) + "…" else it }

    private fun oneLine(s: String) = s.replace(Regex("\\s+"), " ").trim()

    private fun label(s: String) = oneLine(s).replace('[', '(').replace(']', ')').take(160)

    /**
     * The line for something dropped in: shared or pasted [text], with the [subject] a browser sends
     * as the page title. Returns null when there is nothing to save.
     */
    fun lineFor(text: String, subject: String = "", today: String): String? {
        val found = links(text).firstOrNull()?.value
        val url = found?.let(::whole)
        val words = oneLine(if (found == null) text else text.replace(found, " "))
        val title = label(subject.ifBlank { words })
        val body = when {
            url != null -> {
                val safe = url.replace("(", "%28").replace(")", "%29")
                "[${title.ifEmpty { label(shortUrl(url)) }}]($safe)"
            }
            words.isNotEmpty() -> oneLine(listOf(subject, text).filter { it.isNotBlank() }.distinct().joinToString(" - ")).take(400)
            subject.isNotBlank() -> label(subject)
            else -> return null
        }
        return "- [ ] $body ➕ $today"
    }

    /** One line for each link when several came in one message, each named by the words next to it. */
    fun linesFor(text: String, subject: String = "", today: String): List<String> {
        val found = links(text).distinctBy { Links.key(whole(it.value)) }
        if (found.size < 2) return listOfNotNull(lineFor(text, subject, today))
        fun near(s: String, last: Boolean) = s.lines().map { it.trim().trim('-', '*', '•', ':', '|').trim() }.filter { it.isNotEmpty() }
            .let { if (last) it.lastOrNull() else it.firstOrNull() }.orEmpty()
        // "Title: link" or "link Title", decided by how the message starts.
        val before = text.substring(0, found[0].range.first).isNotBlank()
        return found.mapIndexedNotNull { i, m ->
            val name = if (before) near(text.substring(if (i == 0) 0 else found[i - 1].range.last + 1, m.range.first), true)
            else near(text.substring(m.range.last + 1, found.getOrNull(i + 1)?.range?.first ?: text.length), false)
            lineFor(m.value, name, today)
        }
    }

    fun fileLine(rel: String, name: String, today: String) = "- [ ] [[$rel|${label(name).replace('|', '-')}]] ➕ $today"

    /** Adds a line at the end; an unread entry with the same link is not added twice. */
    fun add(note: String?, line: String): String {
        if (note == null) return "$HEADER$line\n"
        val url = parse(line).firstOrNull()?.url.orEmpty()
        if (url.isNotEmpty() && parse(note).any { !it.done && it.url.isNotEmpty() && Links.key(it.url) == Links.key(url) }) return note
        return (if (note.isEmpty() || note.endsWith("\n")) note else "$note\n") + line + "\n"
    }

    fun setDone(note: String, entry: ReadEntry, done: Boolean): String =
        edit(note, entry) { it.replaceFirst(if (done) "[ ]" else Regex("\\[[xX]]").find(it)?.value ?: "[x]", if (done) "[x]" else "[ ]") }

    fun remove(note: String, entry: ReadEntry): String = edit(note, entry) { null }

    /**
     * Puts every line holding [link] in a group (a tag after the link), and names it when [title] is given.
     * [Links.LET_GO] also ticks it; clearing the mark with null unticks it again. Null when the link is not on the list.
     */
    fun mark(note: String, link: String, mark: String?, title: String? = null): String? {
        val key = Links.key(link)
        var hit = false
        val lines = note.split("\n").map { line ->
            val e = parse(line).singleOrNull()?.takeIf { it.url.isNotEmpty() && Links.key(it.url) == key } ?: return@map line
            // Something finished earlier keeps its tick; only a let-go line may be brought back.
            if (e.done && e.mark != Links.LET_GO) return@map line
            hit = true
            val end = if (line.endsWith("\r")) "\r" else ""
            val box = if (mark == Links.LET_GO) "x" else " "
            val name = label(title?.takeIf { it.isNotBlank() } ?: e.title)
            var rest = LINE.matchEntire(line.trimEnd())!!.groupValues[2]
            rest = MD_LINK.find(rest)?.let { rest.removeRange(it.range) } ?: URL.replaceFirst(rest, "").replace(ADDED, "")
                .let { left -> if (left.trim() == e.title) "" else " $left" } + if (e.added.isNotEmpty()) " ➕ ${e.added}" else ""
            rest = MARK.replace(rest, "").trim()
            val url = e.url.replace("(", "%28").replace(")", "%29")
            listOf("- [$box] [$name]($url)", mark?.let { "#$it" }.orEmpty(), rest).filter { it.isNotEmpty() }.joinToString(" ") + end
        }
        return if (hit) lines.joinToString("\n") else null
    }

    /** Changes the first line equal to the entry's; if it has changed elsewhere meanwhile, nothing happens. */
    private fun edit(note: String, entry: ReadEntry, change: (String) -> String?): String {
        val lines = note.split("\n").toMutableList()
        val i = lines.indexOfFirst { it.trimEnd('\r') == entry.raw }
        if (i < 0) return note
        val next = change(lines[i])
        if (next == null) lines.removeAt(i) else lines[i] = next
        return lines.joinToString("\n")
    }
}
