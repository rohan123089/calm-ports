package com.rohan.calmports.inbox

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.app.RemoteInput

/** Something that can send a reply into one active notification. */
fun interface ReplyHandle {
    /** Returns false if it could not be sent (for example the notification's intent was cancelled). */
    fun send(text: String): Boolean
}

enum class ReplyResult { Sent, Empty, Gone, Failed }

/**
 * Holds reply actions in memory only, while their notification is active. Nothing is persisted.
 * Pure (no Android types) so it can be unit-tested with fake handles.
 */
object ReplyStore {
    private class Entry(val sbnKey: String, val handle: ReplyHandle)

    private val entries = HashMap<String, Entry>()

    @Synchronized fun put(convKey: String, sbnKey: String, handle: ReplyHandle) { entries[convKey] = Entry(sbnKey, handle) }

    @Synchronized fun canReply(convKey: String) = entries.containsKey(convKey)

    @Synchronized fun removeBySbn(sbnKey: String) { entries.values.removeAll { it.sbnKey == sbnKey } }

    @Synchronized fun retainBySbn(liveKeys: Set<String>) { entries.values.removeAll { it.sbnKey !in liveKeys } }

    @Synchronized fun forget(convKey: String) { entries.remove(convKey) }

    @Synchronized fun clearAll() { entries.clear() }

    fun reply(convKey: String, text: String): ReplyResult {
        if (text.isBlank()) return ReplyResult.Empty
        val e = synchronized(this) { entries[convKey] } ?: return ReplyResult.Gone
        val ok = try { e.handle.send(text) } catch (t: Exception) { false }
        if (!ok) { forget(convKey); return ReplyResult.Failed }
        return ReplyResult.Sent
    }

    fun message(r: ReplyResult) = when (r) {
        ReplyResult.Sent -> "Handed to the app to send."
        ReplyResult.Empty -> "Nothing to send."
        ReplyResult.Gone -> "That notification is gone. Open the app to reply."
        ReplyResult.Failed -> "Could not send. Open the app to reply."
    }
}

/** Builds a handle from the notification's free-text reply action, or null if it has none. */
fun remoteReplyHandle(context: Context, n: Notification): ReplyHandle? {
    val action = n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true } ?: return null
    val input = action.remoteInputs.first { it.allowFreeFormInput }
    val pending: PendingIntent = action.actionIntent ?: return null
    val app = context.applicationContext
    return ReplyHandle { text ->
        val intent = Intent()
        val results = Bundle().apply { putCharSequence(input.resultKey, text) }
        RemoteInput.addResultsToIntent(arrayOf(input), intent, results)
        try {
            pending.send(app, 0, intent)
            true
        } catch (e: PendingIntent.CanceledException) {
            false
        }
    }
}
