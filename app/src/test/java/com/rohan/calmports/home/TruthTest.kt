package com.rohan.calmports.home

import com.rohan.calmports.home.UseEvent.What.Closed
import com.rohan.calmports.home.UseEvent.What.Hidden
import com.rohan.calmports.home.UseEvent.What.PhoneOff
import com.rohan.calmports.home.UseEvent.What.Shown
import com.rohan.calmports.inbox.CallRow
import com.rohan.calmports.inbox.InboxLogic
import com.rohan.calmports.vault.VaultLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Things the app once got wrong, or could have. */
class TruthTest {
    private fun spans(vararg e: UseEvent, now: Long = 1_000) = Usage.spans(e.toList(), 0, now).map { Triple(it.packageName, it.startMs, it.endMs) }

    @Test fun movingInsideAnAppKeepsCounting() = assertEquals(
        listOf(Triple("yt", 10L, 500L)),
        spans(
            UseEvent(Shown, "yt", "Home", 10), UseEvent(Hidden, "yt", "Home", 100), UseEvent(Shown, "yt", "Video", 100),
            UseEvent(Closed, "yt", "Home", 101), UseEvent(Hidden, "yt", "Video", 500),
        ),
    )

    @Test fun phoneOffIsNotPhoneUse() = assertEquals(listOf(Triple("yt", 10L, 50L)), spans(UseEvent(Shown, "yt", "a", 10), UseEvent(PhoneOff, "", "", 50)))

    @Test fun openSinceBeforeMidnightCounts() = assertEquals(listOf(Triple("yt", 0L, 50L)), spans(UseEvent(Hidden, "yt", "a", 50)))

    @Test fun aLateCloseAddsNothing() = assertTrue(spans(UseEvent(Closed, "yt", "a", 50)).isEmpty())

    @Test fun dotsFollowTheClockWhenItChanges() {
        val zone = ZoneId.of("America/Chicago")
        val day = LocalDate.of(2026, 11, 1)
        val at = day.atTime(9, 10).atZone(zone).toInstant().toEpochMilli()
        val dots = ActivityBar.hours(listOf(Span("a", at, at + 10 * 60_000)), emptySet(), day, zone)
        assertEquals(24, dots.size)
        assertEquals(9, dots.indexOfFirst { it == Dot.Used })
    }

    @Test fun callingBackSettlesAMissedCall() {
        val rows = listOf(
            CallRow("+1 (555) 010-1234", "Mum", 10), CallRow("5550101234", "Mum", 20, missed = false),
            CallRow("+15550109999", "Sam", 30), CallRow("+15550109999", "Sam", 5, missed = false),
            CallRow(null, InboxLogic.PRIVATE, 40), CallRow(null, InboxLogic.PRIVATE, 50, missed = false),
        )
        assertEquals(listOf("Sam", InboxLogic.PRIVATE), InboxLogic.stillMissed(rows).map { it.cachedName })
    }

    @Test fun moreTodayCountsEverything() {
        val g = listOf(
            AgendaGroup("Today", (1..6).map { AgendaItem("2026-12-24", "", "e$it", Kind.Event) }),
            AgendaGroup("Tomorrow", listOf(AgendaItem("2026-12-25", "", "t", Kind.Event))),
        )
        assertEquals(4, Agenda.leftToday(g, 0, Agenda.next(g, 0, 2)))
    }

    @Test fun oldDatesSayTheirYear() {
        assertEquals("Fri Dec 18", Agenda.dayWords("2026-12-18", "2026-12-24"))
        assertEquals("Thu Dec 18 2025", Agenda.dayWords("2025-12-18", "2026-12-24"))
        assertEquals("Tomorrow", Agenda.dayWords("2027-01-01", "2026-12-31"))
    }

    @Test fun savedTimesAreShownInYourTimeZone() {
        val chicago = ZoneId.of("America/Chicago")
        assertEquals("2026-12-23 20:30", VaultLogic.localStamp("2026-12-24T02:30:00Z", chicago))
        assertEquals("2026-12-24 11:45", VaultLogic.localStamp("2026-12-24T11:45", chicago))
    }

    @Test fun unknownWeatherIsJustTheTemperature() = assertEquals("57\u00B0", Weather(57, WeatherFormat.condition(999), "F").display())
}
