package com.rohan.calmports.notify

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SourceKind { Message, Email, Call }

/** What the latest message seems to want. Worked out on arrival; the text itself is then dropped. */
enum class Signal { None, Question, Urgent }

object MessageSense {
    private val URL = Regex("https?://[^\\s<>\"]+", RegexOption.IGNORE_CASE)
    private val URGENT = Regex("\\b(urgent|asap|emergency|call me|right now|immediately)\\b", RegexOption.IGNORE_CASE)
    private val ASK = Regex("\\b(can you|could you|would you|are you|will you|did you|do you|let me know|lmk)\\b", RegexOption.IGNORE_CASE)

    fun links(text: String?): List<String> =
        URL.findAll(text.orEmpty()).map { it.value.trimEnd('.', ',', ')', ']', '!', '?', ';', ':') }.distinct().toList()

    /** A subject line with a question is usually marketing, so email only counts when it sounds urgent. */
    fun signal(text: String?, kind: SourceKind): Signal {
        val t = URL.replace(text.orEmpty(), " ")
        return when {
            URGENT.containsMatchIn(t) -> Signal.Urgent
            kind == SourceKind.Message && (t.contains('?') || ASK.containsMatchIn(t)) -> Signal.Question
            else -> Signal.None
        }
    }

    private val COUNT_SUFFIX = Regex("\\s*\\((\\d+) (new )?messages?\\)", RegexOption.IGNORE_CASE)

    /** "Study group (3 messages): Sam" is the chat "Study group". */
    fun chatName(title: String, conversationTitle: String?, isGroup: Boolean): String {
        val base = (if (isGroup) conversationTitle?.takeIf { it.isNotBlank() } else null) ?: title
        val counted = COUNT_SUFFIX.find(base)
        val name = if (counted != null) base.substring(0, counted.range.first) else base
        return name.trim().ifEmpty { title.trim() }
    }
}

/** One notification as it sits in the shade right now. */
data class Incoming(
    val sbnKey: String,
    val packageName: String,
    val who: String,
    val lines: List<String>,
    val count: Int,
    val at: Long,
    /** The phone did not alert for it (silent, or held back by Do Not Disturb). */
    val quiet: Boolean,
    val group: String = "",
    val summary: Boolean = false,
    val isGroup: Boolean = false,
    val signal: Signal = Signal.None,
    val links: List<String> = emptyList(),
)

/** One person's or thread's row, made of their active notifications. Kept in memory, never written to disk. */
data class Conversation(
    val key: String,
    val packageName: String,
    val who: String,
    val count: Int,
    val at: Long,
    val kind: SourceKind = SourceKind.Message,
    val quiet: Boolean = false,
    val lines: List<String> = emptyList(),
    val sbnKeys: Set<String> = emptySet(),
    val isGroup: Boolean = false,
    val signal: Signal = Signal.None,
    val links: List<String> = emptyList(),
)

/**
 * A mirror of the notification shade for the apps the inbox follows: a notification that is updated
 * replaces itself, one that is dismissed or read leaves, and nothing is filtered by sender.
 */
object MessageInbox {
    /** Messaging apps followed unless you change the list. */
    val sources = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.thoughtcrime.securesms", "org.telegram.messenger",
        "com.google.android.apps.messaging", "com.samsung.android.messaging",
    )

    /** Email apps (title = sender). */
    val emailSources = setOf("com.google.android.gm", "com.microsoft.office.outlook")

    /** Dialer apps; only used to notice that a voicemail notification is showing. */
    val dialerSources = setOf(
        "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer",
        "com.android.server.telecom", "com.android.phone",
    )

    private const val MAX_LINES = 10
    private const val MAX_LINKS = 3

    fun kindOf(packageName: String) = if (packageName in emailSources) SourceKind.Email else SourceKind.Message

    fun isVoicemail(title: String?, text: String?): Boolean =
        listOf(title, text).any { it?.contains("voicemail", ignoreCase = true) == true }

    /** Notifications that are the app talking about itself, not a person. */
    fun isNoise(title: String?, appLabel: String, text: String?): Boolean {
        val t = title?.trim().orEmpty()
        if (t.isEmpty() || t.equals(appLabel, ignoreCase = true)) return true
        val body = text?.trim().orEmpty()
        return body.startsWith("Checking for new messages", ignoreCase = true) ||
            Regex("^\\d+ (new )?messages?( from \\d+ chats?)?$", RegexOption.IGNORE_CASE).matches(body)
    }

    private val active = LinkedHashMap<String, Incoming>()

    private val _list = MutableStateFlow<List<Conversation>>(emptyList())
    val list: StateFlow<List<Conversation>> = _list.asStateFlow()

    private val _voicemail = MutableStateFlow(false)
    /** True while a dialer notification mentioning voicemail is showing. Nothing else is known about it. */
    val voicemail: StateFlow<Boolean> = _voicemail.asStateFlow()
    fun setVoicemail(present: Boolean) { _voicemail.value = present }

    @Synchronized fun post(n: Incoming) {
        active[n.sbnKey] = n
        publish()
    }

    @Synchronized fun remove(sbnKey: String) {
        if (active.remove(sbnKey) != null) publish()
    }

    /** Atomically replaces the active mirror without flickering through an empty list. */
    @Synchronized fun sync(all: Collection<Incoming>) {
        val next = LinkedHashMap<String, Incoming>(all.size)
        for (n in all) next[n.sbnKey] = n
        if (next != active) {
            active.clear()
            active.putAll(next)
            publish()
        }
    }

    /** New rankings from the system, by notification key. */
    @Synchronized fun setQuiet(quiet: Map<String, Boolean>) {
        var changed = false
        for ((key, q) in quiet) {
            val n = active[key] ?: continue
            if (n.quiet != q) { active[key] = n.copy(quiet = q); changed = true }
        }
        if (changed) publish()
    }

    @Synchronized fun clearAll() {
        active.clear()
        publish()
    }

    private fun publish() {
        _list.value = conversations(active.values)
    }

    fun conversations(all: Collection<Incoming>): List<Conversation> {
        // A group summary only repeats its children; show it when it is all there is.
        val withChildren = all.filter { !it.summary }.map { it.packageName to it.group }.toSet()
        return all.filter { !it.summary || (it.packageName to it.group) !in withChildren }
            .groupBy { "${it.packageName}|${it.who}" }
            .map { (key, parts) ->
                val ordered = parts.sortedBy { it.at }
                val first = ordered.first()
                Conversation(
                    key = key,
                    packageName = first.packageName,
                    who = first.who,
                    count = ordered.sumOf { it.count },
                    at = ordered.last().at,
                    kind = kindOf(first.packageName),
                    quiet = ordered.all { it.quiet },
                    lines = ordered.flatMap { it.lines }.takeLast(MAX_LINES),
                    sbnKeys = ordered.map { it.sbnKey }.toSet(),
                    isGroup = ordered.any { it.isGroup },
                    // Something urgent stays urgent while it shows; a question is answered by what follows it.
                    signal = if (ordered.any { it.signal == Signal.Urgent }) Signal.Urgent else ordered.last().signal,
                    links = ordered.asReversed().flatMap { it.links }.distinct().take(MAX_LINKS),
                )
            }
            .sortedByDescending { it.at }
    }
}
