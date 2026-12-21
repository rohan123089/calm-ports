package com.rohan.calmports.modes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModesTest {
    private val modes = Modes.defaults()

    @Test fun windowCrossingMidnight() {
        val w = TimeWindow(22 * 60, 6 * 60, 3)
        assertTrue(w.contains(23 * 60))
        assertTrue(w.contains(5 * 60))
        assertFalse(w.contains(12 * 60))
        assertFalse(w.contains(6 * 60))
    }

    @Test fun emptyWindow() = assertFalse(TimeWindow(60, 60, 1).contains(60))

    @Test fun scheduleAndOverride() {
        val s = Schedule(listOf(TimeWindow(9 * 60, 17 * 60, 1), TimeWindow(22 * 60, 6 * 60, 3)))
        assertEquals("Work", Modes.activeMode(10 * 60, modes, s, null)?.name)
        assertEquals("Wind-down", Modes.activeMode(23 * 60, modes, s, null)?.name)
        assertNull(Modes.activeMode(19 * 60, modes, s, null))
        assertEquals("Personal", Modes.activeMode(10 * 60, modes, s, 2)?.name)
        assertEquals("Work", Modes.activeMode(10 * 60, modes, s, 99)?.name)
    }

    @Test fun parseAndFormat() {
        assertEquals(9 * 60 + 5, Modes.parse("9:05"))
        assertNull(Modes.parse("24:00"))
        assertNull(Modes.parse("abc"))
        assertEquals("09:05", Modes.format(545))
    }

    @Test fun frictionSeconds() {
        assertEquals(10, Friction.effectiveSeconds(10, 0))
        assertEquals(30, Friction.effectiveSeconds(10, 2))
        assertEquals(120, Friction.effectiveSeconds(10, 50))
        assertEquals(0, Friction.effectiveSeconds(0, 3))
    }

    @Test fun frictionCountdown() {
        assertEquals(10, Friction.secondsRemaining(10, 1000, 1000))
        assertEquals(5, Friction.secondsRemaining(10, 0, 5000))
        assertEquals(1, Friction.secondsRemaining(10, 0, 9001))
        assertEquals(0, Friction.secondsRemaining(10, 0, 10_000))
        assertTrue(Friction.canOpen(10, 0, 11_000))
        assertFalse(Friction.canOpen(10, 0, 3_000))
    }

    @Test fun openLogCountsLastHourAndRoundTrips() {
        val log = OpenLog()
        log.record("a", 0)
        log.record("a", 30 * 60_000L)
        assertEquals(2, log.countInLastHour("a", 40 * 60_000L))
        assertEquals(1, log.countInLastHour("a", 70 * 60_000L))
        assertEquals(0, log.countInLastHour("b", 40 * 60_000L))
        val copy = OpenLog.decode(log.encode())
        assertEquals(2, copy.countInLastHour("a", 40 * 60_000L))
    }
}
