package com.rohan.calmports.agents

import com.rohan.calmports.memo.MemoParser
import com.rohan.calmports.memo.Part
import com.rohan.calmports.memo.Place
import org.json.JSONArray
import org.json.JSONObject

enum class JobState {
    /** Waiting for the job in [AgentJob.after] to finish. */
    Waiting,
    /** The one before it finished. It starts when you say so, because starting takes over the screen. */
    Ready,
    Queued,
    Sending,
    Sent,
    /** The app sent a notification after this job went out. */
    Answered,
    Stuck,
    /** Something for you to finish by hand, such as picking the time of an event. */
    Yours,
    Done,
}

/** One thing handed over. [anchor] is the last message that was really sent, used to recognise the chat again. */
data class AgentJob(
    val id: Long,
    val place: Place,
    val title: String,
    val message: String,
    val state: JobState,
    val after: Long? = null,
    /** Send into the chat this job already has, not a new one. */
    val follow: Boolean = false,
    val anchor: String = "",
    val info: String = "",
    val createdAt: Long = 0,
    val sentAt: Long = 0,
    val noteKey: String = "",
    val notedAt: Long = 0,
)

object JobLogic {
    const val UNSURE = "It may already have been sent. Look in the app before sending again."
    private const val KEEP = 80
    private const val KEEP_DONE = 30

    val needsYou = setOf(JobState.Ready, JobState.Answered, JobState.Stuck, JobState.Yours)
    fun waitingForYou(jobs: List<AgentJob>) = jobs.count { it.state in needsYou }

    /** Turns the approved pieces into jobs. Pieces for an agent that isn't ready are kept, so the rest can go. */
    fun fromParts(parts: List<Part>, ready: Set<Agent>, why: (Agent) -> String, firstId: Long, now: Long): List<AgentJob> {
        val made = arrayOfNulls<AgentJob>(parts.size)
        // A piece that carries on a chat reuses that chat's job.
        val ids = parts.map { it.chat }.toMutableList()
        parts.forEachIndexed { i, p ->
            val agent = p.place.agent ?: return@forEachIndexed
            if (p.chat != null) return@forEachIndexed
            val before = p.after?.let { ids.getOrNull(it) }
            ids[i] = firstId + i
            made[i] = AgentJob(
                id = firstId + i, place = p.place,
                title = MemoParser.title(p.text), message = MemoParser.message(p.text),
                state = when {
                    agent !in ready -> JobState.Stuck
                    before != null -> JobState.Waiting
                    else -> JobState.Queued
                },
                after = before,
                info = if (agent !in ready) why(agent) else "",
                createdAt = now,
            )
        }
        return made.filterNotNull()
    }

    fun next(jobs: List<AgentJob>): AgentJob? = jobs.filter { it.state == JobState.Queued }.minByOrNull { it.id }

    /** Marks a job done and lets the ones waiting for it be started. */
    fun finish(jobs: List<AgentJob>, id: Long): List<AgentJob> = jobs.map {
        when {
            it.id == id -> it.copy(state = JobState.Done, info = "")
            it.after == id && it.state == JobState.Waiting -> it.copy(state = JobState.Ready)
            else -> it
        }
    }

    /** Takes a job off the list. Anything waiting for it can be started instead of waiting for ever. */
    fun drop(jobs: List<AgentJob>, id: Long): List<AgentJob> =
        finish(jobs, id).filterNot { it.id == id }.map { if (it.after == id) it.copy(after = null) else it }

    fun result(job: AgentJob, r: RunResult, now: Long): AgentJob = when (r.outcome) {
        Outcome.Sent -> job.copy(
            state = JobState.Sent, sentAt = now, anchor = job.message, noteKey = "", notedAt = 0,
            info = if (!job.follow && !r.newChat && job.place != Place.Instinct) "It found no New chat button, so this went to the chat that was open." else "",
        )
        // The message may be out there, so treat it as sent for recognising the chat, but never resend by itself.
        Outcome.Unconfirmed -> job.copy(state = JobState.Stuck, sentAt = now, anchor = job.message, info = UNSURE)
        else -> job.copy(state = JobState.Stuck, info = r.outcome.words + ".")
    }

    /** Which job a notification belongs to: the only one out with that agent, or the one whose words it shares. */
    fun match(jobs: List<AgentJob>, agent: Agent, at: Long, words: String): AgentJob? {
        val out = jobs.filter {
            it.place.agent == agent && it.state in setOf(JobState.Sent, JobState.Answered) && at > it.sentAt && at > it.notedAt
        }
        if (out.size <= 1) return out.firstOrNull()
        val said = tokens(words)
        val scored = out.map { it to tokens(it.title + " " + it.message).count(said::contains) }.sortedByDescending { it.second }
        return scored[0].takeIf { it.second > 0 && it.second > scored[1].second }?.first
    }

    private fun tokens(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 3 }.toSet()

    /** After a restart: a send that was cut off may or may not have gone. */
    fun recover(jobs: List<AgentJob>) = jobs.map { if (it.state == JobState.Sending) it.copy(state = JobState.Stuck, info = UNSURE) else it }

    fun trim(jobs: List<AgentJob>): List<AgentJob> {
        val done = jobs.filter { it.state == JobState.Done }.sortedByDescending { it.id }.drop(KEEP_DONE).map { it.id }.toSet()
        return jobs.filterNot { it.id in done }.sortedByDescending { it.id }.let { all ->
            if (all.size <= KEEP) all else all.filter { it.state != JobState.Done } + all.filter { it.state == JobState.Done }.take(maxOf(0, KEEP - all.count { it.state != JobState.Done }))
        }
    }

    fun encode(jobs: List<AgentJob>): String = JSONArray().apply {
        jobs.forEach { j ->
            put(
                JSONObject().put("id", j.id).put("place", j.place.name).put("title", j.title).put("message", j.message)
                    .put("state", j.state.name).put("after", j.after ?: JSONObject.NULL).put("follow", j.follow)
                    .put("anchor", j.anchor).put("info", j.info).put("createdAt", j.createdAt).put("sentAt", j.sentAt)
                    .put("noteKey", j.noteKey).put("notedAt", j.notedAt),
            )
        }
    }.toString()

    fun decode(raw: String?): List<AgentJob> {
        val array = runCatching { JSONArray(raw.orEmpty()) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                AgentJob(
                    id = o.getLong("id"), place = Place.valueOf(o.getString("place")), title = o.getString("title"),
                    message = o.getString("message"), state = JobState.valueOf(o.getString("state")),
                    after = if (o.isNull("after")) null else o.getLong("after"), follow = o.optBoolean("follow"),
                    anchor = o.optString("anchor"), info = o.optString("info"), createdAt = o.optLong("createdAt"),
                    sentAt = o.optLong("sentAt"), noteKey = o.optString("noteKey"), notedAt = o.optLong("notedAt"),
                )
            }.getOrNull()
        }
    }
}
