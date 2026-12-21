package com.rohan.calmports.inbox

import com.rohan.calmports.notify.Conversation
import com.rohan.calmports.notify.SourceKind

/** Pure logic for the unified inbox. No Android types, so it is unit-tested directly. */
enum class Group { All, Work, Personal }

/** One row in the hub: who, where it came from, how many, and when. No message text. */
data class InboxItem(
    val key: String,
    val packageName: String,
    val who: String,
    val kind: SourceKind,
    val count: Int,
    val at: Long,
)

data class CallRow(val number: String?, val cachedName: String?, val at: Long)

object InboxLogic {
    const val CALL_PACKAGE_KEY = "call"

    fun senderKey(who: String) = who.trim().lowercase()

    fun fromConversation(c: Conversation) = InboxItem(c.key, c.packageName, c.who, c.kind, c.count, c.at)

    /** Missed calls: names only (cached name, else number), one row per caller, newest first. */
    fun callItems(rows: List<CallRow>, dialerPackage: String): List<InboxItem> {
        val named = rows.mapNotNull { r ->
            val who = r.cachedName?.trim()?.takeIf { it.isNotEmpty() } ?: r.number?.trim()?.takeIf { it.isNotEmpty() }
            who?.let { it to r.at }
        }
        return named.groupBy({ it.first }, { it.second }).map { (who, times) ->
            InboxItem("$CALL_PACKAGE_KEY|$who", dialerPackage, who, SourceKind.Call, times.size, times.max())
        }.sortedByDescending { it.at }
    }

    fun merge(conversations: List<Conversation>, calls: List<InboxItem>): List<InboxItem> =
        conversations.map(::fromConversation) + calls

    /** Flagged first, then newest first. Stable for equal times. */
    fun sort(items: List<InboxItem>, flagged: Set<String>): List<InboxItem> =
        items.sortedWith(compareByDescending<InboxItem> { it.key in flagged }.thenByDescending { it.at })

    /** All shows everything; Work/Personal show only senders assigned to that group. */
    fun filter(items: List<InboxItem>, group: Group, assignments: Map<String, Group>): List<InboxItem> =
        if (group == Group.All) items else items.filter { assignments[senderKey(it.who)] == group }

    fun view(
        items: List<InboxItem>,
        flagged: Set<String>,
        group: Group,
        assignments: Map<String, Group>,
    ): List<InboxItem> = sort(filter(items, group, assignments), flagged)

    /** Storage format for SharedPreferences string sets. */
    fun encodeGroups(assignments: Map<String, Group>): Set<String> =
        assignments.filterValues { it != Group.All }.map { (k, g) -> "${g.name}|$k" }.toSet()

    fun decodeGroups(raw: Set<String>): Map<String, Group> = raw.mapNotNull { s ->
        val i = s.indexOf('|')
        if (i <= 0) return@mapNotNull null
        val g = Group.values().firstOrNull { it.name == s.substring(0, i) && it != Group.All } ?: return@mapNotNull null
        s.substring(i + 1) to g
    }.toMap()

    fun sourceLabel(kind: SourceKind, appLabel: String) = when (kind) {
        SourceKind.Message -> appLabel
        SourceKind.Email -> "Email, $appLabel"
        SourceKind.Call -> "Missed call"
    }
}
