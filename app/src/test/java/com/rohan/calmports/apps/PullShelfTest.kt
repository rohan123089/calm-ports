package com.rohan.calmports.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class PullShelfTest {
    private val stops = PullShelf.stops(listOf(100, 120))

    @Test fun oneStopForEachGroupThereIs() {
        assertEquals(listOf(0f, 100f, 220f), stops)
        assertEquals(listOf(0f, 120f), PullShelf.stops(listOf(0, 120)))
    }

    @Test fun dragStaysInside() {
        assertEquals(0f, PullShelf.drag(20f, -50f, stops), 0f)
        assertEquals(220f, PullShelf.drag(200f, 90f, stops), 0f)
    }

    @Test fun slowReleaseGoesToTheNearest() {
        assertEquals(0, PullShelf.settle(40f, 0f, stops))
        assertEquals(1, PullShelf.settle(70f, 0f, stops))
        assertEquals(2, PullShelf.settle(190f, 0f, stops))
    }

    @Test fun flickGoesOneFurther() {
        assertEquals(1, PullShelf.settle(10f, 2000f, stops))
        assertEquals(2, PullShelf.settle(110f, 2000f, stops))
        assertEquals(2, PullShelf.settle(220f, 2000f, stops))
        assertEquals(1, PullShelf.settle(210f, -2000f, stops))
        assertEquals(0, PullShelf.settle(90f, -2000f, stops))
        assertEquals(0, PullShelf.settle(0f, 0f, PullShelf.stops(emptyList())))
    }
}
