package com.rohan.calmports.memo

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.rohan.calmports.agents.Agent
import com.rohan.calmports.agents.AgentActions
import com.rohan.calmports.agents.AgentJob
import com.rohan.calmports.agents.AgentsUi
import com.rohan.calmports.agents.JobState
import com.rohan.calmports.agents.Readiness
import com.rohan.calmports.inbox.InboxActions
import com.rohan.calmports.inbox.InboxContent
import com.rohan.calmports.inbox.InboxUi
import com.rohan.calmports.plan.Choice
import com.rohan.calmports.plan.Template
import com.rohan.calmports.ui.CalmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Taps through Memo on a small phone, where things are most likely not to fit. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-320dpi")
class MemoScreenTest {
    @get:Rule val compose = createComposeRule()
    private val ready = mapOf(
        Agent.Claude to Readiness.Ready, Agent.ChatGpt to Readiness.Missing,
        Agent.Antigravity to Readiness.Ready, Agent.Instinct to Readiness.Ready,
    )
    private val s = MemoState()

    @Composable
    private fun Memo(act: MemoActions = object : MemoActions {}) =
        CalmTheme { MemoContent(s, "", 0f, false, ready, emptyList(), "Next", act, autoFocus = false) }

    @Test fun tapAPlaceThenTapYourPick() {
        s.check(MemoParser.parse("Ask Claude to plan the page. Ask Instinct to book it. Buy milk", ready.filterValues { it == Readiness.Ready }.keys, "2026-12-24"))
        var went = false
        compose.setContent { Memo(object : MemoActions { override fun go() { went = true } }) }
        compose.onNodeWithText("Go").assertIsDisplayed()
        compose.onNodeWithText("Claude").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Antigravity").assertIsDisplayed()
        compose.onNodeWithText("Not on this phone").assertIsDisplayed()
        compose.onNodeWithText("Leave out").assertExists()
        compose.onNodeWithText("Antigravity").performClick()
        compose.waitForIdle()
        assertEquals(listOf(Place.Antigravity, Place.Instinct, Place.Todo), s.parts.map { it.place })
        compose.onNodeWithText("Go").performClick()
        assertEquals(true, went)
    }

    @Test fun changesEveryAgentPartAtOnce() {
        s.check(MemoParser.parse("Ask Claude to plan the page. Ask Instinct to book it. Buy milk", ready.keys, "2026-12-24"))
        compose.setContent { Memo() }
        compose.onNodeWithText("Claude").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Just this part").performClick()
        compose.onNodeWithText("Antigravity").performClick()
        compose.waitForIdle()
        assertEquals(listOf(Place.Antigravity, Place.Antigravity, Place.Todo), s.parts.map { it.place })
    }

    @Test fun fillsATemplateFromTodos() {
        val milk = Choice("Buy milk", "Todo/To-do.md", "Buy milk 📅 2026-12-30")
        val f = Filling(Template(1, "Plan tomorrow", listOf("First", "Then", "Later")), LocalDate.of(2026, 12, 30), listOf(milk, Choice("Call Sam")), listOf("Edema", "", ""))
        s.fill(f)
        var saved = false
        compose.setContent { Memo(object : MemoActions { override fun save() { saved = true } }) }
        compose.onNodeWithText("Save").assertIsDisplayed()
        compose.onNodeWithText("Buy milk").assertDoesNotExist()
        compose.onNodeWithContentDescription("Then").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Buy milk").performClick()
        compose.waitForIdle()
        assertEquals(listOf("Edema", "Buy milk", ""), f.values)
        assertEquals(milk, f.source(1))
        assertEquals(listOf("", "Todo/To-do.md"), f.steps().map { it.rel })
        f.hear("later call mum and then lunch")
        assertEquals(listOf("Edema", "Lunch", "Call mum"), f.values)
        assertEquals(null, f.source(1))
        compose.onNodeWithText("Save").performClick()
        assertEquals(true, saved)
    }

    @Test fun offersTemplatesUntilYouType() {
        s.type("")
        var opened = ""
        compose.setContent { CalmTheme { MemoContent(s, "", 0f, false, ready, emptyList(), "Next", object : MemoActions { override fun template(t: Template) { opened = t.name } }, autoFocus = false, templates = listOf(Template(1, "Plan tomorrow", listOf("First")))) } }
        compose.onNodeWithText("Plan tomorrow").performClick()
        assertEquals("Plan tomorrow", opened)
        s.text = "Buy"
        compose.waitForIdle()
        compose.onNodeWithText("Plan tomorrow").assertDoesNotExist()
    }

    @Test fun typingNeedsWords() {
        s.type("")
        compose.setContent { Memo() }
        compose.onNodeWithText("Let it decide").assertIsDisplayed()
        compose.onNodeWithText("What do you need?").assertIsDisplayed()
        compose.onNodeWithText("Next").assertIsDisplayed()
    }

    @Test fun inboxShowsWhatEachJobNeeds() {
        val jobs = listOf(
            AgentJob(1, Place.Claude, "Plan the page", "Plan the page", JobState.Answered, anchor = "Plan the page", notedAt = 5),
            AgentJob(2, Place.Antigravity, "Build it", "Build it", JobState.Waiting, after = 1),
            AgentJob(3, Place.Instinct, "Book a table", "Book a table", JobState.Done),
        )
        var replied = 0L
        compose.setContent {
            CalmTheme {
                InboxContent(
                    InboxUi(emptyList(), agents = AgentsUi(jobs, ready, mapOf(1L to "Two layouts work. Which one?")), showAgents = true, expandedJob = 1),
                    object : InboxActions {},
                    object : AgentActions { override fun reply(job: AgentJob) { replied = job.id } },
                )
            }
        }
        compose.onNodeWithText("Agents 1").assertIsDisplayed()
        compose.onNodeWithText("Two layouts work. Which one?").assertIsDisplayed()
        compose.onNodeWithText("Reply").performClick()
        assertEquals(1L, replied)
        compose.onAllNodesWithText("Build it")[0].assertExists()
    }
}
