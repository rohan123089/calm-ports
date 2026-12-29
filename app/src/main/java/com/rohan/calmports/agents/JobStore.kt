package com.rohan.calmports.agents

import android.content.Context
import com.rohan.calmports.service.CalmService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether calm ports can hand work to an agent right now, and if not, why. */
enum class Readiness(val words: String) {
    Ready("Ready"),
    Missing("Not on this phone"),
    NoAccess("Turn on Screen access for calm ports"),
    SignedOut("Signed out. Open it to sign in"),
}

/** Agent jobs, kept in the app's private storage so they survive a restart. */
object JobStore {
    private const val PREFS = "calm_jobs"
    private var app: Context? = null

    private val _jobs = MutableStateFlow<List<AgentJob>>(emptyList())
    val jobs: StateFlow<List<AgentJob>> = _jobs.asStateFlow()

    /** How the last sending from the Inbox went, until the Inbox has said so. */
    val report = MutableStateFlow("")

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun load(context: Context) {
        if (app != null) return
        app = context.applicationContext
        _jobs.value = JobLogic.recover(JobLogic.decode(prefs(context).getString("jobs", null)))
    }

    @Synchronized
    fun update(change: (List<AgentJob>) -> List<AgentJob>) {
        val next = JobLogic.trim(change(_jobs.value))
        _jobs.value = next
        app?.let { prefs(it).edit().putString("jobs", JobLogic.encode(next)).apply() }
    }

    fun edit(id: Long, change: (AgentJob) -> AgentJob) = update { all -> all.map { if (it.id == id) change(it) else it } }
    fun job(id: Long): AgentJob? = _jobs.value.firstOrNull { it.id == id }

    /** Always larger than any id in use, so newer jobs sort first. */
    fun newId(): Long = maxOf(System.currentTimeMillis(), (_jobs.value.maxOfOrNull { it.id } ?: 0) + 1)

    /** A memo that was typed or heard but never sent. */
    fun draft(context: Context): String = prefs(context).getString("draft", "").orEmpty()
    fun saveDraft(context: Context, text: String) = prefs(context).edit().putString("draft", text).apply()

    fun signedOut(context: Context, agent: Agent, out: Boolean) {
        val now = prefs(context).getStringSet("signed_out", null).orEmpty()
        prefs(context).edit().putStringSet("signed_out", if (out) now + agent.name else now - agent.name).apply()
    }

    fun readiness(context: Context): Map<Agent, Readiness> {
        val there = Agents.onPhone(context)
        val out = prefs(context).getStringSet("signed_out", null).orEmpty()
        return Agent.entries.associateWith {
            when {
                it !in there -> Readiness.Missing
                CalmService.instance == null -> Readiness.NoAccess
                it.name in out -> Readiness.SignedOut
                else -> Readiness.Ready
            }
        }
    }

    /** An agent's app posted a notification. Only its time and key are kept with the job. */
    fun noted(agent: Agent, key: String, at: Long, running: Boolean, words: String) {
        if (running) return
        val job = JobLogic.match(_jobs.value, agent, at, words) ?: return
        edit(job.id) { it.copy(state = JobState.Answered, noteKey = key, notedAt = at) }
    }
}
