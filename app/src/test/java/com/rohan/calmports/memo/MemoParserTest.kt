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
        assertTrue(MemoParser.clear(parse("Remind me to email Dr. Lee tomorrow")))
        assertTrue(MemoParser.clear(parse("Buy milk. Call mom tomorrow")))
        assertFalse(MemoParser.clear(parse("Buy milk. Ask Claude to plan the page")))
        assertFalse(MemoParser.clear(parse("Something about dots breathing")))
        assertFalse(MemoParser.clear(parse("Lunch with Sam on Friday at noon")))
        assertFalse(MemoParser.clear(emptyList()))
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

    private val shop = NoteName("Keep/g.md", "Groceries", list = true)
    private val clinic = NoteName("Keep/c.md", "SEVA clinic")
    private val notes = listOf(shop, clinic, NoteName("Keep/t1.md", "Trip"), NoteName("Keep/t2.md", "Trips"), NoteName("Keep/n.md", "Notes"))

    @Test fun aNoteYouNameIsWhereItGoes() {
        fun said(s: String) = MemoParser.toNote(s, notes)?.let { it.first.name to it.second }
        assertEquals("Groceries" to "Eggs", said("Add eggs to Groceries"))
        assertEquals("Groceries" to "Eggs", said("please add eggs to my grocery list."))
        assertEquals("Groceries" to "Eggs and milk", said("add to groceries eggs and milk"))
        assertEquals("Groceries" to "Eggs\nMilk\nRice", said("Add eggs, milk and rice to the groceries note in Keep"))
        assertEquals("Groceries" to "Oat milk", said("Groceries: oat milk"))
        assertEquals("SEVA clinic" to "Talk to Mary, then Sam", said("put talk to Mary, then Sam in SEVA clinic"))
        // Two notes could be meant, or none.
        for (no in listOf("add Rome to trip", "add eggs to the basket", "add eggs to notes", "Buy groceries", "Go to groceries", "add groceries", "todo: eggs")) assertNull(no, said(no))
    }

    @Test fun aNamedNoteIsSavedWithoutChecking() {
        val p = MemoParser.parse("Add eggs to Groceries. Remind me to call mom tomorrow", phone, today, notes = notes)
        assertEquals(listOf(shop, null), p.map { it.into })
        assertEquals(listOf(Place.Kula, Place.Todo), p.map { it.place })
        assertTrue(MemoParser.clear(p))
        assertFalse(MemoParser.clear(MemoParser.parse("Add eggs to the basket", phone, today, notes = notes)))
        assertEquals(Place.Todo, MemoParser.parse("Remind me to add eggs to Groceries", phone, today, notes = notes).single().place)
        assertEquals(Place.Claude, MemoParser.parse("Ask Claude to add eggs to Groceries", phone, today, notes = notes).single().place)
    }

    @Test fun rewordingAToDoKeepsWhatItAlreadyHas() {
        fun re(raw: String, old: String, new: String, done: Boolean = false) = MemoParser.reworded(raw, old, new, "2026-12-20", "2026-12-24", done)
        // Moved to another day since: that day stays.
        assertEquals("Buy milk 📅 2026-12-30 [list:: st]", re("Buy mlk 📅 2026-12-30 [list:: st]", "Remind me to buy mlk tomorrow", "Remind me to buy milk tomorrow"))
        assertEquals("Buy milk 📅 2026-12-25", re("Buy milk 📅 2026-12-21", "buy milk tomorrow", "buy milk friday"))
        assertEquals("Buy milk", re("Buy milk 📅 2026-12-21", "buy milk tomorrow", "buy milk"))
        assertEquals("Buy milk 📅 2026-12-21 [at:: 17:00]", re("Buy milk 📅 2026-12-21 [at:: 15:00]", "buy milk tomorrow at 3pm", "buy milk tomorrow at 5pm"))
        assertEquals("Buy oat milk ✅ 2026-12-22", re("Buy milk ✅ 2026-12-22", "buy milk", "buy oat milk", done = true))
        assertNull(re("Something else", "buy milk", "buy oat milk"))
    }

    @Test fun yourToDoListIsToDoEvenIfANoteIsCalledThat() {
        val all = notes + NoteName("Keep/td.md", "To do list", list = true)
        for (s in listOf("Add milk to my to-do list", "put milk on the to do list", "add milk to my todo")) {
            val p = MemoParser.parse(s, phone, today, notes = all).single()
            assertEquals(s, Place.Todo, p.place)
            assertNull(s, p.into)
            assertEquals(s, "Milk", MemoParser.todo(p.text, today).title)
        }
        assertEquals("To do list", MemoParser.toNote("add milk to my to do list in Keep", all)?.first?.name)
        assertEquals("To do list", MemoParser.toNote("add milk to the to do list note", all)?.first?.name)
        assertNull(MemoParser.toNote("To do: milk", all))
    }
}
