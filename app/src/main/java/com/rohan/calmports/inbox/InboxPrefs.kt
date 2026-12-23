package com.rohan.calmports.inbox

import android.content.Context
import android.provider.Telephony
import com.rohan.calmports.notify.MessageInbox

/**
 * How senders are sorted, flags, cleared calls and which apps feed the inbox, in app-private SharedPreferences.
 * Sender names and times only, never message text.
 */
class InboxPrefs(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("inbox", Context.MODE_PRIVATE)

    fun sorting(): Sorting {
        // Flags from the first inbox were per conversation ("package|name"); they become "important" senders.
        val old = set("flagged").map { InboxLogic.senderKey(it.substringAfter('|')) }
        return Sorting(
            important = set("important") + old,
            quiet = set("quiet"),
            snoozedUntil = InboxLogic.decodeTimes(set("snoozed")),
            groups = groups(),
            flagged = flagged().map { it.key }.toSet(),
        )
    }

    /** Saves what you chose about senders; flagged rows are saved with [saveFlagged]. */
    fun saveSorting(s: Sorting) {
        val later = s.snoozedUntil.filterValues { it > System.currentTimeMillis() }
        prefs.edit()
            .remove("flagged")
            .putStringSet("important", HashSet(s.important))
            .putStringSet("quiet", HashSet(s.quiet))
            .putStringSet("snoozed", HashSet(InboxLogic.encodeTimes(later)))
            .putStringSet("groups", HashSet(InboxLogic.encodeGroups(s.groups)))
            .apply()
    }

    private fun set(name: String): Set<String> = prefs.getStringSet(name, null)?.toSet().orEmpty()

    fun flagged(): List<InboxItem> = prefs.getStringSet("flagged_rows", null)?.mapNotNull(InboxLogic::decodeFlag).orEmpty()

    fun saveFlagged(v: List<InboxItem>) {
        prefs.edit().putStringSet("flagged_rows", v.map(InboxLogic::encodeFlag).toHashSet()).apply()
    }

    fun groups(): Map<String, Group> = InboxLogic.decodeGroups(prefs.getStringSet("groups", null).orEmpty())

    /** Caller key to the time of the newest call you cleared. */
    fun clearedCalls(): Map<String, Long> = prefs.getStringSet("cleared_calls", null)?.mapNotNull { s ->
        val i = s.indexOf('\t')
        val at = if (i > 0) s.substring(0, i).toLongOrNull() else null
        at?.let { s.substring(i + 1) to it }
    }?.toMap().orEmpty()

    fun clearCall(key: String, at: Long) {
        val next = clearedCalls() + (key to at)
        // The call log is only read a few days back, so old entries can go.
        val cutoff = System.currentTimeMillis() - 14L * 24 * 60 * 60 * 1000
        prefs.edit().putStringSet("cleared_calls", next.filterValues { it > cutoff }.map { "${it.value}\t${it.key}" }.toHashSet()).apply()
    }

    fun sources(): Set<String> = prefs.getStringSet("sources", null)?.toSet() ?: defaultSources()

    fun saveSources(v: Set<String>) { prefs.edit().putStringSet("sources", HashSet(v)).apply() }

    private fun defaultSources(): Set<String> {
        val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(app) }.getOrNull()
        return MessageInbox.sources + MessageInbox.emailSources + listOfNotNull(sms)
    }
}
