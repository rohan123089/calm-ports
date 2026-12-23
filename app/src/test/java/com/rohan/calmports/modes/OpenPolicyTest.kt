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

    @Test fun capMath() {
        assertFalse(OpenPolicy.capReached(10_000_000, 0))
        assertFalse(OpenPolicy.capReached(59 * 60_000L, 60))
        assertTrue(OpenPolicy.capReached(60 * 60_000L, 60))
    }
}
