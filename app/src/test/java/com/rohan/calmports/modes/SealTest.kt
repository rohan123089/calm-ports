package com.rohan.calmports.modes

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SealTest {
    private class TestClock(var ms: Long) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = Instant.ofEpochMilli(ms)
    }

    private val jan31 = Instant.parse("2026-01-31T12:00:00Z").toEpochMilli()
    private val min = 60_000L

    @Test fun sealedBlocksEditing() {
        val p = SealPolicy(TestClock(jan31))
        val s = p.seal(SealState())
        assertFalse(p.canEdit(s))
        assertTrue(p.unseal(s).sealed)
    }

    @Test fun passAllowsEditingThenExpires() {
        val c = TestClock(jan31)
        val p = SealPolicy(c)
        var s = p.seal(SealState())
        s = p.startPass(s)!!
        assertTrue(p.canEdit(s))
        assertFalse(p.unseal(s).sealed)
        c.ms += 9 * min
        assertTrue(p.canEdit(s))
        c.ms += 2 * min
        assertFalse(p.canEdit(s))
        assertEquals(0L, p.passRemainingMs(s))
    }

    @Test fun twoPassesPerMonthThenNone() {
        val c = TestClock(jan31)
        val p = SealPolicy(c)
        var s = p.seal(SealState())
        s = p.startPass(s)!!
        assertNull(p.startPass(s)) // one already running
        c.ms += 11 * min
        s = p.startPass(s)!!
        c.ms += 11 * min
        assertEquals(0, p.passesLeft(s))
        assertNull(p.startPass(s))
    }

    @Test fun monthRollover() {
        val c = TestClock(jan31)
        val p = SealPolicy(c)
        var s = p.seal(SealState())
        s = p.startPass(s)!!
        c.ms += 11 * min
        s = p.startPass(s)!!
        c.ms = Instant.parse("2026-02-01T00:30:00Z").toEpochMilli()
        assertEquals(2, p.passesLeft(s))
        assertNotNull(p.startPass(s))
    }
}
