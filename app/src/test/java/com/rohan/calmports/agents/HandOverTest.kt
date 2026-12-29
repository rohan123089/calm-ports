package com.rohan.calmports.agents

import com.rohan.calmports.memo.Place
import com.rohan.calmports.vault.InboxCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HandOverTest {
    private fun memo(words: String) = InboxCard("Inbox/$words.md", words, words)
    private val link = InboxCard("Inbox/l.md", "Lemon pasta", "https://a.com/p", url = "https://a.com/p", about = "Ten minutes, one pan")

    @Test fun saysWhatIsOnTheCard() {
        assertEquals("Plan the quiz page", HandOver.message(listOf(memo("Have Claude plan the quiz page")), ""))
        assertEquals("Make it shorter\n\nHave Claude plan it", HandOver.message(listOf(memo("Have Claude plan it")), " Make it shorter "))
        assertEquals("Lemon pasta\nTen minutes, one pan\nhttps://a.com/p", HandOver.message(listOf(link), ""))
        assertEquals("https://a.com/p", HandOver.message(listOf(link.copy(named = false, about = "")), ""))
        assertEquals("Group these\n\n1. Oat milk\n\n2. Lemon pasta\nTen minutes, one pan\nhttps://a.com/p", HandOver.message(listOf(memo("Oat milk"), link), "Group these"))
    }

    @Test fun aFilesMadeUpNameIsNotSaid() {
        val file = memo("PDF file").copy(file = "Inbox/a/file.pdf", wordless = true)
        assertEquals("", HandOver.beside(file, ""))
        assertEquals("Summarize", HandOver.beside(file, "Summarize"))
        assertEquals("Summarize\n\nRenal slides", HandOver.beside(file.copy(words = "Renal slides", wordless = false), "Summarize"))
    }

    @Test fun titles() {
        assertEquals("Oat milk", HandOver.title(listOf(memo("Oat milk")), ""))
        assertEquals("Group these", HandOver.title(listOf(memo("Oat milk"), link), "Group these"))
        assertEquals("2 things from your Inbox", HandOver.title(listOf(memo("Oat milk"), link), ""))
    }

    @Test fun canBeTakenBackUntilItGoes() {
        val old = AgentJob(1, Place.Claude, "Quiz", "Plan it", JobState.Answered, anchor = "Plan it")
        val fresh = HandOver.start(listOf(old), Agent.ChatGpt, "Milk", "Oat milk", 2)
        assertEquals(Place.ChatGpt, JobLogic.next(fresh)?.place)
        assertEquals(listOf(old), HandOver.takeBack(fresh, 2, null))
        assertNull(HandOver.takeBack(fresh.map { it.copy(state = JobState.Sending) }, 2, null))
        val on = HandOver.carryOn(listOf(old), 1, "And this")
        assertEquals(true, on.single().follow)
        // The chat is still recognised by what was last really sent.
        assertEquals("Plan it", on.single().anchor)
        assertEquals(listOf(old), HandOver.takeBack(on, 1, old))
    }

    @Test fun saysHowItWent() {
        val a = AgentJob(1, Place.Claude, "a", "a", JobState.Sent)
        val b = AgentJob(2, Place.ChatGpt, "b", "b", JobState.Stuck)
        assertEquals("Sent to Claude", HandOver.report(listOf(a, a.copy(id = 3))))
        assertEquals("Check ChatGPT: see Messages, Agents", HandOver.report(listOf(a, b)))
        assertEquals("", HandOver.report(emptyList()))
    }
}
