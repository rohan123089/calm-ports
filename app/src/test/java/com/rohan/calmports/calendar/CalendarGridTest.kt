package com.rohan.calmports.calendar

import com.rohan.calmports.home.Agenda
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.CalEvent
import com.rohan.calmports.home.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class CalendarGridTest {
    private val zone = ZoneId.of("America/Chicago")
    private val blue = CalendarColors.of(0xFF5484ED.toInt())
    private fun ms(t: String) = LocalDateTime.parse(t).atZone(zone).toInstant().toEpochMilli()
    private fun day(d: String) = LocalDate.parse(d).toEpochDay()
    private fun timed(title: String, from: String, to: String, color: Int = blue) = CalEvent(title, ms("2026-12-$from"), ms("2026-12-$to"), false, "c", color = color)
    private fun allDay(title: String, from: String, to: String) =
        CalEvent(title, LocalDate.parse(from).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), LocalDate.parse(to).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), true, "c", color = blue)
    private fun lay(vararg e: CalEvent, todos: List<AgendaItem> = emptyList(), hidden: Set<Int> = emptySet()) = CalendarGrid.layout(e.toList(), todos, zone, hidden)

    @Test fun overlapsSitSideBySideAndTheRestStayFull() {
        val b = lay(timed("a", "24T10:00", "24T12:00"), timed("b", "24T11:00", "24T13:00"), timed("c", "24T12:00", "24T14:00"), timed("d", "24T15:00", "24T16:00")).blocks.getValue(day("2026-12-24"))
        assertEquals(listOf("a 0/2", "b 1/2", "c 0/2", "d 0/1"), b.map { "${it.item.title} ${it.column}/${it.columns}" })
    }

    @Test fun pastMidnightIsOnBothDaysAndMidnightItselfIsNot() {
        val l = lay(timed("late", "24T22:00", "25T01:30"), timed("party", "24T20:00", "25T00:00"))
        assertEquals(listOf(22f to 24f, 20f to 24f).toSet(), l.blocks.getValue(day("2026-12-24")).map { it.from to it.to }.toSet())
        assertEquals(listOf("late" to 1.5f), l.blocks.getValue(day("2026-12-25")).map { it.item.title to it.to })
    }

    @Test fun allDayKeepsItsOwnDates() {
        val l = lay(allDay("Stay", "2026-12-22", "2026-12-27"), allDay("Christmas", "2026-12-25", "2026-12-26"))
        assertEquals(listOf("Stay ${day("2026-12-22")} 5 0", "Christmas ${day("2026-12-25")} 1 1"), l.bars.map { "${it.item.title} ${it.first} ${it.days} ${it.row}" })
        assertEquals("2026-12-22 all day true", l.bars[0].item.run { "$day all day $allDay" })
    }

    @Test fun aDayLongTimedEventIsABar() =
        assertEquals(listOf(3), lay(timed("trip", "24T09:00", "26T18:00")).bars.map { it.days })

    @Test fun todosSitOnTheirDayOnceAndCanBeHidden() {
        val todos = Agenda.fromTodoNotesWithSource(
            listOf("Todo/a.md" to "- [ ] Send the form 📅 2026-12-24\n- [ ] Call mum [at:: 17:00] 📅 2026-12-24\n- [ ] Someday\n- [x] Done 📅 2026-12-24"),
            LocalDate.parse("2026-12-24"), days = 3650,
        ).ifEmpty { listOf(AgendaItem("2026-12-24", "", "Send the form", Kind.Todo), AgendaItem("2026-12-24", "17:00", "Call mum", Kind.Todo)) }
        val l = lay(todos = todos)
        assertEquals(listOf("Send the form"), l.bars.map { it.item.title })
        assertEquals(listOf(17f), l.blocks.getValue(day("2026-12-24")).map { it.from })
        assertTrue(lay(todos = todos, hidden = setOf(CalendarColors.TODO)).run { bars.isEmpty() && blocks.isEmpty() })
    }

    @Test fun kulasCopyOfATodoIsNotShownTwice() {
        val todo = AgendaItem("2026-12-24", "17:00", "Call mum", Kind.Todo, hasCalendarLink = true)
        val copy = timed("Call mum", "24T17:00", "24T17:30")
        assertEquals(1, lay(copy, todos = listOf(todo)).count(day("2026-12-24")..day("2026-12-24")))
        // With to-dos hidden, the event itself has to come back.
        assertEquals(Kind.Event, lay(copy, todos = listOf(todo), hidden = setOf(0)).blocks.values.single().single().item.kind)
    }

    @Test fun hiddenColorsAreLeftOut() = assertTrue(lay(timed("a", "24T10:00", "24T12:00"), hidden = setOf(blue)).blocks.isEmpty())

    @Test fun colorsMatchGoogleCalendar() {
        assertEquals(0xFF3F51B5.toInt(), blue)
        assertEquals("Blueberry", CalendarColors.name(blue))
        assertEquals(0xFF123456.toInt(), CalendarColors.of(0xFF123456.toInt()))
        assertEquals("Peacock", CalendarColors.name(CalendarColors.of(0xFF46D6DB.toInt())))
    }

    @Test fun weeksStartWhereYouAre() {
        assertEquals(day("2026-12-20"), CalendarGrid.weekStart(day("2026-12-24"), 7))
        assertEquals(day("2026-12-21"), CalendarGrid.weekStart(day("2026-12-24"), 1))
        assertEquals(day("2026-12-20"), CalendarGrid.weekStart(day("2026-12-20"), 7))
    }

    private val today = LocalDate.parse("2026-12-24")
    private fun words(e: CalEvent) = EventWords.time(
        AgendaItem("", "", e.title, Kind.Event, startMs = e.startMs, endMs = e.endMs, allDay = e.allDay), zone, today,
    )

    @Test fun timesInWords() {
        assertEquals("Thursday 24 December" to "10:00 to 11:30", words(timed("a", "24T10:00", "24T11:30")))
        assertEquals("Thu 24 Dec, 22:00" to "to Fri 25 Dec, 01:00", words(timed("a", "24T22:00", "25T01:00")))
        assertEquals("Friday 25 December" to "All day", words(allDay("a", "2026-12-25", "2026-12-26")))
        assertEquals("Tue 22 Dec to Sat 26 Dec" to "All day", words(allDay("a", "2026-12-22", "2026-12-27")))
        assertEquals("Friday 1 January 2027" to "All day", words(allDay("a", "2027-01-01", "2027-01-02")))
    }

    @Test fun linksSayWhereTheyGo() {
        val l = EventWords.links("https://us02web.zoom.us/j/1", "<a href=\"https://midwestern.instructure.com/courses/1?a=1&amp;b=2\">x</a> see https://example.org/a. https://g.co/calendar")
        assertEquals(listOf("Join on Zoom", "Open Canvas", "Open example.org"), l.map { it.label })
        assertEquals("https://midwestern.instructure.com/courses/1?a=1&b=2", l[1].url)
        assertEquals("https://example.org/a", l[2].url)
    }

    @Test fun sourcesAreNamed() {
        assertEquals("Google Calendar", EventWords.known("com.google")?.first)
        assertEquals("Outlook", EventWords.known("com.microsoft.office.outlook.USER_ACCOUNT")?.first)
        assertEquals(null, EventWords.known("com.example.other"))
    }

    @Test fun undatedTodosAreKept() =
        assertEquals(listOf("Someday"), Agenda.undated(listOf("Todo/a.md" to "- [ ] Someday\n- [x] Finished")).map { it.title })
}
