package com.rohan.calmports.calendar

import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.CalEvent
import com.rohan.calmports.home.Kind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** Works out where each event sits in the day and week views. Days are epoch days, times are hours from midnight. */
object CalendarGrid {
    /** Something with a time. One that runs past midnight has a block on each day. */
    class Block(val item: AgendaItem, val day: Long, val from: Float, val to: Float) {
        var column = 0
        var columns = 1
        /** What it takes up on screen, so a very short event stays readable. */
        val shownTo get() = maxOf(to, from + SHORTEST).coerceAtMost(24f)
        val shownFrom get() = minOf(from, 24f - SHORTEST)
    }

    /** Something that lasts all day, one or more days in a row. */
    class Bar(val item: AgendaItem, val first: Long, val days: Int) {
        var row = 0
        val last get() = first + days - 1
    }

    class Layout(val blocks: Map<Long, List<Block>>, val bars: List<Bar>) {
        fun count(days: LongRange) = days.sumOf { d -> blocks[d].orEmpty().size } + bars.count { it.first <= days.last && it.last >= days.first }
    }

    val EMPTY = Layout(emptyMap(), emptyList())
    const val SHORTEST = 0.4f

    fun layout(events: List<CalEvent>, todos: List<AgendaItem>, zone: ZoneId, hidden: Set<Int> = emptySet()): Layout {
        // Kula writes dated to-dos to its own calendar too. The to-do stands for both, unless to-dos are hidden.
        val mirrored = if (CalendarColors.TODO in hidden) emptySet() else
            todos.filter { it.hasCalendarLink }.map { it.day to it.title.lowercase() }.toSet()
        val blocks = mutableListOf<Block>()
        val bars = mutableListOf<Bar>()
        for (e in events) {
            if (e.color in hidden) continue
            val at = if (e.allDay) ZoneOffset.UTC else zone
            val start = Instant.ofEpochMilli(e.startMs).atZone(at)
            val end = Instant.ofEpochMilli(maxOf(e.endMs, e.startMs)).atZone(at)
            val first = start.toLocalDate()
            // One that ends exactly at midnight belongs to the day before.
            val last = maxOf(first, if (end > start) end.minusNanos(1).toLocalDate() else first)
            if ((first.toString() to e.title.lowercase()) in mirrored) continue
            val item = item(e, start, end)
            if (e.allDay || end.toEpochSecond() - start.toEpochSecond() >= 24 * 3600) {
                bars += Bar(item, first.toEpochDay(), (last.toEpochDay() - first.toEpochDay() + 1).toInt())
            } else {
                var d = first
                while (d <= last) {
                    blocks += Block(
                        item, d.toEpochDay(),
                        if (d == first) hours(start) else 0f,
                        if (d == end.toLocalDate()) hours(end) else 24f,
                    )
                    d = d.plusDays(1)
                }
            }
        }
        if (CalendarColors.TODO !in hidden) for (t in todos) {
            val day = runCatching { LocalDate.parse(t.day).toEpochDay() }.getOrNull() ?: continue
            val at = t.time.split(':').mapNotNull { it.toIntOrNull() }
            if (at.size == 2) (at[0] + at[1] / 60f).coerceIn(0f, 23.99f).let { blocks += Block(t, day, it, it) }
            else bars += Bar(t, day, 1)
        }
        val byDay = blocks.groupBy { it.day }.mapValues { (_, list) -> columns(list) }
        return Layout(byDay, rows(bars))
    }

    fun item(e: CalEvent, start: ZonedDateTime, end: ZonedDateTime) = AgendaItem(
        start.toLocalDate().toString(), if (e.allDay) "" else clock(start), e.title, Kind.Event, e.calendar,
        endTime = if (e.allDay || end <= start) "" else clock(end),
        location = e.location, eventId = e.eventId, startMs = e.startMs, endMs = e.endMs, color = e.color, allDay = e.allDay,
    )

    private fun clock(t: ZonedDateTime) = "%02d:%02d".format(t.hour, t.minute)
    private fun hours(t: ZonedDateTime) = t.hour + t.minute / 60f

    /** Side by side when they overlap, full width when they don't. */
    private fun columns(list: List<Block>): List<Block> {
        val sorted = list.sortedWith(compareBy({ it.shownFrom }, { -it.shownTo }, { it.item.title }))
        val group = mutableListOf<Block>()
        val ends = mutableListOf<Float>()
        var until = -1f
        fun close() { group.forEach { it.columns = ends.size }; group.clear(); ends.clear() }
        for (b in sorted) {
            if (b.shownFrom >= until) close()
            val free = ends.indexOfFirst { it <= b.shownFrom }
            if (free < 0) { b.column = ends.size; ends += b.shownTo } else { b.column = free; ends[free] = b.shownTo }
            group += b
            until = maxOf(until, b.shownTo)
        }
        close()
        return sorted
    }

    private fun rows(list: List<Bar>): List<Bar> {
        val sorted = list.sortedWith(compareBy({ it.first }, { -it.days }, { it.item.kind }, { it.item.title }))
        val ends = mutableListOf<Long>()
        for (b in sorted) {
            val free = ends.indexOfFirst { it < b.first }
            if (free < 0) { b.row = ends.size; ends += b.last } else { b.row = free; ends[free] = b.last }
        }
        return sorted
    }

    /** The first day of the week [day] is in. [firstDay] is 1 for Monday to 7 for Sunday. */
    fun weekStart(day: Long, firstDay: Int): Long {
        val dow = LocalDate.ofEpochDay(day).dayOfWeek.value
        return day - Math.floorMod(dow - firstDay, 7)
    }
}
