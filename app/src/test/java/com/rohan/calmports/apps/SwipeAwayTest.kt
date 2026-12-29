package com.rohan.calmports.apps

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeAwayTest {
    @Test fun leavesWhenPulledFarOrFlicked() {
        assertTrue(SwipeAwayState.leaves(pull = 300f, velocity = 0f, far = 250f))
        assertFalse(SwipeAwayState.leaves(pull = 200f, velocity = 0f, far = 250f))
        assertTrue(SwipeAwayState.leaves(pull = 80f, velocity = 2000f, far = 250f))
        // A twitch is not a swipe, and pushing back up means stay.
        assertFalse(SwipeAwayState.leaves(pull = 10f, velocity = 2000f, far = 250f))
        assertFalse(SwipeAwayState.leaves(pull = 300f, velocity = -2000f, far = 250f))
    }

    @Test fun slidesOffWithoutAStallOrALeap() {
        for (thrown in listOf(0f, 1500f, 6000f, 20_000f)) {
            var speed = thrown
            var pull = 500f
            var frames = 0
            while (pull < 2400f) {
                val next = SwipeAwayState.quicken(speed, 2400f, 1 / 120f)
                assertTrue("slowed down from $speed to $next", next >= speed)
                assertTrue("leapt from $speed to $next", next - speed < 1200f)
                speed = next
                pull += speed / 120f
                frames++
            }
            assertTrue("$frames frames after $thrown", frames <= 36)
        }
    }
}
