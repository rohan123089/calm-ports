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
}
