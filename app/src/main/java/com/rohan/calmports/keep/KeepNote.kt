package com.rohan.calmports.keep

import com.rohan.calmports.kula.Frontmatter
import com.rohan.calmports.kula.KeepFormat
import com.rohan.calmports.kula.RankFormat

/** One note in Keep, exactly as its file says. */
class KeepNote(val rel: String, val text: String) {
    val card = KeepFormat.parseCard(text)
    /** Empty boxes, left ready to type in on the laptop, stay in the file but are not items. */
    val items = KeepFormat.checklistPreview(text).filter { it.text.isNotEmpty() }
    private val embeds = KeepFormat.embedsOf(text)
    val photos: List<String> = embeds.filter { it.kind == "photo" }.map { it.rel }
    val files: List<KeepFormat.Attachment> = embeds.filter { it.kind != "photo" }
    /** A note that is only a list has no title line of its own; its first item must not be mistaken for one. */
    private val untitled = ITEM.containsMatchIn(card.title)
    val title: String get() = if (untitled) "" else card.title
    /** Everything under the title, without the photo and file lines, which are shown as themselves. */
    val rest: String by lazy {
        if (untitled) card.body.lines().filterNot { EMBED.matches(it) }.joinToString("\n").trim() else KeepFormat.editableBody(card)
    }
    /** What to call it in a list: its title, or its first line or item when it has none. */
    val name: String get() = title.ifEmpty { items.firstOrNull()?.text ?: rest.lines().first() }.ifEmpty { "Photo or file" }
    val isList: Boolean get() = card.kind == "list" || items.isNotEmpty()
    /** Words in a list note that are not items. */
    val aside: String get() = rest.lines().filterNot { ITEM.containsMatchIn(it) || EMPTY.matches(it) }.joinToString("\n").trim()
    val links: List<String> get() = (listOfNotNull(card.props["url"]?.takeIf { it.startsWith("http") }) + KeepFormat.urlsIn(card.body)).distinct()
    val remind: String get() = card.props["remind"].orEmpty()

    fun has(query: String): Boolean = query.isBlank() || (card.body + " " + card.labels.joinToString(" ")).contains(query.trim(), ignoreCase = true)

    companion object {
        private val ITEM = Regex("^\\s*[-*] \\[[ xX]] ")
        private val EMPTY = Regex("^\\s*[-*] \\[[ xX]]\\s*$")
        private val EMBED = Regex("^\\s*!\\[\\[[^\\]]+]]\\s*$")

        /** The note's words changed. Photos and files the editor does not show as text are kept. */
        fun written(text: String, title: String, rest: String): String {
            // An empty box at the end would lose its last space here and turn into words.
            val body = KeepFormat.composeBody(title, rest.trimEnd().lines().dropLastWhile { it.isBlank() || EMPTY.matches(it) }.joinToString("\n"))
            return KeepFormat.withMarkdownBody(text, KeepFormat.withEmbedsKept(KeepFormat.parseCard(text).body, body))
        }

        fun withItem(note: KeepNote, item: String): String =
            withAdded(note.text, item.trim().ifEmpty { return note.text }.let { "- [ ] $it" })

        /**
         * [words] put at the end of a note, touching nothing already there. In a checklist each line becomes an item, after the
         * last one that says something: before any empty boxes, photos or files that end the note.
         */
        fun withAdded(text: String, words: String): String {
            val block = block(text, words)
            if (block.isEmpty()) return text
            val lines = Frontmatter.split(text).second.split("\n").toMutableList()
            fun real(l: String) = ITEM.containsMatchIn(l) && !EMPTY.matches(l)
            val item = if (ITEM.containsMatchIn(block.first())) lines.indexOfLast(::real) else -1
            // With only empty boxes there, it goes above them.
            val boxes = if (ITEM.containsMatchIn(block.first()) && item < 0) lines.indexOfFirst { EMPTY.matches(it) } else -1
            val at = if (item >= 0) item + 1 else if (boxes >= 0) boxes else lines.indexOfLast { it.isNotBlank() } + 1
            val apart = item < 0 && boxes < 0 && at > 0
            lines.addAll(at, if (apart) listOf("") + block else block)
            if (lines.last().isNotEmpty()) lines += ""
            return withBody(text, lines)
        }

        /** Every other line stays to the letter, down to the space that makes an empty box a box. */
        private fun withBody(text: String, lines: List<String>) = text.removeSuffix(Frontmatter.split(text).second) + lines.joinToString("\n")

        /** Takes back what [withAdded] put in. Null when it is no longer there as it was, such as an item already ticked. */
        fun withoutAdded(text: String, words: String): String? = replaced(text, words, "")

        /** Changes [old] words in a note to [new] ones, right where they are. Null when they are not there as they were. */
        fun replaced(text: String, old: String, new: String): String? {
            val lines = Frontmatter.split(text).second.split("\n").toMutableList()
            for (make in listOf(::asItems, ::asWords)) {
                val block = make(old)
                if (block.isEmpty()) continue
                val at = (lines.size - block.size downTo 0).firstOrNull { i -> block.indices.all { lines[i + it].trimEnd() == block[it] } } ?: continue
                repeat(block.size) { lines.removeAt(at) }
                val next = make(new)
                lines.addAll(at, next)
                if (next.isEmpty() && at > 0 && lines[at - 1].isBlank() && (at == lines.size || lines[at].isBlank())) lines.removeAt(at - 1)
                return withBody(text, lines)
            }
            return null
        }

        private fun block(text: String, words: String): List<String> {
            val last = Frontmatter.split(text).second.lines().lastOrNull { it.isNotBlank() && !EMBED.matches(it) }.orEmpty()
            return if (KeepFormat.parseCard(text).kind == "list" || ITEM.containsMatchIn(last)) asItems(words) else asWords(words)
        }

        private fun asWords(words: String) = words.trim().lines().map { it.trimEnd() }.let { if (it.all(String::isEmpty)) emptyList() else it }
        private fun asItems(words: String) = words.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            .map { if (ITEM.containsMatchIn(it) || EMBED.matches(it)) it else "- [ ] " + it.trim().replace(Regex("^[-*] +"), "") }

        /** The notes [words] most likely belong in come first: those whose whole title is said in them. The rest keep their order. */
        fun likelyFirst(notes: List<KeepNote>, words: String): List<KeepNote> {
            fun parts(s: String) = Regex("[\\p{L}\\p{N}]{3,}").findAll(s.lowercase()).map { it.value.removeSuffix("s") }.toSet()
            val said = parts(words)
            return notes.sortedByDescending { n -> parts(n.name).let { it.isNotEmpty() && said.containsAll(it) } }
        }

        /** Satchel's order: pinned, then the order you dragged them into, then the rest by title. */
        val ORDER: Comparator<KeepNote> = compareByDescending<KeepNote> { it.card.pinned }
            .thenBy { it.card.rank.isEmpty() }
            .thenComparator { a, b -> RankFormat.compare(a.card.rank, b.card.rank) }
            .thenByDescending { it.card.title }

        /** The new ranks after dropping [rel] at [index] in [shown]. Only notes whose place really changed are written. */
        fun moved(shown: List<KeepNote>, rel: String, index: Int): Map<String, String> {
            val note = shown.firstOrNull { it.rel == rel } ?: return emptyMap()
            val group = shown.filter { it.card.pinned == note.card.pinned && it.rel != rel }.toMutableList()
            val before = shown.filter { it.rel != rel }.take(index).count { it.card.pinned == note.card.pinned }
            group.add(before.coerceIn(0, group.size), note)
            val out = LinkedHashMap<String, String>()
            var prev: String? = null
            group.forEachIndexed { i, n ->
                val r = n.card.rank
                if (n.rel != rel && r.isNotEmpty() && (prev == null || RankFormat.compare(r, prev!!) > 0)) { prev = r; return@forEachIndexed }
                val next = group.drop(i + 1).map { it.card.rank }.firstOrNull { it.isNotEmpty() && (prev == null || RankFormat.compare(it, prev!!) > 0) }
                prev = RankFormat.rankBetween(prev, next).also { out[n.rel] = it }
            }
            return out
        }
    }
}
