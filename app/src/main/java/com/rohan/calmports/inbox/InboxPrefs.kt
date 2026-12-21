package com.rohan.calmports.inbox

import android.content.Context

/** How senders are sorted, in app-private SharedPreferences. Sender names and times only, never message text. */
class InboxPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("inbox", Context.MODE_PRIVATE)

    fun load(): Sorting {
        // Flags from the first inbox were per conversation ("package|name"); they become "important" senders.
        val flagged = set("flagged").map { InboxLogic.senderKey(it.substringAfter('|')) }
        return Sorting(
            important = set("important") + flagged,
            quiet = set("quiet"),
            snoozedUntil = InboxLogic.decodeTimes(set("snoozed")),
            groups = InboxLogic.decodeGroups(set("groups")),
        )
    }

    fun save(s: Sorting) {
        prefs.edit()
            .remove("flagged")
            .putStringSet("important", HashSet(s.important))
            .putStringSet("quiet", HashSet(s.quiet))
            .putStringSet("snoozed", HashSet(InboxLogic.encodeTimes(s.snoozedUntil.filterValues { it > System.currentTimeMillis() })))
            .putStringSet("groups", HashSet(InboxLogic.encodeGroups(s.groups)))
            .apply()
    }

    fun dismissedCalls(): Map<String, Long> = InboxLogic.decodeTimes(set("dismissed_calls"))

    fun saveDismissedCalls(v: Map<String, Long>) {
        // The inbox only looks back a few days, so older entries can go.
        val keep = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        prefs.edit().putStringSet("dismissed_calls", HashSet(InboxLogic.encodeTimes(v.filterValues { it > keep }))).apply()
    }

    private fun set(name: String): Set<String> = prefs.getStringSet(name, emptySet())!!.toSet()
}
