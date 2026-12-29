package com.rohan.calmports.agents

import com.rohan.calmports.memo.MemoParser
import com.rohan.calmports.memo.Place
import com.rohan.calmports.vault.InboxCard

/** Giving Inbox cards to an agent: what it is told, and the job that comes of it. */
object HandOver {
    /** A link's description can be a whole article. This much says what it is. */
    private const val ABOUT = 1_500

    private fun content(c: InboxCard): String =
        if (c.url.isEmpty()) c.words.trim()
        // Many of these pages can't be read without an account, so what is known here goes along.
        else listOf(if (c.named) c.title else "", c.about.take(ABOUT), c.url).filter { it.isNotBlank() }.joinToString("\n")

    /** [ask] is what to do with them, in your words. Without it, a memo is sent just as it is. */
    fun message(cards: List<InboxCard>, ask: String): String {
        val one = cards.singleOrNull()
        val what = if (one != null) content(one) else cards.withIndex().joinToString("\n\n") { (i, c) -> "${i + 1}. ${content(c)}" }
        return when {
            ask.isNotBlank() -> "${ask.trim()}\n\n$what"
            one != null && one.url.isEmpty() -> MemoParser.message(what)
            else -> what
        }
    }

    /** What goes along with a file. Its made-up name says nothing. */
    fun beside(card: InboxCard, ask: String): String = listOf(ask.trim(), if (card.wordless) "" else card.words.trim()).filter { it.isNotEmpty() }.joinToString("\n\n")

    fun title(cards: List<InboxCard>, ask: String): String =
        ask.trim().ifEmpty { cards.singleOrNull()?.title.orEmpty() }.let { if (it.isEmpty()) "${cards.size} things from your Inbox" else MemoParser.title(it) }

    fun start(jobs: List<AgentJob>, to: Agent, title: String, message: String, id: Long): List<AgentJob> =
        listOf(AgentJob(id, Place.of(to), title, message, JobState.Queued, createdAt = id)) + jobs

    /** Sends into a chat that is already there. */
    fun carryOn(jobs: List<AgentJob>, id: Long, message: String): List<AgentJob> =
        jobs.map { if (it.id == id) it.copy(message = message, follow = true, state = JobState.Queued, info = "") else it }

    /** Takes back what has not gone yet. [before] is the job as it was, when it carried on a chat. Null once it is too late. */
    fun takeBack(jobs: List<AgentJob>, id: Long, before: AgentJob?): List<AgentJob>? =
        if (jobs.none { it.id == id && it.state == JobState.Queued }) null else jobs.mapNotNull { if (it.id == id) before else it }

    /** What to say once they went, or did not. */
    fun report(jobs: List<AgentJob>): String {
        val (went, stuck) = jobs.partition { it.state == JobState.Sent || it.state == JobState.Answered }
        fun names(of: List<AgentJob>) = of.map { it.place.label }.distinct().joinToString(" and ")
        return when {
            jobs.isEmpty() -> ""
            stuck.isEmpty() -> "Sent to ${names(went)}"
            else -> "Check ${names(stuck)}: see Messages, Agents"
        }
    }
}
