package com.rohan.calmports.keep

import com.rohan.calmports.read.LinkGroup
import com.rohan.calmports.read.Links

/**
 * Which labels fit some words. It goes by your own notes first: words that keep turning up under a label point to it. Until there
 * are enough of those, a few everyday labels are offered when the words are plainly about them. Plain rules, on the phone, no AI
 * involved, and it only ever suggests.
 */
class LabelSense(notes: List<KeepNote>) {
    private class Read(val rel: String, val words: Set<String>, val labels: Set<String>)
    private val live = notes.filter { !it.card.trashed }
    private val read = live.map { n -> Read(n.rel, stems(n.card.body), n.card.labels.mapTo(HashSet(), ::key)) }

    /** The labels you use, most used first, each as you mostly write it. */
    val known: List<String> = live.flatMap { it.card.labels }.filter { it !in Links.marks }.groupBy(::key).values
        .sortedByDescending { it.size }.map { same -> same.groupingBy { it }.eachCount().maxBy { it.value }.key }

    /** [have] is already on the note; [self] is the note itself, which must not vote for its own label. */
    fun suggest(words: String, have: List<String> = emptyList(), self: String = "", most: Int = 3): List<String> {
        val said = stems(words)
        if (said.isEmpty()) return emptyList()
        val others = read.filter { it.rel != self }
        val score = LinkedHashMap<String, Double>()
        for (label in known) {
            val k = key(label)
            // The label's own name was said.
            if (stems(label).let { it.isNotEmpty() && said.containsAll(it) }) score[label] = 10.0
            var hits = 0
            var sum = 0.0
            for (w in said) {
                val with = others.count { w in it.words && k in it.labels }
                val all = others.count { w in it.words }
                // A word that is everywhere says nothing.
                if (with > 0 && with >= all * SHARE) { hits += with; sum += with.toDouble() / all }
            }
            // One shared word in one note is chance.
            if (hits >= 2) score[label] = (score[label] ?: 0.0) + sum
        }
        for (name in everyday(words)) {
            val mine = known.firstOrNull { key(it) == key(name) }
            score[mine ?: name] = (score[mine ?: name] ?: 0.0) + if (mine != null) 2.0 else 0.5
        }
        val on = have.mapTo(HashSet(), ::key)
        return score.entries.filter { key(it.key) !in on }.sortedByDescending { it.value }.take(most).map { it.key }
    }

    /** A label as you already write it, or tidied up when it is new. */
    fun spelled(label: String): String {
        val clean = label.replace(Regex("[,\\[\\]\"#]"), " ").replace('_', ' ').replace(Regex("\\s+"), " ").trim()
        return known.firstOrNull { key(it) == key(clean) } ?: clean.replaceFirstChar { it.uppercase() }
    }

    companion object {
        private const val SHARE = 0.6
        private val I = RegexOption.IGNORE_CASE
        private val COMMON = ("the and for with that this from have has had was were are you your they them their will would could should can not but about into " +
            "out then than when what where who how why all any some one two get got make need want just like also more new note notes list add put today tomorrow").split(' ').toSet()
        private val EVERYDAY = listOf(
            "Shopping" to Regex("\\b(?:buy|groceries|grocery|shop|shopping|costco|walmart|pick up (?:some|more))\\b", I),
            "Clinic" to Regex("\\b(?:clinic|patients?|preceptor|attending|rounds)\\b", I),
            "Ideas" to Regex("\\b(?:ideas?|what if|brainstorm|could build|app (?:for|that|to|where))\\b", I),
            "Travel" to Regex("\\b(?:flights?|hotel|airbnb|itinerary|packing|passport|layover|boarding)\\b", I),
            "Money" to Regex("\\b(?:rent|bills?|refund|invoice|budget|reimburse\\w*|venmo)\\b", I),
        )
        private val TAG = Regex("(?<![\\w&/#])#(\\p{L}[\\p{L}\\p{N}_-]{1,30})(?![\\w#])")

        private fun everyday(words: String): List<String> =
            EVERYDAY.filter { it.second.containsMatchIn(words) }.map { it.first } + listOfNotNull(Links.guess(words)?.takeIf { it != LinkGroup.Liked }?.label)

        private fun stem(w: String) = if (w.length > 4 && w.endsWith("ies")) w.dropLast(3) + "y" else if (w.length > 3 && !w.endsWith("ss")) w.removeSuffix("s") else w
        private fun stems(s: String) = Regex("[\\p{L}\\p{N}]{3,}").findAll(s.lowercase()).map { it.value }.filter { it !in COMMON && !it.all(Char::isDigit) }.map(::stem).toSet()
        fun key(label: String) = label.lowercase().split(' ', '_', '-').filter { it.isNotEmpty() }.joinToString(" ") { stem(it) }

        /**
         * The labels typed as #words, and the text without them. One at the start or end goes; one inside a sentence only loses
         * its sign, so the sentence still reads.
         */
        fun tagged(text: String): Pair<String, List<String>> {
            val tags = TAG.findAll(text).map { it.groupValues[1] }.distinctBy(::key).toList()
            if (tags.isEmpty()) return text to emptyList()
            val ends = "(?:#\\p{L}[\\p{L}\\p{N}_-]{1,30}(?![\\w#])[\\s,]*)+"
            val rest = text.trim().replace(Regex("(?<![\\w&/#])$ends$"), "").replace(Regex("^$ends"), "").trim()
            return TAG.replace(rest) { it.groupValues[1] }.ifEmpty { TAG.replace(text.trim()) { it.groupValues[1] } } to tags
        }
    }
}
