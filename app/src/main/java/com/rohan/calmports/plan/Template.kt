package com.rohan.calmports.plan

import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.Kind
import java.time.LocalDate
import java.time.LocalDateTime

/** What happens to the words when a template is saved. */
enum class Keep(val label: String, val detail: String) {
    Home("Show on Home the next day", "One line at a time, with Done"),
    Todo("Add each line to To-do", "In Kula, like any other to-do"),
    Note("Save as a note", "In Keep"),
}

/** A few named lines to fill in. An event in your calendar with the same name opens it from Home. */
data class Template(val id: Long, val name: String, val lines: List<String>, val keep: Keep = Keep.Home)

/** One line of a day. [rel] and [raw] point at the Kula to-do it was picked from, if it was. */
data class Step(val label: String, val text: String, val state: StepState = StepState.Open, val rel: String = "", val raw: String = "")

enum class StepState { Open, Done, Skipped }

data class DayPlan(val date: String, val steps: List<Step>) {
    /** The only line Home shows. */
    val current: Int get() = steps.indexOfFirst { it.state == StepState.Open }
    val left: List<Step> get() = steps.filter { it.state != StepState.Done }
    fun mark(at: Int, state: StepState) = copy(steps = steps.mapIndexed { i, s -> if (i == at) s.copy(state = state) else s })
}

/** Something to tap instead of typing a line. */
data class Choice(val text: String, val rel: String = "", val raw: String = "")

/** Plain rules, on the phone, no AI involved. */
object Templates {
    const val MOST_LINES = 6
    /** Up later than midnight still counts as the evening before. */
    private const val NIGHT_ENDS = 4
    private const val EARLY_MS = 60 * 60_000L

    fun same(a: String, b: String) = plain(a).isNotEmpty() && plain(a) == plain(b)
    private fun plain(s: String) = s.trim().lowercase().replace(Regex("""\s+"""), " ")

    /** The template an event opens, if its name matches one. */
    fun forEvent(item: AgendaItem, all: List<Template>): Template? =
        if (item.kind != Kind.Event) null else all.firstOrNull { same(it.name, item.title) }

    /** The day being planned: tomorrow, or the day that has just begun when it is past midnight. */
    fun dayFor(now: LocalDateTime): LocalDate = if (now.hour < NIGHT_ENDS) now.toLocalDate() else now.toLocalDate().plusDays(1)

    fun night(now: LocalDateTime) = now.hour < NIGHT_ENDS

    /** What is wrong with a template, or nothing. */
    fun problem(t: Template, others: List<Template>): String = when {
        t.name.isBlank() -> "Give it a name."
        t.lines.isEmpty() -> "Add at least one line."
        t.lines.map(::plain).distinct().size != t.lines.size -> "Two lines have the same name."
        others.any { it.id != t.id && same(it.name, t.name) } -> "You already have one with that name."
        else -> ""
    }

    private fun named(line: String) = Regex("""(?<![\p{L}\p{N}])""" + Regex.escape(line.trim()) + """(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
    private val opening = Regex("""^(?:(?:ok|okay|so|um|uh|and|for|tomorrow|tonight|today|i want to|i will|i'll)\b[\s,]*)+$""", RegexOption.IGNORE_CASE)

    private fun tidy(s: String): String {
        var t = s.trim().trim(',', ';', ':', '.', '-', ' ')
        t = t.replace(Regex("""^(?:is|i'll|i will|i want to)\s+""", RegexOption.IGNORE_CASE), "")
        // "First edema, and then questions": the "and" belongs to neither line.
        t = t.replace(Regex("""[\s,]+(?:and|and then)$""", RegexOption.IGNORE_CASE), "").trim().trim(',', ' ')
        return t.replaceFirstChar { it.uppercase() }
    }

    /**
     * Puts spoken words into [lines] by listening for their names, in any order. Words with no name go into
     * the first empty line. Nothing said is dropped, and lines not mentioned stay as they were in [had].
     */
    fun fill(spoken: String, lines: List<String>, had: List<String> = List(lines.size) { "" }): List<String> {
        val said = spoken.replace(Regex("""\s+"""), " ").trim()
        val out = lines.indices.map { had.getOrElse(it) { "" } }.toMutableList()
        if (said.isEmpty()) return out
        val hits = lines.indices.mapNotNull { i -> named(lines[i]).find(said)?.let { i to it.range } }.sortedBy { it.second.first }
            // "Then" inside "And then what": the longer name wins where two overlap.
            .fold(emptyList<Pair<Int, IntRange>>()) { kept, h ->
                val last = kept.lastOrNull()
                when {
                    last == null || h.second.first > last.second.last -> kept + h
                    h.second.last > last.second.last -> kept.dropLast(1) + h
                    else -> kept
                }
            }
        if (hits.isEmpty()) {
            val at = out.indexOfFirst { it.isBlank() }.takeIf { it >= 0 } ?: out.lastIndex
            out[at] = if (out[at].isBlank()) tidy(said) else out[at].trim() + ", " + said
            return out
        }
        val before = said.substring(0, hits[0].second.first).trim()
        hits.forEachIndexed { n, (line, range) ->
            val end = hits.getOrNull(n + 1)?.second?.first ?: said.length
            val words = tidy(said.substring(range.last + 1, end))
            val lead = if (n == 0 && before.isNotEmpty() && !opening.matches(before)) tidy(before) else ""
            val all = listOf(lead, words).filter { it.isNotEmpty() }.joinToString(", ")
            if (all.isNotEmpty()) out[line] = all
        }
        return out
    }

    /** "Plan tomorrow, first edema": the template that was named, and the rest of the words. */
    fun spoken(words: String, all: List<Template>): Pair<Template, String>? {
        val said = words.trim()
        return all.sortedByDescending { it.name.length }.firstNotNullOfOrNull { t ->
            val m = named(t.name).find(said)?.takeIf { it.range.first == 0 } ?: return@firstNotNullOfOrNull null
            t to said.substring(m.range.last + 1).trim(' ', ',', '.', ':', '\n')
        }
    }

    /** To-dos to pick from: what today's plan didn't get to, then due soon, then without a day (newest first), then the rest. */
    fun choices(left: List<Step>, dated: List<AgendaItem>, undated: List<AgendaItem>, day: LocalDate): List<Choice> {
        fun of(i: AgendaItem) = Choice(i.title, i.sourceRel, i.rawTaskText)
        val soon = day.plusDays(2).toString()
        val (near, far) = dated.sortedBy { it.day }.partition { it.day <= soon }
        return (left.map { Choice(it.text, it.rel, it.raw) } + near.map(::of) + undated.reversed().map(::of) + far.map(::of))
            .filter { it.text.isNotBlank() }.distinctBy { plain(it.text) }
    }

    /**
     * Everything coming up, with a template's event brought to the top from an hour before it starts, so whole-day events can't
     * bury it. It stays until it is filled in or the night is over, and goes once tomorrow is [planned].
     */
    fun onHome(items: List<Pair<String, AgendaItem>>, all: List<Template>, nowMs: Long, planned: Boolean): List<Pair<String, AgendaItem>> {
        if (all.isEmpty()) return items
        val open = ArrayList<Pair<String, AgendaItem>>()
        val rest = ArrayList<Pair<String, AgendaItem>>()
        for (line in items) {
            val t = forEvent(line.second, all)
            val i = line.second
            val today = line.first == "Today"
            val over = i.endMs <= nowMs && !i.allDay
            when {
                t == null -> rest += line
                t.keep == Keep.Home && planned && today -> Unit
                today && !i.allDay && i.startMs - EARLY_MS <= nowMs && (t.keep == Keep.Home || !over) -> open += line
                today && over -> Unit
                else -> rest += line
            }
        }
        return open + rest
    }

    /** The first line of each name: what a form with those names shows of a plan that is already there. */
    fun shown(had: List<Step>): Map<String, Step> = had.asReversed().associateBy { plain(it.label) }
    fun shownFor(line: String, had: Map<String, Step>): Step? = had[plain(line)]

    /**
     * The plan after a form with [lines] was filled in. Lines the form had no room for stay, such as a second Later from the laptop,
     * and what was ticked or skipped stays so while its words are the same.
     */
    fun refill(filled: List<Step>, lines: List<String>, had: List<Step>): List<Step> {
        val first = shown(had)
        val asked = lines.mapNotNull { shownFor(it, first) }
        val rest = had.filter { h -> asked.none { it === h } && filled.none { plain(it.text) == plain(h.text) } }
        return filled.map { f -> had.firstOrNull { it.text == f.text }?.let { f.copy(state = it.state) } ?: f } + rest
    }

    /** The words of a filled-in template as one note. */
    fun note(t: Template, values: List<String>): String =
        t.name + "\n\n" + t.lines.zip(values).filter { it.second.isNotBlank() }.joinToString("\n\n") { (l, v) -> "$l: ${v.trim()}" }

    // ---- kept as plain lines, so one bad line never loses the rest ----

    fun encode(all: List<Template>): String = all.joinToString("\n") { t -> (listOf("${t.id}", t.keep.name, t.name) + t.lines).joinToString("\t", transform = ::escape) }

    fun decode(text: String): List<Template> = text.split('\n').mapNotNull { line ->
        val p = line.split('\t').map(::unescape)
        runCatching { Template(p[0].toLong(), p[2], p.drop(3), Keep.valueOf(p[1])) }.getOrNull()?.takeIf { it.lines.isNotEmpty() }
    }

    fun encodePlan(p: DayPlan): String = p.steps.joinToString("\n") { s -> listOf(s.state.name, s.label, s.text, s.rel, s.raw).joinToString("\t", transform = ::escape) }

    fun decodePlan(date: String, text: String): DayPlan = DayPlan(
        date,
        text.split('\n').mapNotNull { line ->
            val p = line.split('\t').map(::unescape)
            runCatching { Step(p[1], p[2], StepState.valueOf(p[0]), p[3], p[4]) }.getOrNull()
        },
    )

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "").replace("\n", "\\n")

    private fun unescape(s: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i++]
            if (c != '\\' || i == s.length) { out.append(c); continue }
            out.append(when (val n = s[i++]) { 't' -> '\t'; 'n' -> '\n'; else -> n })
        }
        return out.toString()
    }

    // ---- taking back a to-do ----

    /** Removes the newest line equal to [line]. Null if it isn't there any more. */
    fun without(note: String, line: String): String? {
        val lines = note.replace("\r\n", "\n").split('\n').toMutableList()
        val at = lines.indexOfLast { it.trimEnd() == line.trimEnd() }
        if (at < 0) return null
        lines.removeAt(at)
        return lines.joinToString("\n")
    }

    /** Opens a to-do again that was ticked as [ticked] and used to say [raw]. Null unless exactly one matches. */
    fun reopened(note: String, ticked: String, raw: String): String? {
        val lines = note.replace("\r\n", "\n").split('\n').toMutableList()
        val hit = Regex("""^(\s*)- \[[xX]] (.*)$""")
        val at = lines.indices.filter { hit.matchEntire(lines[it])?.groupValues?.get(2)?.trim() == ticked.trim() }.singleOrNull() ?: return null
        lines[at] = "${hit.matchEntire(lines[at])!!.groupValues[1]}- [ ] $raw"
        return lines.joinToString("\n")
    }

    /** The note without one to-do and whatever is indented under it. [raw] is its text, ticked or not. */
    fun withoutTask(note: String, raw: String): String? {
        val lines = note.replace("\r\n", "\n").split('\n').toMutableList()
        val at = lines.indexOfLast { Regex("^\\s*- \\[[ xX]] (.*)$").matchEntire(it)?.groupValues?.get(1)?.trim() == raw.trim() }
        if (at < 0) return null
        fun depth(s: String) = s.length - s.trimStart().length
        val deep = depth(lines.removeAt(at))
        while (at < lines.size && lines[at].isNotBlank() && depth(lines[at]) > deep) lines.removeAt(at)
        return lines.joinToString("\n")
    }

    /** The opposite of [reopened], keeping the day it was first ticked. */
    fun tickedAgain(note: String, raw: String, ticked: String): String? {
        val lines = note.replace("\r\n", "\n").split('\n').toMutableList()
        val at = lines.indices.filter { lines[it].trim() == "- [ ] ${raw.trim()}" }.singleOrNull() ?: return null
        lines[at] = lines[at].substringBefore("- [ ]") + "- [x] $ticked"
        return lines.joinToString("\n")
    }
}
