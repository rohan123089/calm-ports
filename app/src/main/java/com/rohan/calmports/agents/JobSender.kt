package com.rohan.calmports.agents

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import com.rohan.calmports.MainActivity
import com.rohan.calmports.service.CalmService
import kotlinx.coroutines.CancellationException

/** Works through the queued jobs one after another, then comes back to calm ports. */
object JobSender {
    /** False if it could not start, in which case the jobs say why. [inbox] comes back to the Inbox instead of Home. */
    fun start(context: Context, inbox: Boolean = false): Boolean {
        val service = CalmService.instance
        if (service == null) {
            JobStore.update { all ->
                all.map { if (it.state == JobState.Queued) it.copy(state = JobState.Stuck, info = Readiness.NoAccess.words + ".") else it }
            }
            return false
        }
        val apps = Agents.onPhone(context)
        return AgentRunner.launch(service) {
            val total = JobStore.jobs.value.count { it.state == JobState.Queued }
            var at = 0
            val banner = Banner(service)
            var stayed = true
            val tried = ArrayList<Long>()
            try {
                while (stayed) {
                    val job = JobLogic.next(JobStore.jobs.value) ?: break
                    tried += job.id
                    val agent = job.place.agent
                    val app = agent?.let(apps::get)
                    if (agent == null || app == null) {
                        JobStore.edit(job.id) { it.copy(state = JobState.Stuck, info = Readiness.Missing.words + ".") }
                        continue
                    }
                    at++
                    banner.show("Sending $at of ${maxOf(at, total)} to ${agent.label}. Tap to stop")
                    JobStore.edit(job.id) { it.copy(state = JobState.Sending, info = "") }
                    AgentRunner.mark(agent)
                    val sending = Sending()
                    try {
                        val r = AgentRunner.send(service, app, job.message, sameChat = job.follow, noteKey = job.noteKey, anchor = job.anchor, sending)
                        JobStore.edit(job.id) { JobLogic.result(it, r, System.currentTimeMillis()) }
                        if (r.outcome == Outcome.SignedOut) JobStore.signedOut(context, agent, true)
                        if (r.outcome == Outcome.Sent) JobStore.signedOut(context, agent, false)
                        if (r.outcome == Outcome.Left) stayed = false
                    } catch (e: CancellationException) {
                        JobStore.edit(job.id) {
                            it.copy(state = JobState.Stuck, info = if (sending.tapped) JobLogic.UNSURE else "Stopped before it was sent.")
                        }
                        throw e
                    }
                }
            } finally {
                banner.hide()
                hold("Stopped before it was sent.")
            }
            if (stayed && inbox) JobStore.report.value = HandOver.report(JobStore.jobs.value.filter { it.id in tried })
            if (stayed) runCatching {
                service.startActivity(
                    Intent(service, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(MainActivity.EXTRA_INBOX, inbox),
                )
            }
        }
    }

    /** Keeps everything that hasn't gone yet, without sending it. */
    fun hold(why: String) = JobStore.update { all ->
        all.map { if (it.state == JobState.Queued) it.copy(state = JobState.Stuck, info = why) else it }
    }

    /** A small line at the top while the real apps are in front, so it's clear who is doing the typing. */
    private class Banner(private val service: CalmService) {
        private val windows = service.getSystemService(WindowManager::class.java)
        private var view: TextView? = null

        fun show(words: String) {
            view?.let { it.text = words; return }
            val px = service.resources.displayMetrics.density
            val line = TextView(service).apply {
                text = words
                textSize = 14f
                setTextColor(0xFFE6E6E6.toInt())
                setBackgroundColor(0xFF000000.toInt())
                gravity = Gravity.CENTER
                setPadding((24 * px).toInt(), (14 * px).toInt(), (24 * px).toInt(), (14 * px).toInt())
                setOnClickListener { AgentRunner.cancel() }
            }
            val at = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.OPAQUE,
            ).apply { gravity = Gravity.TOP }
            if (runCatching { windows.addView(line, at) }.isSuccess) view = line
        }

        fun hide() {
            view?.let { runCatching { windows.removeView(it) } }
            view = null
        }
    }
}
