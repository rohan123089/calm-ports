package com.rohan.calmports.home

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class HomeLogicTest {
    private val today = LocalDate.of(2026, 12, 20) // a Sunday
    private val zone = ZoneId.of("UTC")

    @Test fun todoWithDayAndTime() {
        val a = ActionParser.parse("todo call mum tomorrow at 9am", "2026-12-20") as QuickAction.Todo
        assertEquals("call mum", a.title)
        assertEquals("2026-12-21", a.due)
        assertEquals("09:00", a.at)
        assertEquals("- [ ] call mum 📅 2026-12-21 [at:: 09:00]", a.line())
    }

    @Test fun plusPrefixAndWeekday() {
        val a = ActionParser.parse("+ buy milk on friday", "2026-12-20") as QuickAction.Todo
        assertEquals("buy milk", a.title)
        assertEquals("2026-12-25", a.due)
    }

    @Test fun timeAloneMeansToday() {
        val a = ActionParser.parse("todo gym at 17:30", "2026-12-20") as QuickAction.Todo
        assertEquals("2026-12-20", a.due)
        assertEquals("17:30", a.at)
    }

    @Test fun monkeyIsNotMonday() {
        val a = ActionParser.parse("todo feed the monkey", "2026-12-20") as QuickAction.Todo
        assertEquals("feed the monkey", a.title)
        assertEquals("", a.due)
    }

    @Test fun plainSearchAndNote() {
        assertNull(ActionParser.parse("whatsapp", "2026-12-20"))
        assertNull(ActionParser.parse("todo", "2026-12-20"))
        assertEquals(QuickAction.Note("poster idea"), ActionParser.parse("note poster idea", "2026-12-20"))
    }

    @Test fun dotsFromSpans() {
        val h = { n: Int -> today.atStartOfDay(zone).plusHours(n.toLong()).toInstant().toEpochMilli() }
        val spans = listOf(
            Span("a.work", h(9), h(9) + 10 * 60_000),
            Span("com.instagram.android", h(20), h(20) + 6 * 60_000),
            Span("com.instagram.android", h(21), h(21) + 2 * 60_000),
        )
        val d = ActivityBar.hours(spans, ActivityBar.DISTRACTING, today, zone)
        assertEquals(24, d.size)
        assertEquals(Dot.Used, d[9])
        assertEquals(Dot.Distracted, d[20])
        assertEquals(Dot.Used, d[21])
        assertEquals(Dot.Quiet, d[3])
    }

    @Test fun agendaMergesEventsAndTodos() {
        val at = { hh: Int -> today.atStartOfDay(zone).plusHours(hh.toLong()).toInstant().toEpochMilli() }
        val utc = { d: LocalDate -> d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
        val events = listOf(
            CalEvent("Lecture", at(10), at(11), false, "Uni"),
            CalEvent("Birthday", utc(today), utc(today.plusDays(1)), true, "Family"),
            CalEvent("Call mum", at(33), at(34), false, "Kula"),
        )
        val note = "- [ ] Call mum 📅 2026-12-21 [at:: 09:00] [cal:: kula-1]\n- [ ] old thing 📅 2026-12-18\n- [x] done 📅 2026-12-20\n- [ ] undated\n- [ ] file tax 📅 2026-12-20"
        val items = Agenda.fromEvents(events, today, zone) + Agenda.fromTodoNotes(listOf(note), today)
        val g = Agenda.merge(items, today)
        assertEquals(listOf("Overdue", "Today", "Tomorrow"), g.map { it.label })
        assertEquals(listOf("Birthday", "Lecture", "file tax"), g[1].items.map { it.title })
        // The mirrored to-do is not shown twice, and the one kept can be ticked.
        assertEquals(1, g[2].items.size)
        assertEquals(Kind.Todo, g[2].items[0].kind)
    }

    @Test fun nextSkipsFinishedEventsAndPutsTodayBeforeOverdue() {
        val at = { hh: Int -> today.atStartOfDay(zone).plusHours(hh.toLong()).toInstant().toEpochMilli() }
        val events = listOf(
            CalEvent("Over", at(8), at(9), false, "Uni"),
            CalEvent("Later", at(15), at(16), false, "Uni"),
            CalEvent("Tomorrow thing", at(33), at(34), false, "Uni"),
        )
        val note = "- [ ] old thing \uD83D\uDCC5 2026-12-18"
        val g = Agenda.merge(Agenda.fromEvents(events, today, zone) + Agenda.fromTodoNotes(listOf(note), today), today)
        assertEquals(listOf("Later", "old thing", "Tomorrow thing"), Agenda.next(g, at(12), 3).map { it.second.title })
    }

    @Test fun fromTodoNotesWithSourcePreservesSourceAndFilters() {
        val rawLinked = "Call mum 📅 2026-12-21 [at:: 9:00] [cal:: kula-1]"
        val rawOverdue = "Overdue task 📅 2026-12-18"
        val rawToday = "File tax 📅 2026-12-20"
        val rawAtHorizon = "Horizon task 📅 ${today.plusDays(Agenda.HORIZON_DAYS.toLong())}"
        val rawPastHorizon = "Too far 📅 ${today.plusDays(Agenda.HORIZON_DAYS.toLong() + 1)}"
        val noteA = listOf(
            "- [ ] $rawLinked",
            "- [ ] $rawOverdue",
            "- [x] Done task 📅 2026-12-20",
            "- [ ] Undated task",
        ).joinToString("\n")
        val noteB = listOf(
            "- [ ] $rawToday",
            "- [ ] $rawAtHorizon",
            "- [ ] $rawPastHorizon",
        ).joinToString("\n")

        val todos = Agenda.fromTodoNotesWithSource(
            listOf("Todo/Work.md" to noteA, "Todo/To-do.md" to noteB),
            today,
        )
        assertEquals(listOf("Call mum", "Overdue task", "File tax", "Horizon task"), todos.map { it.title })

        val linked = todos[0]
        assertEquals("Todo/Work.md", linked.sourceRel)
        assertEquals(rawLinked, linked.rawTaskText)
        assertEquals("09:00", linked.time)
        assertEquals("Call mum", linked.title)
        assertTrue(linked.hasCalendarLink)

        val overdue = todos[1]
        assertEquals("Todo/Work.md", overdue.sourceRel)
        assertEquals(rawOverdue, overdue.rawTaskText)
        assertFalse(overdue.hasCalendarLink)

        assertEquals("Todo/To-do.md", todos[2].sourceRel)
        assertEquals(rawToday, todos[2].rawTaskText)
        assertEquals("Todo/To-do.md", todos[3].sourceRel)
        assertEquals(rawAtHorizon, todos[3].rawTaskText)

        // The mirrored calendar event gives way to the to-do, which can be ticked.
        val at = { hh: Int -> today.atStartOfDay(zone).plusHours(hh.toLong()).toInstant().toEpochMilli() }
        val event = CalEvent("Call mum", at(33), at(34), false, "Kula")
        val merged = Agenda.merge(Agenda.fromEvents(listOf(event), today, zone) + todos, today)
        val tomorrow = merged.first { it.label == "Tomorrow" }
        assertEquals(1, tomorrow.items.size)
        assertEquals(Kind.Todo, tomorrow.items[0].kind)
    }

    @Test fun heyGoogleGoesToTheAssistant() {
        assertEquals(QuickAction.Assistant("turn off the lamp"), ActionParser.parse("Hey Google, turn off the lamp", "2026-12-20"))
        assertNull(ActionParser.parse("google home", "2026-12-20"))
    }
}
