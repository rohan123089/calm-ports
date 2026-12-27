package com.rohan.calmports.days

import com.rohan.calmports.home.Agenda
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.Kind
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Something today could be for. */
data class Option(val key: String, val title: String, val line: String, val weight: Int)

/**
 * Works out what today is probably for, from the calendar and dated to-dos. It only knows what is written
 * down, so it asks instead of telling, and it never says the coast is clear when it couldn't look.
 */
object Guesser {
    const val REST = "rest"
    /** At or above this it is close enough to offer again after a "Not now". */
    private const val PRESSING = 75
    private const val REST_WEIGHT = 68
    private const val STALE_DAYS = 14
    private const val SOON_MS = 30 * 60_000L
    private const val LONG_MS = 8 * 3_600_000L

    private val EXAM = Regex("""\b(exams?|midterms?|finals|osce|comlex|usmle|nbme|comat)\b""", RegexOption.IGNORE_CASE)
    private val QUIZ = Regex("""\bquiz(zes)?\b""", RegexOption.IGNORE_CASE)
    private val NOT_IT = Regex("""\b(eye|dental|vision|review|results?|scores?|registration|register|fees?|sign[- ]?ups?|canceled|cancelled|no (exam|quiz|midterm)s?)\b""", RegexOption.IGNORE_CASE)

    fun isExam(title: String) = EXAM.containsMatchIn(title) && !NOT_IT.containsMatchIn(title)
    fun isQuiz(title: String) = QUIZ.containsMatchIn(title) && !isExam(title) && !NOT_IT.containsMatchIn(title)

    /** Real things with a start and an end. Whole days, trips and markers don't fill your time. */
    private fun fills(i: AgendaItem) = i.kind == Kind.Event && !i.allDay && i.endMs > i.startMs && i.endMs - i.startMs <= LONG_MS

    fun busy(items: List<AgendaItem>, nowMs: Long) = items.any { fills(it) && it.startMs <= nowMs + SOON_MS && it.endMs > nowMs }

    /** "Free until 15:00", or nothing if the rest of the day is open. */
    fun freeUntil(items: List<AgendaItem>, now: LocalDateTime, zone: ZoneId): String {
        val nowMs = now.atZone(zone).toInstant().toEpochMilli()
        val today = now.toLocalDate().toString()
        return items.filter { fills(it) && it.day == today && it.startMs > nowMs }.minByOrNull { it.startMs }?.let { "Free until ${it.time}" }.orEmpty()
    }

    /**
     * Best first. [skipped] are ones turned down in the last couple of days. [sawAll] is false when the
     * calendar or to-dos couldn't be read, and then rest is not offered.
     */
    fun options(items: List<AgendaItem>, now: LocalDateTime, zone: ZoneId, skipped: Set<String> = emptySet(), sawAll: Boolean = true): List<Option> {
        val today = now.toLocalDate()
        val nowMs = now.atZone(zone).toInstant().toEpochMilli()
        fun away(i: AgendaItem) = ChronoUnit.DAYS.between(today, LocalDate.parse(i.day)).toInt()
        fun key(kind: String, i: AgendaItem) = "$kind|${i.title.trim().lowercase()}|${i.day}"
        val tests = items
            .filter { it.kind == Kind.Event && (isExam(it.title) || isQuiz(it.title)) && (it.allDay || it.startMs > nowMs) && away(it) >= 0 }
            .sortedBy { it.day }.distinctBy { it.title.trim().lowercase() }
        val todos = items.filter { it.kind == Kind.Todo && it.day.isNotEmpty() }
        val out = ArrayList<Option>()
        for (t in tests) {
            val d = away(t)
            val quiz = isQuiz(t.title)
            if (quiz && d > 3) continue
            val weight = when {
                quiz -> if (d <= 1) 92 - d else 55
                d <= 3 -> 100 - d
                d <= 7 -> 70 - d
                else -> 40 - d
            }
            val title = t.title.trim()
            val line = when (d) {
                0 -> "$title is today" + (if (t.time.isEmpty()) "" else " at ${t.time}") + ". One last look?"
                1 -> "$title is tomorrow. Work on it?"
                else -> "$title is in $d days. Work on it?"
            }
            out.add(Option(key("test", t), title, line, weight))
        }
        for (t in todos) {
            val d = away(t)
            // Overdue for more than two weeks is probably not happening, so it isn't brought up.
            if (d > 3 || d < -STALE_DAYS) continue
            val weight = when {
                d == 0 -> 90
                d == 1 -> 75
                d > 1 -> 50
                d >= -3 -> 80
                else -> 60
            }
            val line = when {
                d == 0 -> "${t.title} is due today. Start there?"
                d == 1 -> "${t.title} is due tomorrow. Start on it?"
                d > 1 -> "${t.title} is due in $d days. Start on it?"
                d == -1 -> "${t.title} was due yesterday. Do it now?"
                else -> "${t.title} was due ${-d} days ago. Do it now?"
            }
            out.add(Option(key("todo", t), t.title, line, weight))
        }
        val evening = now.hour >= 18
        if (sawAll && out.none { it.weight >= PRESSING } && (evening || out.isEmpty())) {
            val next = (tests + todos.filter { away(it) > 0 }).minByOrNull { it.day }
            val start = when {
                todos.any { away(it) < 0 } -> "Nothing is due today."
                next == null -> "Nothing is due in the next two weeks."
                else -> "Nothing is due until ${Agenda.dayWords(next.day, today.toString()).let { if (it == "Tomorrow" || it == "Today") it.lowercase() else it }}."
            }
            out.add(Option(REST, "Rest", "$start " + if (evening) "Take the evening off?" else "Take it easy today?", REST_WEIGHT))
        }
        return out.map { if (it.key in skipped && it.weight < PRESSING) it.copy(weight = it.weight - 100) else it }
            .sortedByDescending { it.weight }
    }
}
