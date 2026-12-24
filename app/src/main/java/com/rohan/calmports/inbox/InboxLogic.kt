package com.rohan.calmports.inbox

import com.rohan.calmports.notify.Conversation
import com.rohan.calmports.notify.Signal
import com.rohan.calmports.notify.SourceKind
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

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
    val isGroup: Boolean = false,
    val signal: Signal = Signal.None,
    val links: List<String> = emptyList(),
)

data class CallRow(val number: String?, val cachedName: String?, val at: Long, val missed: Boolean = true)

/** The parts of the inbox, in the order they are shown. Only [Quiet] and [Later] start folded. */
enum class Section(val title: String, val folds: Boolean = false) {
    NeedsYou("Needs you"),
    People("People"),
    Groups("Group chats"),
    Email("Email"),
    Updates("Updates"),
    Quiet("Quiet", folds = true),
    Later("Later", folds = true),
}

/** One inbox row: a person (or group chat) with everything waiting from them. */
data class InboxThread(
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

/** What you have told the inbox. All keyed by [InboxLogic.senderKey] except [flagged], which holds row keys. */
data class Sorting(
    val important: Set<String> = emptySet(),
    val quiet: Set<String> = emptySet(),
    val snoozedUntil: Map<String, Long> = emptyMap(),
    val groups: Map<String, Group> = emptyMap(),
    val flagged: Set<String> = emptySet(),
)

data class Snooze(val label: String, val until: Long)

object InboxLogic {
    const val CALL_PACKAGE_KEY = "call"

    fun senderKey(who: String) = who.trim().lowercase()

    fun fromConversation(c: Conversation) = InboxItem(
        c.key, c.packageName, c.who, c.kind, c.count, c.at, c.quiet, c.lines, c.sbnKeys,
        isGroup = c.isGroup, signal = c.signal, links = c.links,
    )

    private val AUTOMATED = Regex(
        "\\b(no[-_. ]?reply|do[-_. ]?not[-_. ]?reply|newsletters?|notifications?|digest|alerts?|marketing|promotions?|mailer)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val SHORT_CODE = Regex("^\\d{3,6}$")
    private val PHONE_NUMBER = Regex("^\\+?[\\d ()-]{7,}$")

    /** Senders that are a machine, not a person: no-reply mail, newsletters, SMS short codes. */
    fun isAutomated(who: String) = AUTOMATED.containsMatchIn(who) || SHORT_CODE.matches(who.trim())

    const val PRIVATE = "Private number"

    /** Missed calls you haven't dealt with: a later call with the same number, either way, settles it. */
    fun stillMissed(rows: List<CallRow>): List<CallRow> {
        fun key(r: CallRow) = r.number.orEmpty().filter { it.isDigit() }.takeLast(10).takeIf { it.length >= 3 && r.number?.startsWith("-") != true }
        val talked = rows.filter { !it.missed }.mapNotNull { r -> key(r)?.let { it to r.at } }.groupBy({ it.first }, { it.second }).mapValues { it.value.max() }
        return rows.filter { r -> r.missed && (key(r)?.let { talked[it] } ?: 0L) < r.at }
    }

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

    /**
     * One thread per person (a call and a chat from the same name are one; a group chat stays separate),
     * each filed in a section and sorted. Nothing is left out: the sections only order it.
     */
    fun organize(items: List<InboxItem>, sorting: Sorting, filter: Group, now: Long): List<InboxThread> =
        items.groupBy { if (it.isGroup) "group|${it.packageName}|${senderKey(it.who)}" else senderKey(it.who) }
            .map { (id, list) -> thread(id, list.sortedByDescending { it.at }, sorting, now) }
            .filter { filter == Group.All || sorting.groups[senderKey(it.who)] == filter }
            .sortedWith(compareBy<InboxThread> { it.section }.thenBy { it.rank }.thenByDescending { it.at })

    private fun thread(id: String, items: List<InboxItem>, s: Sorting, now: Long): InboxThread {
        val who = items.first().who
        val k = senderKey(who)
        fun at(section: Section, reason: String = "", rank: Int = 0) = InboxThread(id, who, items, section, reason, rank)

        val calls = items.filter { it.kind == SourceKind.Call }.sumOf { it.count }
        val phoneQuiet = items.all { it.quiet }
        return when {
            (s.snoozedUntil[k] ?: 0L) > now -> at(Section.Later)
            items.any { it.key in s.flagged } -> at(Section.NeedsYou, "Flagged", 0)
            k in s.important -> at(Section.NeedsYou, "Important", 1)
            k in s.quiet || phoneQuiet -> at(Section.Quiet)
            items.any { it.isGroup } -> at(Section.Groups)
            isAutomated(who) && calls == 0 -> at(Section.Updates)
            items.any { it.signal == Signal.Urgent } -> at(Section.NeedsYou, "Sounds urgent", 2)
            calls > 0 && who == PRIVATE -> at(Section.People)
            calls > 1 -> at(Section.NeedsYou, "Called $calls times", 3)
            calls == 1 && !PHONE_NUMBER.matches(who) -> at(Section.NeedsYou, "Called you", 3)
            items.any { it.signal == Signal.Question } -> at(Section.NeedsYou, "Asked you something", 4)
            items.all { it.kind == SourceKind.Email } -> at(Section.Email)
            else -> at(Section.People)
        }
    }

    private val LINK = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

    /**
     * One line naming a row, for To read or a calendar event: the sender, then the first line of their
     * newest message (for mail that is the subject).
     */
    fun headline(thread: InboxThread): String {
        if (thread.items.all { it.kind == SourceKind.Call }) return "Call back ${thread.who}"
        val newest = thread.items.firstOrNull { it.lines.isNotEmpty() }?.lines?.last()
        val first = newest?.lineSequence()?.map { LINK.replace(it, "").trim().trimEnd(':').trim() }?.firstOrNull { it.isNotEmpty() } ?: return thread.who
        return "${thread.who}: " + if (first.length > 80) first.take(79).trimEnd() + "\u2026" else first
    }

    /** What goes in a new event's notes, so the date and place are there while you fill it in. */
    fun eventNotes(thread: InboxThread): String = thread.items.flatMap { it.lines }.joinToString("\n")

    /** The number on Home: people still waiting, not counting what is quiet, put off or already gone. */
    fun waiting(items: List<InboxItem>, sorting: Sorting, now: Long): Int =
        organize(items.filter { !it.gone }, sorting, Group.All, now).count { !it.section.folds }

    /** "Later" choices: in three hours, this evening (if still ahead), tomorrow morning. */
    fun snoozes(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Snooze> {
        val here = Instant.ofEpochMilli(now).atZone(zone)
        val day = here.toLocalDate()
        fun millis(d: LocalDate, hour: Int) = d.atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()
        return listOfNotNull(
            Snooze("3 hours", now + 3 * 60 * 60 * 1000L),
            if (here.hour < 17) Snooze("This evening", millis(day, 18)) else null,
            Snooze("Tomorrow", millis(day.plusDays(1), 8)),
        )
    }

    fun encodeTimes(times: Map<String, Long>): Set<String> = times.map { (k, t) -> "$t|$k" }.toSet()

    fun decodeTimes(raw: Set<String>): Map<String, Long> = raw.mapNotNull { s ->
        val i = s.indexOf('|')
        val t = if (i <= 0) null else s.substring(0, i).toLongOrNull()
        t?.let { s.substring(i + 1) to it }
    }.toMap()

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
        listOf(item.key, item.packageName, item.who, item.kind.name, item.at.toString(), item.number, item.isGroup.toString())
            .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }

    fun decodeFlag(raw: String): InboxItem? {
        val p = raw.split('\t')
        if (p.size < 6) return null
        val kind = SourceKind.values().firstOrNull { it.name == p[3] } ?: return null
        return InboxItem(p[0], p[1], p[2], kind, 1, p[4].toLongOrNull() ?: return null, number = p[5], isGroup = p.getOrNull(6) == "true")
    }

    fun sourceLabel(kind: SourceKind, appLabel: String) = when (kind) {
        SourceKind.Message -> appLabel
        SourceKind.Email -> "$appLabel · email"
        SourceKind.Call -> "Missed call"
    }
}
