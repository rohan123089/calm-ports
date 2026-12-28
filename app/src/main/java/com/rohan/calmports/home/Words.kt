package com.rohan.calmports.home

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalTime

/** What finishes your words, kept on the phone and nowhere else. Built from what you save here and what is already in your lists. */
object LearnedWords {
    private const val PREFS = "calm_words"
    private const val KEY = "phrases"
    private const val ON = "on"
    private const val MAX = 500

    var words by mutableStateOf(Words.EMPTY)
        private set
    var on by mutableStateOf(true)
        private set
    var count by mutableStateOf(0)
        private set

    @OptIn(ExperimentalCoroutinesApi::class)
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    // Only touched on [work], one thing at a time.
    private var learned: List<Remembered>? = null
    private var seeds: List<Pair<String, Double>> = emptyList()

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun known(ctx: Context) = learned ?: SearchMemory.deserialize(prefs(ctx).getString(KEY, null)).also { learned = it }

    fun start(ctx: Context) {
        on = prefs(ctx).getBoolean(ON, true)
        work.launch { if (learned == null) build(ctx) }
    }

    /** Words from your to-dos, calendar and past searches. Not kept: they are read again each time. */
    fun seed(ctx: Context, texts: List<Pair<String, Double>>) {
        work.launch { if (texts != seeds) { seeds = texts; build(ctx) } }
    }

    fun learn(ctx: Context, vararg texts: String) {
        if (!on) return
        work.launch {
            var all = known(ctx)
            val now = System.currentTimeMillis()
            for (s in texts.flatMap(Words::sentences)) all = SearchMemory.record(all, s.lowercase(), s, "", now, LocalTime.now().hour, MAX)
            if (all === learned) return@launch
            learned = all
            prefs(ctx).edit().putString(KEY, SearchMemory.serialize(all)).apply()
            build(ctx)
        }
    }

    fun switch(ctx: Context, to: Boolean) {
        on = to
        prefs(ctx).edit().putBoolean(ON, to).apply()
    }

    fun forget(ctx: Context) {
        work.launch {
            learned = emptyList()
            prefs(ctx).edit().remove(KEY).apply()
            build(ctx)
        }
    }

    private fun build(ctx: Context) {
        val mine = known(ctx)
        val now = System.currentTimeMillis()
        // Old habits count for less, but one thing said once is never quite forgotten.
        words = Words.of(mine.map { it.label to 0.5 + SearchMemory.weight(it, now) } + seeds)
        count = mine.size
    }
}

/**
 * Guesses how a line goes on from lines written before: the whole line if it has been written like this before, otherwise the
 * next few words as long as one is clearly likelier than the rest. When unsure it says nothing. Pure and tested without a phone.
 */
class Words private constructor(
    private val phrases: List<Phrase>,
    private val next: Map<String, Map<String, Double>>,
    private val vocabulary: Map<String, Double>,
    private val shown: Map<String, String>,
) {
    private class Phrase(val text: String, val lower: String, val weight: Double)
    private class Pick(val word: String, val weight: Double, val share: Double)

    /** The letters that would follow [text], or "" when nothing is likely enough. */
    fun rest(text: String): String {
        val line = text.substring(BREAK.findAll(text).lastOrNull()?.range?.last?.plus(1) ?: 0).trimStart()
        if (line.length < 2 || line.endsWith("  ")) return ""
        val low = line.lowercase()

        val same = phrases.filter { it.text.length > line.length && it.lower.startsWith(low) }
        same.maxByOrNull { it.weight }?.let { top ->
            val clear = top.weight / same.sumOf { it.weight } >= HALF
            // A whole line needs a whole word to go on, or to be something said again and again.
            if (clear && (' ' in line || line.length >= 3 && top.weight >= OFTEN)) return top.text.drop(line.length)
        }

        val typed = low.split(' ')
        val partial = typed.last()
        val before = typed.dropLast(1).map(::key)
        if (partial.isEmpty()) return follow(before)
        if (key(partial) != partial) return ""
        if (partial.length >= 3 && partial in vocabulary) return follow(before + partial).let { if (it.isEmpty()) "" else " $it" }
        val word = pick(next[before.takeLast(2).joinToString(" ")].takeIf { before.size >= 2 }, partial)?.takeIf { it.share >= HALF && it.weight >= 1 }
            ?: pick(next[before.lastOrNull().orEmpty()].takeIf { before.isNotEmpty() }, partial)?.takeIf { it.share >= HALF && it.weight >= 1 }
            ?: pick(vocabulary, partial)?.takeIf { partial.length >= 3 && it.share >= HALF && it.word.length >= partial.length + 2 }
            ?: return ""
        return show(word.word).drop(partial.length) + onward(before + word.word)
    }

    /** The next word after [before], and any that surely follow it. */
    private fun follow(before: List<String>): String {
        if (before.isEmpty()) return ""
        val one = pick(next[before.takeLast(2).joinToString(" ")].takeIf { before.size >= 2 }, "")?.takeIf { it.share >= HALF && it.weight >= 1 }
            ?: pick(next[before.last()], "")?.takeIf { it.share >= HALF && it.weight >= 2 }
            ?: return ""
        return show(one.word) + onward(before + one.word)
    }

    private fun onward(before: List<String>): String {
        var at = before
        val out = StringBuilder()
        repeat(3) {
            if (at.size < 2) return out.toString()
            val p = pick(next[at.takeLast(2).joinToString(" ")], "")?.takeIf { it.share >= 0.6 && it.weight >= 1.5 } ?: return out.toString()
            out.append(' ').append(show(p.word))
            at = at + p.word
        }
        return out.toString()
    }

    private fun pick(from: Map<String, Double>?, start: String): Pick? {
        val fits = from?.filterKeys { it.length > start.length && it.startsWith(start) }.orEmpty()
        val top = fits.entries.maxWithOrNull(compareBy<Map.Entry<String, Double>> { it.value }.thenByDescending { it.key }) ?: return null
        return Pick(top.key, top.value, top.value / fits.values.sum())
    }

    private fun show(key: String) = shown[key] ?: key

    companion object {
        private const val HALF = 0.5
        private const val OFTEN = 2.0
        private val BREAK = Regex("\\n|(?<!\\b(?:dr|mr|mrs|ms|st|vs))[.!?;]\\s+", RegexOption.IGNORE_CASE)
        /** Never learned: links, addresses, long numbers, and anything about a password. */
        private val PRIVATE = Regex("https?://|www\\.|\\S@\\S|\\d{5,}|\\d[\\d ()-]{6,}\\d|\\b(?:password|passcode|pin|ssn|social security|cvv|login)\\b", RegexOption.IGNORE_CASE)
        private val DAYS = listOf("today", "tonight", "tomorrow", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        private val MARKS = charArrayOf('.', ',', '!', '?', ';', ':', '"', '(', ')')

        private fun key(word: String) = word.lowercase().trim(*MARKS)

        /** The lines of [text] worth learning from. */
        fun sentences(text: String): List<String> = text.split(BREAK)
            .map { it.replace(Regex("\\s+"), " ").trim().trimEnd('.', '!', '?', ',', ';', ' ') }
            .filter { it.length in 2..200 && it.any(Char::isLetter) && !PRIVATE.containsMatchIn(it) }

        fun of(lines: List<Pair<String, Double>>): Words {
            val phrases = LinkedHashMap<String, Phrase>()
            val next = HashMap<String, HashMap<String, Double>>()
            val vocabulary = HashMap<String, Double>()
            val shown = HashMap<String, String>()
            val firstOnly = HashMap<String, String>()
            DAYS.forEach { vocabulary[it.lowercase()] = 1.0; shown[it.lowercase()] = it }
            for ((text, weight) in lines) for (s in sentences(text)) {
                val low = s.lowercase()
                phrases[low] = Phrase(s, low, weight + (phrases[low]?.weight ?: 0.0))
                val words = s.split(' ').map { it.trim(*MARKS) }
                val keys = words.map { it.lowercase() }
                keys.forEachIndexed { i, k ->
                    if (k.isEmpty()) return@forEachIndexed
                    vocabulary.merge(k, weight, Double::plus)
                    // The first word of a line has a capital only for being first.
                    if (i > 0) shown[k] = words[i] else firstOnly[k] = if (words[i].count(Char::isUpperCase) > 1) words[i] else k
                    if (i >= 1) next.getOrPut(keys[i - 1]) { HashMap() }.merge(k, weight, Double::plus)
                    if (i >= 2) next.getOrPut(keys[i - 2] + " " + keys[i - 1]) { HashMap() }.merge(k, weight, Double::plus)
                }
            }
            return Words(phrases.values.toList(), next, vocabulary, firstOnly + shown)
        }

        val EMPTY = of(emptyList())
    }
}
