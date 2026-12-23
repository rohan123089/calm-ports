package com.rohan.calmports.service

import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingTest {
    private fun of(left: Int, top: Int, right: Int, bottom: Int) = Floating.of(left, top, right, bottom, 1080, 2400)

    @Test
    fun bubblesAtEitherEdge() {
        assertEquals(Floating.BubbleLeft, of(0, 500, 160, 670))
        assertEquals(Floating.BubbleRight, of(920, 1200, 1080, 1370))
        assertEquals(Floating.BubbleLeft, of(0, 500, 110, 670)) // hanging off the edge
    }

    @Test
    fun openBubbleOrShade() {
        assertEquals(Floating.Open, of(0, 0, 1080, 2400))
    }

    @Test
    fun barsAndGestureStripsAreNotBubbles() {
        assertEquals(Floating.None, of(0, 0, 1080, 130))
        assertEquals(Floating.None, of(0, 2270, 1080, 2400))
        assertEquals(Floating.None, of(0, 200, 60, 2200))
        assertEquals(Floating.None, of(400, 900, 560, 1060)) // mid-screen
    }

    @Test
    fun zeroAndInvertedBoundsAreNone() {
        assertEquals(Floating.None, Floating.of(0, 0, 0, 0, 0, 0))
        assertEquals(Floating.None, Floating.of(0, 500, 0, 670, 1080, 2400))
        assertEquals(Floating.None, Floating.of(200, 500, 100, 670, 1080, 2400))
    }
}
