package com.rohan.calmports.agents

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.service.notification.StatusBarNotification
import com.rohan.calmports.inbox.ReplyHandle
import com.rohan.calmports.inbox.remoteReplyHandle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What one agent notification tells us. The words are not part of it, so a report can't include them. */
data class AgentNote(
    val key: String,
    val agent: Agent,
    val at: Long,
    val running: Boolean,
    val canReply: Boolean,
    val showing: Boolean = true,
)

/**
 * Follows the AI apps' notifications, including the "still running" ones the inbox leaves out. In memory only.
 */
object AgentWatch {
    private const val KEEP = 20
    private val replies = java.util.concurrent.ConcurrentHashMap<String, ReplyHandle>()
    private val opens = java.util.concurrent.ConcurrentHashMap<String, PendingIntent>()
    /** What the notification says, for as long as it is showing. */
    private val said = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var packages: Map<String, Agent> = emptyMap()

    private val _notes = MutableStateFlow<List<AgentNote>>(emptyList())
    val notes: StateFlow<List<AgentNote>> = _notes.asStateFlow()

    fun follow(context: Context) {
        packages = Agents.onPhone(context).entries.associate { (agent, app) -> app.packageName to agent }
    }

    /** A notification that can't be swiped away, or shows progress, means work is still going on. */
    fun isRunning(ongoing: Boolean, category: String?, progressMax: Int, indeterminate: Boolean) =
        ongoing || category == Notification.CATEGORY_PROGRESS || progressMax > 0 || indeterminate

    fun posted(context: Context, sbn: StatusBarNotification) {
        val agent = packages[sbn.packageName] ?: return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val handle = remoteReplyHandle(context, n)
        if (handle != null) replies[sbn.key] = handle else replies.remove(sbn.key)
        val extras = n.extras
        n.contentIntent?.let { opens[sbn.key] = it } ?: opens.remove(sbn.key)
        val words = listOfNotNull(
            extras?.getCharSequence(Notification.EXTRA_TITLE),
            extras?.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras?.getCharSequence(Notification.EXTRA_TEXT),
        ).map { it.toString().trim() }.filter { it.isNotEmpty() && !it.equals(agent.label, ignoreCase = true) }.distinct().joinToString(". ")
        said[sbn.key] = words
        val note = AgentNote(
            key = sbn.key, agent = agent, at = sbn.postTime,
            running = isRunning(
                n.flags and Notification.FLAG_ONGOING_EVENT != 0, n.category,
                extras?.getInt(Notification.EXTRA_PROGRESS_MAX) ?: 0,
                extras?.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE) ?: false,
            ),
            canReply = handle != null,
        )
        record(note)
        JobStore.load(context)
        JobStore.noted(agent, note.key, note.at, note.running, words)
    }

    fun record(note: AgentNote) = _notes.update { old -> (listOf(note) + old.filter { it.key != note.key }).take(KEEP) }

    fun removed(key: String) {
        replies.remove(key)
        opens.remove(key)
        said.remove(key)
        _notes.update { old -> old.map { if (it.key == key) it.copy(showing = false, canReply = false) else it } }
    }

    /** Marks what has gone from the shade since we last looked. */
    fun keepOnly(live: Set<String>) = _notes.value.filter { it.showing && it.key !in live }.forEach { removed(it.key) }

    fun words(key: String): String = said[key].orEmpty()
    fun canReply(key: String): Boolean = key.isNotEmpty() && replies.containsKey(key)

    /** Opens the chat a notification came from. False if it's gone. */
    fun open(context: Context, key: String): Boolean {
        val intent = opens[key.ifEmpty { return false }] ?: return false
        val allow = ActivityOptions.makeBasic().apply {
            if (Build.VERSION.SDK_INT >= 34) setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        }
        return runCatching { intent.send(context, 0, null, null, null, null, allow.toBundle()) }.isSuccess
    }

    /** Answers without opening the app. True means Android passed it on, not that the agent has read it. */
    fun reply(key: String, text: String): Boolean = replies[key]?.send(text) ?: false
}
