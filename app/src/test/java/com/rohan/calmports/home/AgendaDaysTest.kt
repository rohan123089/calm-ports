package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Which days an event lands on, west of UTC where last night is already today in UTC. */
class AgendaDaysTest {
    private val zone = ZoneId.of("America/Chicago")
    private val today = LocalDate.of(2026, 12, 24)
    private fun ms(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private fun show(from: String, to: String) =
        Agenda.fromEvents(listOf(CalEvent("x", ms(from), ms(to), false, "c")), today, zone).map { listOf(it.day.takeLast(2), it.time, it.endTime) }

    @Test fun lastNightIsNotToday() {
        assertTrue(show("2026-12-23T20:00", "2026-12-23T22:00").isEmpty())
        assertTrue(show("2026-12-23T15:00", "2026-12-23T16:00").isEmpty())
        assertTrue(show("2026-12-23T21:00", "2026-12-24T00:00").isEmpty())
    }

    @Test fun pastMidnightShowsWhenItEnds() = assertEquals(listOf(listOf("24", "", "02:00")), show("2026-12-23T21:00", "2026-12-24T02:00"))

    @Test fun ordinaryEventIsUnchanged() = assertEquals(listOf(listOf("25", "10:00", "11:00")), show("2026-12-25T10:00", "2026-12-25T11:00"))

    @Test fun severalDaysShowOnEachDay() = assertEquals(
        listOf(listOf("24", "", ""), listOf("25", "", ""), listOf("26", "", "11:00")),
        show("2026-12-22T15:00", "2026-12-26T11:00"),
    )

    @Test fun anEventThatEndedThisMorningLeavesHome() {
        val g = Agenda.merge(Agenda.fromEvents(listOf(CalEvent("x", ms("2026-12-23T21:00"), ms("2026-12-24T02:00"), false, "c")), today, zone), today)
        assertTrue(Agenda.next(g, ms("2026-12-24T09:00"), 3).isEmpty())
    }

    @Test fun finishedToDosComeBackNewestFirstAndCanBeReopened() {
        val note = "- [ ] open\n- [x] first ✅ 2026-12-20\n  - [x] step 📅 2026-12-21 ✅ 2026-12-27\n- [x] no day\n- [x] odd ✅ 2026-02-31\n- [x] last ✅ 2026-12-27\n"
        val done = Agenda.finished(listOf("Todo/To-do.md" to note))
        org.junit.Assert.assertEquals(listOf("last", "step", "first", "odd", "no day"), done.map { it.title })
        org.junit.Assert.assertEquals(listOf("2026-12-27", "2026-12-27", "2026-12-20", "", ""), done.map { it.day })
        val step = done[1].rawTaskText
        val raw = com.rohan.calmports.kula.TodoFormat.untickedText(step)
        val open = com.rohan.calmports.plan.Templates.reopened(note, step, raw)!!
        org.junit.Assert.assertTrue(open.contains("\n  - [ ] step 📅 2026-12-21\n"))
        org.junit.Assert.assertEquals(note, com.rohan.calmports.plan.Templates.tickedAgain(open, raw, step))
    }

    @Test fun deletingAToDoTakesItsStepsAlong() {
        val note = "a\n- [ ] one\n  - [ ] step\n    note\n- [x] two ✅ 2026-12-20\n"
        org.junit.Assert.assertEquals("a\n- [x] two ✅ 2026-12-20\n", com.rohan.calmports.plan.Templates.withoutTask(note, "one"))
        org.junit.Assert.assertEquals("a\n- [ ] one\n  - [ ] step\n    note\n", com.rohan.calmports.plan.Templates.withoutTask(note, "two ✅ 2026-12-20"))
        org.junit.Assert.assertEquals(null, com.rohan.calmports.plan.Templates.withoutTask(note, "three"))
    }
}
