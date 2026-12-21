package com.rohan.calmports.inbox

import android.content.Context

/** Flags and group assignments, in app-private SharedPreferences. Keys and sender names only, never message text. */
class InboxPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("inbox", Context.MODE_PRIVATE)

    fun flagged(): Set<String> = prefs.getStringSet("flagged", emptySet())!!.toSet()

    fun groups(): Map<String, Group> = InboxLogic.decodeGroups(prefs.getStringSet("groups", emptySet())!!)

    fun saveFlagged(v: Set<String>) { prefs.edit().putStringSet("flagged", HashSet(v)).apply() }

    fun saveGroups(v: Map<String, Group>) { prefs.edit().putStringSet("groups", HashSet(InboxLogic.encodeGroups(v))).apply() }
}
