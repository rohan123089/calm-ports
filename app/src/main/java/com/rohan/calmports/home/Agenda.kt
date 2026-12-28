package com.rohan.calmports.home

import com.rohan.calmports.kula.TodoFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** A calendar event as the phone's calendar provider reports it. */
data class CalEvent(
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val allDay: Boolean,
    val calendar: String,
    val eventId: Long = 0,
    val location: String = "",
    /** As Google Calendar draws it, opaque. 0 if not known. */
    val color: Int = 0,
)

enum class Kind { Event, Todo }

/** One line on the home screen. [time] is empty for all-day events, undated times and days an event only carries on into. */
data class AgendaItem(
    val day: String,
    val time: String,
    val title: String,
    val kind: Kind,
    val source: String = "",
    val hasCalendarLink: Boolean = false,
    val endTime: String = "",
    val location: String = "",
    /** For events: what the calendar app needs to open this one. */
    val eventId: Long = 0,
    val startMs: Long = 0,
    val endMs: Long = 0,
    /** For to-dos: the note it lives in and its line text, so it can be edited. */
    val sourceRel: String = "",
    val rawTaskText: String = "",
    val color: Int = 0,
    val allDay: Boolean = false,
)

data class AgendaGroup(val label: String, val items: List<AgendaItem>)

/** Merges calendar events (all your calendars, read only) with Kula to-dos that have a day. */
object Agenda {
    /** Days after today that are read: today plus these makes two weeks. */
    const val HORIZON_DAYS = 13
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
                    out += AgendaItem(
                        d.toString(), "", e.title, Kind.Event, e.calendar,
                        location = e.location, eventId = e.eventId, startMs = e.startMs, endMs = e.endMs,
                        color = e.color, allDay = true,
                    )
                    d = d.plusDays(1)
                }
            } else {
                val start = Instant.ofEpochMilli(e.startMs).atZone(zone)
                val end = Instant.ofEpochMilli(maxOf(e.endMs, e.startMs)).atZone(zone)
                // One that ends exactly at midnight belongs to the day before.
                val lastDay = if (e.endMs > e.startMs) end.minusNanos(1).toLocalDate() else start.toLocalDate()
                // Over before today began: the provider can still hand it back, but it isn't today's.
                if (lastDay < today) continue
                var d = maxOf(start.toLocalDate(), today)
                while (!d.isAfter(minOf(lastDay, last))) {
                    out += AgendaItem(
                        d.toString(),
                        if (d == start.toLocalDate()) clock(start) else "",
                        e.title, Kind.Event, e.calendar,
                        endTime = if (d == end.toLocalDate() && e.endMs > e.startMs) clock(end) else "",
                        location = e.location, eventId = e.eventId, startMs = e.startMs, endMs = e.endMs,
                        color = e.color,
                    )
                    d = d.plusDays(1)
                }
            }
        }
        return out
    }

    private fun clock(t: java.time.ZonedDateTime) = "%02d:%02d".format(t.hour, t.minute)

    /** Open to-dos with a day, overdue up to the horizon. Undated to-dos stay in Kula. */
    fun fromTodoNotes(noteTexts: List<String>, today: LocalDate): List<AgendaItem> =
        fromTodoNotesWithSource(noteTexts.map { "" to it }, today)

    /** Removes `[at:: ...]` and `[cal:: ...]` Kula metadata tags from a task title. */
    fun stripMeta(title: String): String =
        title.replace(AT, "").replace(CAL, "").replace(Regex("""\s{2,}"""), " ").trim()

    /** Extracts the padded `HH:MM` from an `[at:: HH:MM]` tag, if present. */
    fun extractAtTime(rawTaskText: String): String =
        AT.find(rawTaskText)?.groupValues?.get(1)?.let { pad(it) }.orEmpty()

    /** Like [fromTodoNotes], keeping each note's relative path and raw task line text for editing. */
    fun fromTodoNotesWithSource(notes: List<Pair<String, String>>, today: LocalDate, days: Int = HORIZON_DAYS): List<AgendaItem> {
        val todayStr = TodoFormat.today(today)
        val last = TodoFormat.addDays(todayStr, days)
        val out = mutableListOf<AgendaItem>()
        for ((rel, text) in notes) {
            for (t in TodoFormat.listTasks(text)) {
                if (t.done) continue
                val parsed = TodoFormat.parseTaskText(t.text)
                if (parsed.due.isEmpty() || parsed.due > last) continue
                val at = extractAtTime(t.text)
                val title = stripMeta(parsed.title)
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

    /** Open to-dos with no day set, in the order they are written. */
    fun undated(notes: List<Pair<String, String>>): List<AgendaItem> = notes.flatMap { (rel, text) ->
        TodoFormat.listTasks(text).filterNot { it.done }.mapNotNull { t ->
            val parsed = TodoFormat.parseTaskText(t.text)
            val title = stripMeta(parsed.title)
            if (parsed.due.isNotEmpty() || title.isEmpty()) null
            else AgendaItem("", extractAtTime(t.text), title, Kind.Todo, sourceRel = rel, rawTaskText = t.text)
        }
    }

    private val TICKED = Regex("""✅\s*(\d{4}-\d{2}-\d{2})""")

    /** Finished to-dos, the last ones first. [AgendaItem.day] is the day it was ticked, empty when the note doesn't say. */
    fun finished(notes: List<Pair<String, String>>): List<AgendaItem> = notes.flatMap { (rel, text) ->
        TodoFormat.listTasks(text).filter { it.done }.mapNotNull { t ->
            val title = stripMeta(TodoFormat.parseTaskText(t.text).title)
            val day = TICKED.find(t.text)?.groupValues?.get(1)?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess }.orEmpty()
            if (title.isEmpty()) null else AgendaItem(day, "", title, Kind.Todo, sourceRel = rel, rawTaskText = t.text)
        }
    }.asReversed().sortedByDescending { it.day }

    fun merge(items: List<AgendaItem>, today: LocalDate): List<AgendaGroup> {
        val todayStr = TodoFormat.today(today)
        // Kula writes dated to-dos to its own calendar too; show that one only once, as the to-do you can tick.
        val mirrored = items.filter { it.kind == Kind.Todo && it.hasCalendarLink }.map { it.day to it.title.lowercase() }.toSet()
        val kept = items.filter { !(it.kind == Kind.Event && (it.day to it.title.lowercase()) in mirrored) }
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

    /**
     * The few lines the home screen shows: what is left of today first, then overdue to-dos, then later days.
     * Each comes with its day label.
     */
    fun next(groups: List<AgendaGroup>, nowMs: Long, count: Int): List<Pair<String, AgendaItem>> {
        val labelled = groups.flatMap { g -> g.items.map { g.label to it } }
        val today = labelled.filter { (label, i) -> label == "Today" && !(i.kind == Kind.Event && (i.time + i.endTime).isNotEmpty() && i.endMs <= nowMs) }
        val overdue = labelled.filter { it.first == "Overdue" }
        val later = labelled.filter { it.first != "Today" && it.first != "Overdue" }
        return (today + overdue + later).take(count)
    }

    /** How much of today is left beyond the [shown] lines already on Home. */
    fun leftToday(groups: List<AgendaGroup>, nowMs: Long, shown: List<Pair<String, AgendaItem>>): Int =
        next(groups, nowMs, Int.MAX_VALUE).count { it.first == "Today" } - shown.count { it.first == "Today" }

    /** A day in words. Another year is said out loud, so an old date can't pass for a coming one. */
    fun dayWords(day: String, today: String): String =
        TodoFormat.dayLabel(day, today) + if (day.length >= 4 && day.take(4) != today.take(4) && kotlin.math.abs(LocalDate.parse(day).toEpochDay() - LocalDate.parse(today).toEpochDay()) > 1) " ${day.take(4)}" else ""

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
