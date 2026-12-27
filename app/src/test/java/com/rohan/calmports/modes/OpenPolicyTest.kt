package com.rohan.calmports.modes

import org.junit.Assert.*
import org.junit.Test

class OpenPolicyTest {
    @Test fun noCapNoDelayOpens() = assertEquals(OpenDecision.Open, OpenPolicy.decide(0, false))

    @Test fun delayWaits() = assertEquals(OpenDecision.Wait(15), OpenPolicy.decide(15, false))

    @Test fun overCapWaitsAMinute() {
        val d = OpenPolicy.decide(10, true) as OpenDecision.Wait
        assertEquals(60, d.seconds)
    }

    @Test fun overCapIsNotBlocked() {
        assertTrue(OpenPolicy.decide(0, true) is OpenDecision.Wait)
    }

    @Test fun blockedBeatsEverything() {
        assertEquals(OpenDecision.Block("Blocked while Work is on."), OpenPolicy.decide(10, true, blocked = true, modeName = "Work"))
    }

    @Test fun onlyModesWithAStopAreWatched() {
        assertFalse(Mode(1, "Work").stopsApps)
        assertFalse(Mode(1, "Work", delaySeconds = 10).stopsApps)
        assertTrue(Mode(1, "Work", delaySeconds = 10, delayPackages = setOf("a")).stopsApps)
        assertTrue(Mode(1, "Work", blockPackages = setOf("a")).stopsApps)
        assertTrue(Mode(1, "Work", capMinutes = 30).stopsApps)
    }

    @Test fun passHoldsWhileYouStay() {
        val p = OpenPass()
        assertFalse(p.cameToFront("a", 0))
        p.allow("a")
        assertTrue(p.cameToFront("a", 1_000))
        assertTrue(p.cameToFront("a", 900_000))
    }

    @Test fun passSurvivesAQuickSwitchButNotALongOne() {
        val p = OpenPass()
        p.allow("a")
        assertFalse(p.cameToFront("text", 1_000))
        assertTrue(p.cameToFront("a", 31_000))
        assertFalse(p.cameToFront("home", 40_000))
        assertFalse(p.cameToFront("a", 40_001 + OpenPass.GRACE_MS))
        assertFalse(p.cameToFront("a", 200_000))
    }

    @Test fun capMath() {
        assertFalse(OpenPolicy.capReached(10_000_000, 0))
        assertFalse(OpenPolicy.capReached(59 * 60_000L, 60))
        assertTrue(OpenPolicy.capReached(60 * 60_000L, 60))
    }
}
