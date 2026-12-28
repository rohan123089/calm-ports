package com.rohan.calmports.memo

import com.rohan.calmports.agents.Agent
import com.rohan.calmports.agents.AgentJob
import com.rohan.calmports.agents.JobState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoParserTest {
    private val today = "2026-12-24"
    private val all = Agent.entries.toSet()
    private val phone = all - Agent.ChatGpt
    private fun parse(s: String, jobs: List<AgentJob> = emptyList(), ready: Set<Agent> = phone) = MemoParser.parse(s, ready, today, jobs)
    private fun places(s: String) = parse(s).map { it.place }

    @Test fun splitsABigMemo() {
        val p = parse("Have Claude plan the agents page, then have Antigravity build it and get Instinct to find a dinner table for Friday and remind me to pack my charger")
        assertEquals(listOf(Place.Claude, Place.Antigravity, Place.Instinct, Place.Todo), p.map { it.place })
        assertEquals(0, p[1].after)
        assertNull(p[2].after)
        assertEquals(listOf("Plan the agents page", "Build it", "Find a dinner table for Friday"), p.take(3).map { MemoParser.message(it.text) })
        assertEquals("Pack my charger", MemoParser.todo(p[3].text, today).title)
    }

    @Test fun keepsTitlesWithFullStopsTogether() = assertEquals(1, parse("Remind me to email Dr. Lee").size)

    @Test fun sendsOneThingToTwoAgents() {
        val p = parse("Ask Claude and Instinct which name is better")
        assertEquals(listOf(Place.Claude, Place.Instinct), p.map { it.place })
        assertEquals("Which name is better", MemoParser.message(p[0].text))
    }

    @Test fun usesOneAgentForEverything() {
        assertEquals(listOf(Place.Claude, Place.Claude), places("Use Claude for everything. Plan the quiz page. Fix the login bug"))
        assertEquals(listOf(Place.Antigravity, Place.Antigravity, Place.Todo), places("Antigravity, fix the login bug. Then check the links. Remind me to pack"))
    }

    @Test fun picksByTheKindOfWork() {
        val p = parse("Fix the broken links on the site. Plan the quiz screen. Book a table for two. Something about dots breathing")
        assertEquals(listOf(Place.Antigravity, Place.Claude, Place.Instinct, Place.Kula), p.map { it.place })
        assertTrue(p.take(3).all { it.picked })
        assertTrue(p[3].unsure)
    }

    @Test fun savesOnlyClearTodosWithoutChecking() {
        assertTrue(MemoParser.onlyTodos(parse("Remind me to email Dr. Lee tomorrow")))
        assertTrue(MemoParser.onlyTodos(parse("Buy milk. Call mom tomorrow")))
        assertFalse(MemoParser.onlyTodos(parse("Buy milk. Ask Claude to plan the page")))
        assertFalse(MemoParser.onlyTodos(parse("Something about dots breathing")))
        assertFalse(MemoParser.onlyTodos(parse("Lunch with Sam on Friday at noon")))
        assertFalse(MemoParser.onlyTodos(emptyList()))
    }

    @Test fun neverPicksAnAgentThatIsNotReady() =
        assertFalse(parse("Plan the quiz screen", ready = setOf(Agent.Instinct)).any { it.place.agent != null })

    @Test fun ordinaryThingsStayYours() {
        assertEquals(listOf(Place.Todo), places("Buy milk"))
        assertEquals(listOf(Place.Todo), places("Call mom tomorrow"))
        assertEquals(listOf(Place.Todo), places("I need to fix the sink"))
        assertEquals(listOf(Place.Calendar), places("Lunch with Sam on Friday at noon"))
        assertEquals(listOf(Place.Read), places("Read later https://example.com/a"))
    }

    @Test fun hearsCloudAsClaude() {
        assertEquals(listOf(Place.Claude), places("Ask cloud to summarize the renal lecture"))
        assertEquals("Summarize the renal lecture", MemoParser.message(parse("Ask cloud to summarize the renal lecture")[0].text))
        assertEquals(listOf(Place.Todo), places("Buy cloud storage"))
    }

    @Test fun carriesOnAChat() {
        val job = AgentJob(7, Place.Claude, "Plan the quiz page", "x", JobState.Sent, anchor = "x")
        val p = parse("Tell the quiz chat in Claude to make it shorter", listOf(job)).single()
        assertEquals(7L, p.chat)
        assertEquals("Make it shorter", MemoParser.message(p.text))
        assertEquals("paper", parse("Tell the paper chat in Claude to shorten the intro", listOf(job)).single().lostChat)
    }

    @Test fun knowsWhenThereIsNothingToCheck() {
        assertTrue(MemoParser.sure(parse("Ask Claude to plan the page"), phone))
        assertTrue(MemoParser.sure(parse("Remind me to pack"), phone))
        assertFalse(MemoParser.sure(parse("Ask ChatGPT to plan the page"), phone))
        assertFalse(MemoParser.sure(parse("Plan the page"), phone))
        assertFalse(MemoParser.sure(parse("Ask Claude to plan it. Buy milk"), phone))
    }

    @Test fun switchesByVoice() {
        val p = parse("Ask Claude to plan the page. Ask Instinct to book it. Buy milk")
        assertEquals(listOf(Place.Claude, Place.Antigravity, Place.Todo), MemoParser.switch("give the second one to Antigravity", p, phone)?.map { it.place })
        assertEquals(listOf(Place.Instinct, Place.Instinct, Place.Todo), MemoParser.switch("send everything to Instinct", p, phone)?.map { it.place })
        assertNull(MemoParser.switch("give the first one to ChatGPT", p, phone))
        assertNull(MemoParser.switch("hello there", p, phone))
    }

    @Test fun leavingOneOutKeepsTheLinks() {
        val p = parse("Buy milk. Ask Claude to plan it. Then have Antigravity build it")
        assertEquals(1, p[2].after)
        assertEquals(0, MemoParser.without(p, 0)[1].after)
        assertNull(MemoParser.without(p, 1)[1].after)
    }

    @Test fun aPauseOnlySplitsBeforeSomethingNew() {
        assertEquals("plan the quiz page with big buttons", MemoHold.join("plan the quiz page", "with big buttons"))
        assertEquals(2, parse(MemoHold.join("ask Claude to plan the quiz page", "remind me to pack")).size)
    }

    @Test fun readsNoon() {
        val t = MemoParser.todo("Lunch with Sam on Friday at noon", today)
        assertEquals("Lunch with Sam", t.title)
        assertEquals("12:00", t.at)
        assertEquals("2026-12-25", t.due)
    }
}
