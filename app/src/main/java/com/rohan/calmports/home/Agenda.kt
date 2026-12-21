package com.rohan.calmports.home

import com.rohan.calmports.kula.TodoFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** A calendar event as the phone's calendar provider reports it. */
data class CalEvent(val title: String, val startMs: Long, val endMs: Long, val allDay: Boolean, val calendar: String)

enum class Kind { Event, Todo }

/** One line on the home screen. [time] is empty for all-day events and undated times. */
data class AgendaItem(
    val day: String,
    val time: String,
    val title: String,
    val kind: Kind,
    val source: String = "",
    val hasCalendarLink: Boolean = false,
    val sourceRel: String = "",
    val rawTaskText: String = "",
)

data class AgendaGroup(val label: String, val items: List<AgendaItem>)

/** Merges calendar events (all your calendars, read only) with Kula to-dos that have a day. */
object Agenda {
    const val HORIZON_DAYS = 6
    private val AT = Regex("""\[at::\s*(\d{1,2}:\d{2})\s*]""")
    private val CAL = Regex("""\[cal::\s*[^\]]*]""")

    fun fromEvents(events: List<CalEvent>, today: LocalDate, zone: ZoneId): List<AgendaItem> {
        val last = today.plusDays(HORIZON_DAYS.toLong())
        val out = mutableListOf<AgendaItem>()
        for (e in events) {
            if (e.allDay) {
                // All-day events are stored as UTC midnights, end exclusive.
                val first = Instant.ofEpochMilli(e.startMs).atZone(ZoneOffset.UTC).toLocalDate()
                val after = Instant.ofEpochMilli(e.endMs).atZone(ZoneOffset.UTC).toLocalDate()
                var d = maxOf(first, today)
                val end = if (after.isAfter(first)) after.minusDays(1) else first
                while (!d.isAfter(minOf(end, last))) {
                    out += AgendaItem(d.toString(), "", e.title, Kind.Event, e.calendar)
                    d = d.plusDays(1)
                }
            } else {
                val start = Instant.ofEpochMilli(e.startMs).atZone(zone)
                val day = maxOf(start.toLocalDate(), today)
                if (day.isAfter(last)) continue
                val time = if (start.toLocalDate() < today) "" else "%02d:%02d".format(start.hour, start.minute)
                out += AgendaItem(day.toString(), time, e.title, Kind.Event, e.calendar)
            }
        }
        return out
    }

    /** Open to-dos with a day, overdue up to the horizon. Undated to-dos stay in Kula. */
    fun fromTodoNotes(noteTexts: List<String>, today: LocalDate): List<AgendaItem> =
        fromTodoNotesWithSource(noteTexts.map { "" to it }, today)

    /** Like [fromTodoNotes], keeping each note's relative path and raw task line text for editing. */
    fun fromTodoNotesWithSource(notes: List<Pair<String, String>>, today: LocalDate): List<AgendaItem> {
        val todayStr = TodoFormat.today(today)
        val last = TodoFormat.addDays(todayStr, HORIZON_DAYS)
        val out = mutableListOf<AgendaItem>()
        for ((rel, text) in notes) {
            for (t in TodoFormat.listTasks(text)) {
                if (t.done) continue
                val parsed = TodoFormat.parseTaskText(t.text)
                if (parsed.due.isEmpty() || parsed.due > last) continue
                val at = AT.find(t.text)?.groupValues?.get(1)?.let { pad(it) }.orEmpty()
                val title = parsed.title.replace(AT, "").replace(CAL, "").replace(Regex("""\s{2,}"""), " ").trim()
                if (title.isEmpty()) continue
                out += AgendaItem(
                    day = parsed.due,
                    time = at,
                    title = title,
                    kind = Kind.Todo,
                    hasCalendarLink = CAL.containsMatchIn(t.text),
                    sourceRel = rel,
                    rawTaskText = t.text,
                )
            }
        }
        return out
    }

    fun merge(items: List<AgendaItem>, today: LocalDate): List<AgendaGroup> {
        val todayStr = TodoFormat.today(today)
        // Kula writes dated to-dos to its own calendar too; show that one only once.
        val eventKeys = items.filter { it.kind == Kind.Event }.map { it.day to it.title.lowercase() }.toSet()
        val kept = items.filter { !(it.kind == Kind.Todo && it.hasCalendarLink && (it.day to it.title.lowercase()) in eventKeys) }
        val overdue = kept.filter { it.kind == Kind.Todo && it.day < todayStr }.sortedBy { it.day }
        val groups = mutableListOf<AgendaGroup>()
        if (overdue.isNotEmpty()) groups += AgendaGroup("Overdue", overdue)
        kept.filter { it.day >= todayStr }
            .groupBy { it.day }
            .toSortedMap()
            .forEach { (day, list) ->
                groups += AgendaGroup(TodoFormat.dayLabel(day, todayStr), list.sortedWith(compareBy({ rank(it) }, { it.time }, { it.title })))
            }
        return groups
    }

    private fun rank(i: AgendaItem): Int = when {
        i.kind == Kind.Event && i.time.isEmpty() -> 0
        i.time.isNotEmpty() -> 1
        else -> 2
    }

    private fun pad(t: String): String {
        val (h, m) = t.split(':')
        return "%02d:%s".format(h.toInt(), m)
    }
}
