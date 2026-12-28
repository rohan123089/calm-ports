package com.rohan.calmports.keep

import com.rohan.calmports.kula.KeepFormat
import com.rohan.calmports.kula.RankFormat

/** One note in Keep, exactly as its file says. */
class KeepNote(val rel: String, val text: String) {
    val card = KeepFormat.parseCard(text)
    val items = KeepFormat.checklistPreview(text)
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
    val isList: Boolean get() = card.kind == "list" || items.isNotEmpty()
    /** Words in a list note that are not items. */
    val aside: String get() = rest.lines().filterNot { ITEM.containsMatchIn(it) }.joinToString("\n").trim()
    val links: List<String> get() = (listOfNotNull(card.props["url"]?.takeIf { it.startsWith("http") }) + KeepFormat.urlsIn(card.body)).distinct()
    val remind: String get() = card.props["remind"].orEmpty()

    fun has(query: String): Boolean = query.isBlank() || (card.body + " " + card.labels.joinToString(" ")).contains(query.trim(), ignoreCase = true)

    companion object {
        private val ITEM = Regex("^\\s*[-*] \\[[ xX]] ")
        private val EMBED = Regex("^\\s*!\\[\\[[^\\]]+]]\\s*$")

        /** The note's words changed. Photos and files the editor does not show as text are kept. */
        fun written(text: String, title: String, rest: String): String {
            val body = KeepFormat.composeBody(title, rest)
            return KeepFormat.withMarkdownBody(text, KeepFormat.withEmbedsKept(KeepFormat.parseCard(text).body, body))
        }

        fun withItem(note: KeepNote, item: String): String =
            if (item.isBlank()) note.text else written(note.text, note.title, (note.rest + "\n- [ ] " + item.trim()).trim())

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
