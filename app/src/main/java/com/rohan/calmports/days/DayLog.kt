package com.rohan.calmports.days

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Answer(val words: String) { None("No answer"), Yes("Yes"), Else("Something else"), NotNow("Not now") }

/** One stretch of time an app was open. */
data class Use(val app: String, val startMs: Long, val endMs: Long)

/** What the calendar said that day. */
data class Plan(val title: String, val startMs: Long, val endMs: Long, val allDay: Boolean)

/** Everything kept about one day. */
data class Day(
    val date: String,
    val uses: List<Use> = emptyList(),
    val plans: List<Plan> = emptyList(),
    /** To-dos ticked that day. */
    val done: List<String> = emptyList(),
    /** What Home suggested, and which exam, to-do or rest it was. */
    val guess: String = "",
    val guessKey: String = "",
    val answer: Answer = Answer.None,
    /** What you said you would do instead. */
    val instead: String = "",
    /** Your own words for what the day went to. */
    val evening: String = "",
    val eveningSkipped: Boolean = false,
) {
    val eveningAsked get() = evening.isNotEmpty() || eveningSkipped
}

/** How a day is written down, added to and read back. Pure, so all of it is tested without a phone. */
object DayLog {
    /** Stands in for money and password apps, whose names are never saved. */
    const val PRIVATE = "private"
    private const val STRETCH_MS = 5 * 60_000L
    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")

    fun encode(d: Day): String = buildString {
        fun line(vararg parts: String) { append(parts.joinToString("\t") { escape(it) }).append('\n') }
        d.uses.forEach { line("use", it.app, "${it.startMs}", "${it.endMs}") }
        d.plans.forEach { line("plan", it.title, "${it.startMs}", "${it.endMs}", if (it.allDay) "1" else "0") }
        d.done.forEach { line("done", it) }
        if (d.guessKey.isNotEmpty()) line("guess", d.guessKey, d.guess)
        if (d.answer != Answer.None) line("answer", d.answer.name)
        if (d.instead.isNotEmpty()) line("instead", d.instead)
        if (d.evening.isNotEmpty()) line("evening", d.evening)
        if (d.eveningSkipped) line("skipped")
    }

    /** A line that can't be read is left out, so one bad line never loses the day. */
    fun decode(date: String, text: String): Day {
        var d = Day(date)
        val uses = ArrayList<Use>()
        val plans = ArrayList<Plan>()
        val done = ArrayList<String>()
        for (raw in text.split('\n')) runCatching {
            val p = raw.split('\t').map(::unescape)
            when (p[0]) {
                "use" -> uses.add(Use(p[1], p[2].toLong(), p[3].toLong()))
                "plan" -> plans.add(Plan(p[1], p[2].toLong(), p[3].toLong(), p[4] == "1"))
                "done" -> done.add(p[1])
                "guess" -> d = d.copy(guessKey = p[1], guess = p[2])
                "answer" -> d = d.copy(answer = Answer.valueOf(p[1]))
                "instead" -> d = d.copy(instead = p[1])
                "evening" -> d = d.copy(evening = p[1])
                "skipped" -> d = d.copy(eveningSkipped = true)
            }
        }
        return d.copy(uses = uses, plans = plans, done = done)
    }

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

    /** What was saved plus what the phone reports now, with nothing counted twice. */
    fun union(old: List<Use>, new: List<Use>): List<Use> =
        (old + new).filter { it.endMs > it.startMs }.groupBy { it.app }.flatMap { (_, list) ->
            val out = ArrayList<Use>()
            for (u in list.sortedBy { it.startMs }) {
                val last = out.lastOrNull()
                if (last != null && u.startMs <= last.endMs) out[out.lastIndex] = last.copy(endMs = maxOf(last.endMs, u.endMs))
                else out.add(u)
            }
            out
        }.sortedWith(compareBy({ it.startMs }, { it.app }))

    /** Only the time after [since], so nothing from before a pause or a delete comes back. */
    fun after(uses: List<Use>, since: Long): List<Use> =
        uses.mapNotNull { u -> if (u.endMs <= since) null else u.copy(startMs = maxOf(u.startMs, since)) }

    /** Time in each app, longest first. */
    fun totals(d: Day): List<Pair<String, Long>> =
        d.uses.groupBy { it.app }.map { (app, l) -> app to l.sumOf { it.endMs - it.startMs } }.sortedByDescending { it.second }

    fun length(ms: Long): String {
        val m = ms / 60_000
        return when {
            m < 1 -> "under 1 min"
            m < 60 -> "$m min"
            m % 60 == 0L -> "${m / 60} h"
            else -> "${m / 60} h ${m % 60} min"
        }
    }

    fun title(date: String): String = LocalDate.parse(date).format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()))

    /** The few lines shown for a day. */
    fun lines(d: Day, label: (String) -> String): List<String> = listOfNotNull(
        d.evening.takeIf { it.isNotEmpty() }?.let { "\u201C$it\u201D" },
        when {
            d.guess.isEmpty() -> null
            d.answer == Answer.Else && d.instead.isNotEmpty() -> "Suggested ${d.guess}. You chose ${d.instead}"
            else -> "Suggested ${d.guess}. ${d.answer.words}"
        },
        totals(d).take(3).takeIf { it.isNotEmpty() }?.joinToString(", ") { (app, ms) -> "${label(app)} ${length(ms)}" }?.let { "Phone ${length(d.uses.sumOf { u -> u.endMs - u.startMs })}. $it" },
        when (d.done.size) { 0 -> null; 1 -> "1 to-do done"; else -> "${d.done.size} to-dos done" },
    )

    /** The log as plain text, to look through or hand to someone. Leaves out stretches under five minutes. */
    fun report(days: List<Day>, zone: ZoneId, label: (String) -> String): String = days.sortedBy { it.date }.joinToString("\n\n") { d ->
        fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(CLOCK)
        buildList {
            add("${d.date} ${title(d.date)}")
            add("Phone: " + length(d.uses.sumOf { it.endMs - it.startMs }))
            val most = totals(d).filter { it.second >= 60_000 }
            if (most.isNotEmpty()) add("Apps: " + most.joinToString(", ") { "${label(it.first)} ${length(it.second)}" })
            d.uses.filter { it.endMs - it.startMs >= STRETCH_MS }.forEach { add("  ${at(it.startMs)} to ${at(it.endMs)} ${label(it.app)}") }
            d.plans.forEach { add("Calendar: " + (if (it.allDay) "all day" else "${at(it.startMs)} to ${at(it.endMs)}") + " ${it.title}") }
            d.done.forEach { add("Done: $it") }
            if (d.guess.isNotEmpty()) add("Suggested: ${d.guess}. Answer: ${d.answer.words}" + if (d.instead.isEmpty()) "" else ", ${d.instead}")
            if (d.evening.isNotEmpty()) add("In your words: ${d.evening}")
        }.joinToString("\n")
    }
}
