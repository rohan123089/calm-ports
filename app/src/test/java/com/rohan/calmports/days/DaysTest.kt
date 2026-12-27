package com.rohan.calmports.days

import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class DaysTest {
    private val zone = ZoneId.of("America/Chicago")
    private val now = LocalDateTime.of(2027, 1, 18, 10, 0)

    private fun event(title: String, inDays: Long, hour: Int = 13, minutes: Long = 60, allDay: Boolean = false): AgendaItem {
        val at = now.toLocalDate().plusDays(inDays).atTime(hour, 0)
        val start = ms(at)
        return AgendaItem(at.toLocalDate().toString(), if (allDay) "" else "%02d:00".format(hour), title, Kind.Event, startMs = start, endMs = start + minutes * 60_000, allDay = allDay)
    }
    private fun todo(title: String, inDays: Long) = AgendaItem(now.toLocalDate().plusDays(inDays).toString(), "", title, Kind.Todo)
    private fun first(vararg items: AgendaItem, at: LocalDateTime = now, skipped: Set<String> = emptySet(), sawAll: Boolean = true) =
        Guesser.options(items.toList(), at, zone, skipped, sawAll).firstOrNull()
    private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()

    @Test fun aDayReadsBackAsItWasWritten() {
        val d = Day(
            "2027-01-18", listOf(Use("a.b", 1, 2)), listOf(Plan("Tab\there \\n and\nline", 3, 4, true)), listOf("Send \\ form"),
            "Micro exam", "test|micro exam|2027-01-22", Answer.Else, "Paper", "Mostly 🎉 rest", false,
        )
        assertEquals(d, DayLog.decode(d.date, DayLog.encode(d)))
        assertEquals(Day("x", eveningSkipped = true), DayLog.decode("x", DayLog.encode(Day("x", eveningSkipped = true))))
    }

    @Test fun aBadLineLosesOnlyItself() =
        assertEquals(listOf(Use("a", 1, 2)), DayLog.decode("x", "use\ta\t1\t2\nuse\tb\tfive\nanswer\tMaybe\n\nnonsense").uses)

    @Test fun savingAgainCountsNothingTwice() {
        val morning = listOf(Use("a", 0, 10), Use("b", 10, 20))
        val later = listOf(Use("a", 0, 10), Use("b", 10, 35), Use("a", 35, 40))
        val both = DayLog.union(morning, later)
        assertEquals(later, both)
        assertEquals(both, DayLog.union(both, later))
        // What the phone has since forgotten stays.
        assertEquals(both, DayLog.union(both, listOf(Use("a", 35, 40))))
    }

    @Test fun nothingComesBackFromBeforeADelete() =
        assertEquals(listOf(Use("a", 50, 60), Use("b", 70, 80)), DayLog.after(listOf(Use("c", 0, 40), Use("a", 30, 60), Use("b", 70, 80)), 50))

    @Test fun nearExamsComeFirst() {
        assertEquals("Micro exam is tomorrow. Work on it?", first(event("Micro exam", 1), todo("Send the form", 0))?.line)
        assertEquals("Send the form is due today. Start there?", first(event("Micro exam", 5), todo("Send the form", 0))?.line)
        assertEquals("Micro exam is in 5 days. Work on it?", first(event("Micro exam", 5), todo("Old thing", -40))?.line)
        assertEquals("MICRD 1653 Exam 2 is today at 13:00. One last look?", first(event("MICRD 1653 Exam 2", 0))?.line)
    }

    @Test fun onlyRealExamsCount() {
        listOf("Path Exam 2", "Exam No. 3", "OSCE", "Midterm", "COMLEX Level 1").forEach { assertTrue(it, Guesser.isExam(it)) }
        listOf("Eye exam", "Exam review session", "Example lecture", "COMLEX registration", "Final fitting", "No exam today").forEach { assertFalse(it, Guesser.isExam(it)) }
        assertTrue(Guesser.isQuiz("Bug quiz 3"))
    }

    @Test fun anExamThatIsOverIsNotOffered() = assertEquals(Guesser.REST, first(event("Micro exam", 0, hour = 8))?.key)

    @Test fun restIsARealAnswer() {
        assertEquals("Nothing is due in the next two weeks. Take it easy today?", first()?.line)
        assertEquals("Rest", first(event("Micro exam", 5), at = now.withHour(19))?.title)
        // Not when it is close.
        assertEquals("Micro exam", first(event("Micro exam", 1), at = now.withHour(19))?.title)
        assertEquals("Micro exam", first(event("Micro exam", 5))?.title)
    }

    @Test fun notLookingIsNotAllClear() = assertNull(first(sawAll = false))

    @Test fun turnedDownThingsStepBackUnlessTheyAreClose() {
        val far = first(event("Micro exam", 6))!!
        assertEquals("Read chapter", first(event("Micro exam", 6), todo("Read chapter", 3), skipped = setOf(far.key))?.title)
        val near = first(event("Micro exam", 1))!!
        assertEquals("Micro exam", first(event("Micro exam", 1), todo("Read chapter", 3), skipped = setOf(near.key))?.title)
    }

    @Test fun leavesYouAloneWhenBusy() {
        val lecture = event("Lecture", 0, hour = 10)
        assertTrue(Guesser.busy(listOf(lecture), ms(now)))
        assertTrue(Guesser.busy(listOf(lecture), ms(now.minusMinutes(20))))
        assertFalse(Guesser.busy(listOf(lecture), ms(now.plusHours(1))))
        assertFalse(Guesser.busy(listOf(event("Trip", 0, hour = 1, minutes = 2_000), event("Holiday", 0, allDay = true)), ms(now)))
        assertEquals("Free until 13:00", Guesser.freeUntil(listOf(event("Clinic", 0), event("Later", 0, hour = 16)), now, zone))
        assertEquals("", Guesser.freeUntil(emptyList(), now, zone))
    }

    @Test fun lateNightIsStillYesterday() {
        assertEquals(LocalDate.of(2027, 1, 18), DayKeeper.eveningOf(now.withHour(21)))
        assertEquals(LocalDate.of(2027, 1, 17), DayKeeper.eveningOf(now.withHour(1)))
        assertNull(DayKeeper.eveningOf(now))
    }

    @Test fun tickedToDosGoToTheirDay() = assertEquals(
        mapOf("2027-01-18" to listOf("Send the form")),
        DayKeeper.doneByDay(listOf("- [x] Send the form 📅 2027-01-17 [at:: 9:00] ✅ 2027-01-18\n- [ ] Open one\n- [x] No day given")),
    )

    @Test fun theReportSaysWhatHappened() {
        val start = ms(now)
        val d = Day("2027-01-18", listOf(Use("yt", start, start + 65 * 60_000), Use("pay", start, start + 1_000)), listOf(Plan("Lecture", start, start + 3_600_000, false)), guess = "Micro exam", guessKey = "k", answer = Answer.Yes, evening = "Micro")
        val text = DayLog.report(listOf(d), zone) { if (it == "yt") "YouTube" else it }
        listOf("Apps: YouTube 1 h 5 min", "  10:00 to 11:05 YouTube", "Calendar: 10:00 to 11:00 Lecture", "Suggested: Micro exam. Answer: Yes", "In your words: Micro").forEach { assertTrue("$it in $text", it in text.lines()) }
    }
}
