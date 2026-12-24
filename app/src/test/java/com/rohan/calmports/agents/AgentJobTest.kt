package com.rohan.calmports.agents

import com.rohan.calmports.memo.MemoParser
import com.rohan.calmports.memo.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AgentJobTest {
    private val ready = Agent.entries.toSet() - Agent.ChatGpt
    private fun make(memo: String) =
        JobLogic.fromParts(MemoParser.parse(memo, ready, "2026-12-24"), ready, { "Not on this phone." }, 100, 1_000)

    private fun sent(id: Long, title: String, at: Long = 10) =
        AgentJob(id, Place.Claude, title, title, JobState.Sent, anchor = title, sentAt = at)

    @Test fun oneMissingAgentDoesNotHoldTheRest() {
        val jobs = make("Ask ChatGPT to check the plan. Ask Claude to tidy my notes. Buy milk")
        assertEquals(listOf(JobState.Stuck, JobState.Queued), jobs.map { it.state })
        assertEquals("Not on this phone.", jobs[0].info)
    }

    @Test fun linkedJobWaitsThenAsksToStart() {
        val jobs = make("Ask Claude to plan the page, then have Antigravity build it")
        assertEquals(listOf(JobState.Queued, JobState.Waiting), jobs.map { it.state })
        assertEquals(jobs[0].id, jobs[1].after)
        assertEquals(JobState.Ready, JobLogic.finish(jobs, jobs[0].id)[1].state)
        val left = JobLogic.drop(jobs, jobs[0].id).single()
        assertEquals(JobState.Ready, left.state)
        assertNull(left.after)
    }

    @Test fun sendsInTheOrderYouSaidThem() = assertEquals("Plan it", JobLogic.next(make("Ask Claude to plan it. Ask Instinct to book it").reversed())?.title)

    @Test fun neverResendsWhenUnsure() {
        val job = make("Ask Claude to plan it")[0]
        val r = JobLogic.result(job, RunResult(Outcome.Unconfirmed, true), 5)
        assertEquals(JobState.Stuck, r.state)
        assertEquals(JobLogic.UNSURE, r.info)
        assertEquals(JobState.Stuck, JobLogic.recover(listOf(job.copy(state = JobState.Sending)))[0].state)
    }

    @Test fun matchesNotifications() {
        val quiz = sent(1, "Plan the quiz page")
        val paper = sent(2, "Shorten the paper intro")
        assertEquals(1L, JobLogic.match(listOf(quiz), Agent.Claude, 20, "")?.id)
        assertNull(JobLogic.match(listOf(quiz), Agent.Claude, 5, ""))
        assertNull(JobLogic.match(listOf(quiz), Agent.Instinct, 20, ""))
        assertNull(JobLogic.match(listOf(quiz, paper), Agent.Claude, 20, "Claude has replied"))
        assertEquals(2L, JobLogic.match(listOf(quiz, paper), Agent.Claude, 20, "Your paper intro is shorter now")?.id)
    }

    @Test fun survivesARestart() {
        val jobs = make("Ask Claude to plan \u201Cthe page\u201D, then have Antigravity build it")
        assertEquals(jobs, JobLogic.decode(JobLogic.encode(jobs)))
        assertTrue(JobLogic.decode("nonsense").isEmpty())
        assertTrue(JobLogic.decode(null).isEmpty())
    }
}
