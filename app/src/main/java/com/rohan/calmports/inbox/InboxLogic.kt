package com.rohan.calmports.inbox

import com.rohan.calmports.notify.Conversation
import com.rohan.calmports.notify.SourceKind

/** Pure logic for the unified inbox. No Android types, so it is unit-tested directly. */
enum class Group { All, Work, Personal }

/** One row in the inbox. [lines] is message text, held in memory only. */
data class InboxItem(
    val key: String,
    val packageName: String,
    val who: String,
    val kind: SourceKind,
    val count: Int,
    val at: Long,
    val quiet: Boolean = false,
    val lines: List<String> = emptyList(),
    val sbnKeys: Set<String> = emptySet(),
    /** For missed calls: the number to ring back, if known. */
    val number: String = "",
    /** A flagged row whose notification is no longer showing. */
    val gone: Boolean = false,
)

data class CallRow(val number: String?, val cachedName: String?, val at: Long)

data class Sections(val main: List<InboxItem>, val quiet: List<InboxItem>)

object InboxLogic {
    const val CALL_PACKAGE_KEY = "call"

    fun senderKey(who: String) = who.trim().lowercase()

    fun fromConversation(c: Conversation) =
        InboxItem(c.key, c.packageName, c.who, c.kind, c.count, c.at, c.quiet, c.lines, c.sbnKeys)

    /** Missed calls: names only (cached name, else number), one row per caller, newest first. */
    fun callItems(rows: List<CallRow>, dialerPackage: String): List<InboxItem> {
        val named = rows.mapNotNull { r ->
            val who = r.cachedName?.trim()?.takeIf { it.isNotEmpty() } ?: r.number?.trim()?.takeIf { it.isNotEmpty() }
            who?.let { it to r }
        }
        return named.groupBy({ it.first }, { it.second }).map { (who, calls) ->
            val latest = calls.maxBy { it.at }
            InboxItem(
                "$CALL_PACKAGE_KEY|$who", dialerPackage, who, SourceKind.Call, calls.size, latest.at,
                number = latest.number?.trim().orEmpty(),
            )
        }.sortedByDescending { it.at }
    }

    /**
     * Everything the inbox holds: showing notifications, missed calls you have not cleared, and flagged rows
     * that have since left the shade.
     */
    fun merge(
        conversations: List<Conversation>,
        calls: List<InboxItem>,
        flagged: List<InboxItem> = emptyList(),
        clearedCalls: Map<String, Long> = emptyMap(),
    ): List<InboxItem> {
        val live = conversations.map(::fromConversation) + calls.filter { it.at > (clearedCalls[it.key] ?: -1L) }
        val keys = live.map { it.key }.toSet()
        return live + flagged.filter { it.key !in keys }.map { it.copy(gone = true) }
    }

    /** Flagged first, then newest first. Stable for equal times. */
    fun sort(items: List<InboxItem>, flagged: Set<String>): List<InboxItem> =
        items.sortedWith(compareByDescending<InboxItem> { it.key in flagged }.thenByDescending { it.at })

    /** All shows everything; Work/Personal show only senders assigned to that group. */
    fun filter(items: List<InboxItem>, group: Group, assignments: Map<String, Group>): List<InboxItem> =
        if (group == Group.All) items else items.filter { assignments[senderKey(it.who)] == group }

    /** What the screen lists: rows that alerted (or are flagged), then the quiet ones. */
    fun sections(
        items: List<InboxItem>,
        flagged: Set<String>,
        group: Group,
        assignments: Map<String, Group>,
    ): Sections {
        val (quiet, main) = sort(filter(items, group, assignments), flagged).partition { it.quiet && it.key !in flagged }
        return Sections(main, quiet)
    }

    /** The number on Home: rows that alerted and are still waiting. */
    fun waiting(items: List<InboxItem>): Int = items.count { !it.quiet && !it.gone }

    /** Storage format for SharedPreferences string sets. */
    fun encodeGroups(assignments: Map<String, Group>): Set<String> =
        assignments.filterValues { it != Group.All }.map { (k, g) -> "${g.name}|$k" }.toSet()

    fun decodeGroups(raw: Set<String>): Map<String, Group> = raw.mapNotNull { s ->
        val i = s.indexOf('|')
        if (i <= 0) return@mapNotNull null
        val g = Group.values().firstOrNull { it.name == s.substring(0, i) && it != Group.All } ?: return@mapNotNull null
        s.substring(i + 1) to g
    }.toMap()

    /** A flagged row is saved as who, app and time. Never the message text. */
    fun encodeFlag(item: InboxItem): String =
        listOf(item.key, item.packageName, item.who, item.kind.name, item.at.toString(), item.number)
            .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }

    fun decodeFlag(raw: String): InboxItem? {
        val p = raw.split('\t')
        if (p.size < 6) return null
        val kind = SourceKind.values().firstOrNull { it.name == p[3] } ?: return null
        return InboxItem(p[0], p[1], p[2], kind, 1, p[4].toLongOrNull() ?: return null, number = p[5])
    }

    fun sourceLabel(kind: SourceKind, appLabel: String) = when (kind) {
        SourceKind.Message -> appLabel
        SourceKind.Email -> "$appLabel · email"
        SourceKind.Call -> "Missed call"
    }
}
