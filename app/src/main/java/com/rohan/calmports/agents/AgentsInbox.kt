package com.rohan.calmports.agents

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.rohan.calmports.inbox.BorderSubtle
import com.rohan.calmports.inbox.BtnStyle
import com.rohan.calmports.inbox.CardBg
import com.rohan.calmports.inbox.PillButton
import com.rohan.calmports.inbox.timeLabel
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.LinkText
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type

data class AgentsUi(
    val jobs: List<AgentJob> = emptyList(),
    val readiness: Map<Agent, Readiness> = emptyMap(),
    /** What each job's notification says, while it is still showing. */
    val said: Map<Long, String> = emptyMap(),
    val notifications: Boolean = true,
    val now: Long = System.currentTimeMillis(),
)

interface AgentActions {
    fun open(job: AgentJob) {}
    fun reply(job: AgentJob) {}
    fun done(job: AgentJob) {}
    fun wasSent(job: AgentJob) {}
    /** Start, try again, or send again. */
    fun send(job: AgentJob) {}
    fun move(job: AgentJob) {}
    fun passOn(job: AgentJob) {}
    fun drop(job: AgentJob) {}
    fun stop() {}
    fun fix(agent: Agent) {}
    fun clearDone() {}
}

object JobWords {
    fun status(j: AgentJob, jobs: List<AgentJob>, now: Long, notifications: Boolean): String = when (j.state) {
        JobState.Waiting -> "After \u201C${jobs.firstOrNull { it.id == j.after }?.title ?: "the one before"}\u201D"
        JobState.Ready -> "Ready to start"
        JobState.Queued -> "Sending in a moment"
        JobState.Sending -> "Sending now"
        JobState.Sent -> "Sent ${timeLabel(j.sentAt, now)}, " + if (notifications) "no notification yet" else "notifications are off"
        JobState.Answered -> "Notified you ${timeLabel(j.notedAt, now)}"
        JobState.Stuck -> "Stuck"
        JobState.Yours -> "Pick a time"
        JobState.Done -> "Done"
    }
}

fun LazyListScope.agentJobs(ui: AgentsUi, expanded: Long?, onExpand: (Long?) -> Unit, act: AgentActions) {
    // Newest memo first, its pieces in the order you said them.
    val all = ui.jobs.sortedWith(compareByDescending<AgentJob> { it.createdAt }.thenBy { it.id })
    val needs = all.filter { it.state in JobLogic.needsYou }
    val done = all.filter { it.state == JobState.Done }
    val working = all - needs.toSet() - done.toSet()
    if (ui.jobs.isEmpty()) item(key = "agents-empty") {
        Note("Nothing here yet. On Home, hold Memo to say what you need, or tap it to type.")
    }
    fun section(title: String, list: List<AgentJob>, clear: Boolean = false) {
        if (list.isEmpty()) return
        item(key = "agents|$title") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                SectionLabel(title, Modifier.weight(1f))
                if (clear) Action("Clear", act::clearDone, Modifier.padding(end = Space.Side), color = Calm.Quiet, style = Type.Detail)
            }
        }
        items(list, key = { "job|${it.id}" }) { JobRow(it, ui, it.id == expanded, onExpand, act) }
    }
    section("Needs you", needs)
    section("Working", working)
    section("Done", done, clear = true)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JobRow(j: AgentJob, ui: AgentsUi, open: Boolean, onExpand: (Long?) -> Unit, act: AgentActions) {
    Column(Modifier.fillMaxWidth()) {
        ListRow(
            j.title,
            detail = "${j.place.label} \u00B7 ${JobWords.status(j, ui.jobs, ui.now, ui.notifications)}",
            color = if (j.state == JobState.Done) Calm.Quiet else Calm.Text,
            onClick = { onExpand(if (open) null else j.id) },
        )
        if (open) {
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(shape).background(CardBg)
                    .border(1.dp, BorderSubtle, shape).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val said = ui.said[j.id].orEmpty()
                if (said.isNotEmpty()) LinkText(said, style = Type.Row, color = Calm.Text)
                if (j.info.isNotEmpty()) LinkText(j.info, style = Type.Detail, color = Calm.Text)
                LinkText("You asked: ${j.message}", style = Type.Detail, color = Calm.Quiet)
                val agent = j.place.agent
                val blocked = agent != null && ui.readiness[agent] != Readiness.Ready
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    fun has(vararg s: JobState) = j.state in s
                    if (blocked && has(JobState.Stuck, JobState.Ready, JobState.Waiting) && agent != null) {
                        PillButton("Fix", BtnStyle.Primary, onClick = { act.fix(agent) })
                    }
                    if (has(JobState.Yours)) PillButton("Add to calendar", BtnStyle.Primary, onClick = { act.send(j) })
                    if (has(JobState.Ready)) PillButton("Start", BtnStyle.Primary, enabled = !blocked, onClick = { act.send(j) })
                    if (has(JobState.Waiting)) PillButton("Start now", BtnStyle.Secondary, enabled = !blocked, onClick = { act.send(j) })
                    if (has(JobState.Queued, JobState.Sending)) PillButton("Stop", BtnStyle.Secondary, onClick = act::stop)
                    if (agent != null && j.anchor.isNotEmpty() && has(JobState.Sent, JobState.Answered, JobState.Stuck, JobState.Done)) {
                        PillButton("Open", if (has(JobState.Answered, JobState.Sent)) BtnStyle.Primary else BtnStyle.Secondary, onClick = { act.open(j) })
                    }
                    if (has(JobState.Sent, JobState.Answered, JobState.Done) && agent != null) PillButton("Reply", BtnStyle.Secondary, onClick = { act.reply(j) })
                    if (has(JobState.Stuck)) {
                        PillButton(if (j.info == JobLogic.UNSURE) "Send again" else "Try again", BtnStyle.Secondary, enabled = !blocked, onClick = { act.send(j) })
                        if (j.info == JobLogic.UNSURE) PillButton("It was sent", BtnStyle.Secondary, onClick = { act.wasSent(j) })
                    }
                    if (has(JobState.Sent, JobState.Answered)) PillButton("Done", BtnStyle.Secondary, onClick = { act.done(j) })
                    if (agent != null && has(JobState.Answered, JobState.Sent, JobState.Done)) PillButton("Pass on", BtnStyle.Ghost, onClick = { act.passOn(j) })
                    if (agent != null && has(JobState.Stuck, JobState.Ready, JobState.Waiting)) {
                        PillButton("Switch agent", BtnStyle.Ghost, onClick = { act.move(j) })
                    }
                    if (!has(JobState.Queued, JobState.Sending)) PillButton("Remove", BtnStyle.Ghost, onClick = { act.drop(j) })
                }
            }
        }
        Rule()
    }
}
