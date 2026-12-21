package com.rohan.calmports.inbox

import com.rohan.calmports.notify.Conversation
import com.rohan.calmports.notify.Signal
import com.rohan.calmports.notify.SourceKind
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Pure logic for the unified inbox. No Android types, so it is unit-tested directly. */
enum class Group { All, Work, Personal }

/** The parts of the inbox, in the order they are shown. */
enum class Section(val title: String) {
    NeedsYou("Needs you"),
    People("People"),
    Groups("Group chats"),
    Email("Email"),
    Updates("Updates"),
    Later("Later"),
}

/** One source of waiting items: who, where it came from, how many, and when. No message text. */
data class InboxItem(
    val key: String,
    val packageName: String,
    val who: String,
    val kind: SourceKind,
    val count: Int,
    val at: Long,
    val isGroup: Boolean = false,
    val signal: Signal = Signal.None,
    /** Links seen in messages, held in memory so they can be dropped into To read. */
    val links: List<String> = emptyList(),
)

/** One inbox row: a person (or group chat) with everything waiting from them. */
data class Thread(
    val id: String,
    val who: String,
    val items: List<InboxItem>,
    val section: Section,
    /** Why it is in [Section.NeedsYou]; empty elsewhere. */
    val reason: String = "",
    val rank: Int = 0,
) {
    val at: Long get() = items.maxOf { it.at }
    val links: List<String> get() = items.flatMap { it.links }.distinct()
}

/** What the person has told the inbox about senders. All keyed by [InboxLogic.senderKey]. */
data class Sorting(
    val important: Set<String> = emptySet(),
    val quiet: Set<String> = emptySet(),
    val snoozedUntil: Map<String, Long> = emptyMap(),
    val groups: Map<String, Group> = emptyMap(),
)

data class Snooze(val label: String, val until: Long)

data class CallRow(val number: String?, val cachedName: String?, val at: Long)

object InboxLogic {
    const val CALL_PACKAGE_KEY = "call"

    private val AUTOMATED = Regex(
        "\\b(no[-_. ]?reply|do[-_. ]?not[-_. ]?reply|newsletters?|notifications?|digest|alerts?|marketing|promotions?|mailer)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val SHORT_CODE = Regex("^\\d{3,6}$")
    private val PHONE_NUMBER = Regex("^\\+?[\\d ()-]{7,}$")

    fun senderKey(who: String) = who.trim().lowercase()

    /** Senders that are a machine, not a person: no-reply mail, newsletters, SMS short codes. */
    fun isAutomated(who: String) = AUTOMATED.containsMatchIn(who) || SHORT_CODE.matches(who.trim())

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

    /** Drops missed calls that were already cleared (nothing newer than the cleared time). */
    fun undismissed(calls: List<InboxItem>, dismissedAt: Map<String, Long>): List<InboxItem> =
        calls.filter { it.at > (dismissedAt[senderKey(it.who)] ?: Long.MIN_VALUE) }

    fun merge(conversations: List<Conversation>, calls: List<InboxItem>): List<InboxItem> =
        conversations.map { InboxItem(it.key, it.packageName, it.who, it.kind, it.count, it.at, it.isGroup, it.signal, it.links) } + calls

    /**
     * Groups items into one thread per person (a call and a chat from the same name are one thread;
     * a group chat stays separate), files each thread in a section and sorts them.
     */
    fun organize(items: List<InboxItem>, sorting: Sorting, filter: Group, now: Long): List<Thread> =
        items.groupBy { if (it.isGroup) "group|${it.packageName}|${senderKey(it.who)}" else senderKey(it.who) }
            .map { (id, list) -> thread(id, list.sortedByDescending { it.at }, sorting, now) }
            .filter { filter == Group.All || sorting.groups[senderKey(it.who)] == filter }
            .sortedWith(compareBy<Thread> { it.section }.thenBy { it.rank }.thenByDescending { it.at })

    private fun thread(id: String, items: List<InboxItem>, s: Sorting, now: Long): Thread {
        val who = items.first().who
        val k = senderKey(who)
        fun at(section: Section, reason: String = "", rank: Int = 0) = Thread(id, who, items, section, reason, rank)

        val calls = items.filter { it.kind == SourceKind.Call }.sumOf { it.count }
        val isGroup = items.any { it.isGroup }
        val emailOnly = items.all { it.kind == SourceKind.Email }
        return when {
            (s.snoozedUntil[k] ?: 0L) > now -> at(Section.Later)
            k in s.important -> at(Section.NeedsYou, "Important", 0)
            k in s.quiet -> at(Section.Updates)
            isGroup -> at(Section.Groups)
            isAutomated(who) && calls == 0 -> at(Section.Updates)
            items.any { it.signal == Signal.Urgent } -> at(Section.NeedsYou, "Sounds urgent", 1)
            calls > 0 && !PHONE_NUMBER.matches(who) ->
                at(Section.NeedsYou, if (calls > 1) "Called $calls times" else "Called you", 2)
            calls > 1 -> at(Section.NeedsYou, "Called $calls times", 2)
            items.any { it.signal == Signal.Question } -> at(Section.NeedsYou, "Asked you something", 3)
            emailOnly -> at(Section.Email)
            else -> at(Section.People)
        }
    }

    /** "Later" choices: in three hours, this evening (if still ahead), tomorrow morning. */
    fun snoozes(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Snooze> {
        val here = Instant.ofEpochMilli(now).atZone(zone)
        val day = here.toLocalDate()
        fun millis(d: java.time.LocalDate, hour: Int) = d.atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()
        return listOfNotNull(
            Snooze("3 hours", now + 3 * 60 * 60 * 1000L),
            if (here.hour < 17) Snooze("This evening", millis(day, 18)) else null,
            Snooze("Tomorrow", millis(day.plusDays(1), 8)),
        )
    }

    /** Storage format for SharedPreferences string sets. */
    fun encodeGroups(assignments: Map<String, Group>): Set<String> =
        assignments.filterValues { it != Group.All }.map { (k, g) -> "${g.name}|$k" }.toSet()

    fun decodeGroups(raw: Set<String>): Map<String, Group> = raw.mapNotNull { s ->
        val i = s.indexOf('|')
        if (i <= 0) return@mapNotNull null
        val g = Group.values().firstOrNull { it.name == s.substring(0, i) && it != Group.All } ?: return@mapNotNull null
        s.substring(i + 1) to g
    }.toMap()

    fun encodeTimes(times: Map<String, Long>): Set<String> = times.map { (k, t) -> "$t|$k" }.toSet()

    fun decodeTimes(raw: Set<String>): Map<String, Long> = raw.mapNotNull { s ->
        val i = s.indexOf('|')
        val t = if (i <= 0) null else s.substring(0, i).toLongOrNull()
        t?.let { s.substring(i + 1) to it }
    }.toMap()

    fun sourceLabel(kind: SourceKind, appLabel: String, count: Int): String = when (kind) {
        SourceKind.Message -> if (count > 1) "$appLabel $count" else appLabel
        SourceKind.Email -> if (count > 1) "$appLabel $count" else appLabel
        SourceKind.Call -> if (count > 1) "$count missed calls" else "Missed call"
    }
}
