package com.rohan.calmports.modes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ModesTest {
    private val modes = Modes.firstDefaults()
    // 21 December 2026 is a Monday.
    private fun on(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, 20 + day, hour, minute)

    @Test fun windowCrossingMidnight() {
        val w = TimeWindow(22 * 60, 6 * 60, 3)
        assertTrue(w.contains(1, 23 * 60))
        assertTrue(w.contains(1, 5 * 60))
        assertFalse(w.contains(1, 12 * 60))
        assertFalse(w.contains(1, 6 * 60))
    }

    @Test fun afterMidnightBelongsToTheDayItStarted() {
        val sundayNight = TimeWindow(22 * 60, 6 * 60, 3, setOf(7))
        assertTrue(sundayNight.contains(7, 23 * 60))
        assertTrue(sundayNight.contains(1, 5 * 60))
        assertFalse(sundayNight.contains(7, 5 * 60))
        assertFalse(sundayNight.contains(1, 23 * 60))
        assertEquals(on(2, 6), TimeWindow(22 * 60, 6 * 60, 3).endAfter(on(1, 23)))
        assertEquals(on(1, 6), TimeWindow(22 * 60, 6 * 60, 3).endAfter(on(1, 5)))
    }

    @Test fun emptyWindow() = assertFalse(TimeWindow(60, 60, 1).contains(1, 60))

    @Test fun scheduleAndPick() {
        val s = Schedule(listOf(TimeWindow(9 * 60, 17 * 60, 1, Modes.WEEKDAYS), TimeWindow(22 * 60, 6 * 60, 3)))
        assertEquals("Work", Modes.activeMode(on(1, 10), modes, s, null)?.name)
        assertNull(Modes.activeMode(on(6, 10), modes, s, null))
        assertEquals("Wind-down", Modes.activeMode(on(1, 23), modes, s, null)?.name)
        assertNull(Modes.activeMode(on(1, 19), modes, s, null))
        assertEquals("Personal", Modes.activeMode(on(1, 10), modes, s, 2)?.name)
        assertEquals("Work", Modes.activeMode(on(1, 10), modes, s, 99)?.name)
        assertNull(Modes.activeMode(on(1, 10), modes, s, Modes.NONE))
    }

    @Test fun picksEnd() {
        assertTrue(Pick(1, null).live(Long.MAX_VALUE))
        assertFalse("no mode would switch the schedule off for good", Pick(Modes.NONE, null).live(0))
        assertTrue(Pick(Modes.NONE, 100).live(99))
        assertTrue(Pick(1, 100).live(99))
        assertFalse(Pick(1, 100).live(100))
    }

    @Test fun oneRuleForEachApp() {
        val all = listOf("a", "b", "c")
        var m = Mode(1, "Study")
        assertEquals(AppRule.Open, m.rule("a"))
        for (rule in listOf(AppRule.Wait, AppRule.Hide, AppRule.Block, AppRule.Open)) {
            assertEquals(rule, m.rule("a").next())
            m = m.withRule("a", rule, all)
            assertEquals(rule, m.rule("a"))
            assertEquals(AppRule.Open, m.rule("b"))
        }
        assertEquals(Mode.DEFAULT_WAIT, m.delaySeconds)
        assertFalse(m.stopsApps)
    }

    @Test fun olderListOfShownAppsKeepsHidingTheRest() {
        val old = Mode(1, "Work", packages = setOf("a"), delayPackages = setOf("c"))
        assertEquals(AppRule.Hide, old.rule("b"))
        val next = old.withRule("a", AppRule.Hide, listOf("a", "b", "c"))
        assertEquals(setOf("a", "b", "c"), next.hidePackages)
        assertEquals(AppRule.Hide, next.rule("a"))
        // "c" was listed to wait, but for no seconds. Making "b" wait must not start it.
        assertEquals(setOf("b"), old.withRule("b", AppRule.Wait, listOf("a", "b", "c")).delayPackages)
    }

    @Test fun countsRules() {
        val m = Mode(1, "x", blockPackages = setOf("a"), delayPackages = setOf("b", "c", "gone"), delaySeconds = 10)
        assertEquals("1 blocked, 2 waiting", Modes.rulesText(m, listOf("a", "b", "c", "d")))
        assertEquals("All open", Modes.rulesText(Mode(1, "x"), listOf("a")))
    }

    @Test fun saysWhatItDoes() {
        val names = mapOf("a" to "Instagram", "b" to "YouTube", "c" to "Maps")
        assertEquals("Changes nothing yet", Modes.whatText(Mode(1, "x", delayPackages = setOf("gone"), delaySeconds = 10), names))
        assertEquals(
            "Instagram is blocked. YouTube waits 10s. 1 h 30 min a day. Gray screen",
            Modes.whatText(Mode(1, "x", blockPackages = setOf("a"), delayPackages = setOf("b"), delaySeconds = 10, capMinutes = 90, grayscale = true), names),
        )
        assertEquals("Only when you turn it on", Modes.whenText(emptyList()))
        assertEquals("Weekdays, 09:00 to 12:00", Modes.whenText(listOf(TimeWindow(540, 720, 1, Modes.WEEKDAYS))))
        assertEquals("Mon, Wed", Modes.days(setOf(3, 1)))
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
