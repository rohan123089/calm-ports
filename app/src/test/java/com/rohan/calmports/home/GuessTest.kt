package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuessTest {
    private val today = "2026-12-20"
    private fun guess(s: String) = ActionParser.guess(s, today)

    @Test fun thingsToDo() {
        assertEquals(QuickAction.Todo("buy milk", "", ""), guess("buy milk"))
        assertEquals(QuickAction.Todo("call mum", "2026-12-21", "17:00"), guess("call mum tomorrow at 5pm"))
        assertEquals(QuickAction.Todo("pack bags", "", ""), guess("remind me to pack bags"))
        assertEquals(QuickAction.Todo("dentist appointment", "2026-12-21", ""), guess("dentist appointment tomorrow"))
    }

    @Test fun linksAndLongThoughts() {
        assertEquals(QuickAction.Read("https://example.com/a"), guess("https://example.com/a"))
        assertEquals(QuickAction.Note("poster idea with the tongue muscle pictures"), guess("poster idea with the tongue muscle pictures"))
    }

    @Test fun searchesAreLeftAlone() {
        for (s in listOf("", "cam", "call", "orthostatic hypotension", "weather tomorrow", "weather in chicago on friday night", "what is the dose of ibuprofen", "is it open today?", "nba today"))
            assertNull(s, guess(s))
    }

    @Test fun typedCommandsStayCommands() = assertNull(guess("todo buy milk"))
}
