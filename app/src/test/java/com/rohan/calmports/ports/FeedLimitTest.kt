package com.rohan.calmports.ports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedLimitTest {
    @Test fun feedsAreLimitedMessagingIsNot() {
        assertEquals(30, FeedLimit.initial("com.google.android.youtube"))
        assertNull(FeedLimit.initial("com.whatsapp"))
    }

    @Test fun showsOnlyUpToTheLimit() {
        assertEquals(30, FeedLimit.visible((1..80).toList(), 30).size)
        assertEquals(80, FeedLimit.visible((1..80).toList(), null).size)
    }

    @Test fun limitReachedOnlyWhenThereIsMore() {
        assertTrue(FeedLimit.reached(31, 30, false))
        assertTrue(FeedLimit.reached(30, 30, true))
        assertFalse(FeedLimit.reached(30, 30, false))
        assertFalse(FeedLimit.reached(100, null, true))
    }
}
