package com.rohan.calmports.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class FavoritesTest {
    private val installed = setOf("phone", "sms", "cam", "a", "b", "c", "d", "e")

    @Test fun seedKeepsPhoneMessagesAndCameraWithinSix() {
        val seeded = Favorites.seed("phone", "sms", listOf("a", "b", "c", "d", "e", "gone"), "cam", installed)
        assertEquals(listOf("phone", "sms", "a", "b", "c", "cam"), seeded)
    }

    @Test fun toggleStopsAtSixAndMoveStaysInRange() {
        val six = listOf("1", "2", "3", "4", "5", "6")
        assertEquals(six, Favorites.toggle(six, "7"))
        assertEquals(listOf("2", "3", "4", "5", "6"), Favorites.toggle(six, "1"))
        assertEquals(listOf("2", "1"), Favorites.move(listOf("1", "2"), "2", -1))
        assertEquals(listOf("1", "2"), Favorites.move(listOf("1", "2"), "1", -1))
    }
}
