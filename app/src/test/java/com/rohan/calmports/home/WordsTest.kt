package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Test

class WordsTest {
    private fun words(vararg lines: String) = Words.of(lines.map { it to 1.5 })

    @Test fun aLineWrittenBeforeIsFinishedOnceAWordIsThere() {
        val w = words("Call mom about the New Orleans trip", "Pick up scrubs from the cleaner")
        assertEquals("mom about the New Orleans trip", w.rest("call "))
        assertEquals("om about the New Orleans trip", w.rest("Call m"))
        // One letter in a word is too little to go on.
        assertEquals("", w.rest("p"))
    }

    @Test fun somethingSaidAgainAndAgainComesUpSooner() {
        val often = Words.of(listOf("Water the plants" to 3.0, "Watch the renal lecture" to 1.5))
        assertEquals("er the plants", often.rest("wat"))
    }

    @Test fun habitsCarryIntoNewSentences() {
        val w = words("Email Dr. Sackett about the draft", "ask Dr. Sackett about the figures", "Lunch with Dr. Sackett")
        assertEquals("ackett", w.rest("I should thank Dr. S").take(6))
        assertEquals("orrow", w.rest("finish the slides tom"))
    }

    @Test fun twoLikelyEndingsMeanNoGuess() {
        val w = words("buy milk", "buy eggs", "buy bread")
        assertEquals("", w.rest("buy "))
        assertEquals("ggs", w.rest("buy e"))
    }

    @Test fun onlyTheLineBeingWrittenCounts() {
        val w = words("Call mom about the trip")
        assertEquals("mom about the trip", w.rest("Done with that. Call "))
        assertEquals("mom about the trip", w.rest("first thing\ncall "))
        assertEquals("", w.rest("Done with that. "))
    }

    @Test fun capitalsAreThoseOfTheWordNotOfTheLine() {
        val w = words("Review cardiology notes", "send Kiana the photos", "Send Kiana the address")
        assertEquals("iew", w.rest("please rev").take(3))
        assertEquals("a", w.rest("with Kia").drop(1))
        assertEquals("Kiana the", w.rest("please send "))
    }

    @Test fun privateLinesAreNotLearned() {
        assertEquals(
            listOf("Buy stamps"),
            Words.sentences("My password is swordfish. Buy stamps. See https://a.org/x\ncall 630 555 0101\nwrite sam@a.org\nmember 1234567"),
        )
    }

    @Test fun nothingKnownSaysNothing() {
        for (t in listOf("", " ", "a", "zzz", "call  ", "\n", "...", "🎉")) assertEquals(t, "", Words.EMPTY.rest(t))
    }

    @Test fun theLeadInASearchIsNotPartOfTheLine() {
        assertEquals("call mum", Suggest.body("todo call mum"))
        assertEquals("milk", Suggest.body("+ milk"))
        assertEquals("notebook", Suggest.body("notebook"))
    }
}
