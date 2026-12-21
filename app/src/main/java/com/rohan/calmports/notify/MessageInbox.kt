package com.rohan.calmports.notify

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Who has messaged, from notifications. Names and counts only are shown; kept in memory, never written to disk. */
data class Conversation(
    val key: String,
    val packageName: String,
    val who: String,
    val count: Int,
    val at: Long,
    val kind: SourceKind = SourceKind.Message,
    val isGroup: Boolean = false,
    val signal: Signal = Signal.None,
    val links: List<String> = emptyList(),
)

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

object MessageInbox {
    /** Messaging apps whose notifications are collected. */
    val sources = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.thoughtcrime.securesms", "org.telegram.messenger",
        "com.google.android.apps.messaging",
    )

    /** Email apps whose notifications are collected (title = sender). */
    val emailSources = setOf("com.google.android.gm", "com.microsoft.office.outlook")

    /** Dialer apps; only used to notice that a voicemail notification is showing. */
    val dialerSources = setOf(
        "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer",
        "com.android.server.telecom", "com.android.phone",
    )

    fun isCollected(packageName: String) = packageName in sources || packageName in emailSources

    fun kindOf(packageName: String) = if (packageName in emailSources) SourceKind.Email else SourceKind.Message

    fun isVoicemail(title: String?, text: String?): Boolean =
        listOf(title, text).any { it?.contains("voicemail", ignoreCase = true) == true }
    private const val MAX = 60
    private const val MAX_LINKS = 3

    private val _list = MutableStateFlow<List<Conversation>>(emptyList())
    val list: StateFlow<List<Conversation>> = _list.asStateFlow()

    /** Message times already counted, so an app re-posting a notification doesn't count twice. */
    private val seen = HashMap<String, MutableSet<Long>>()
    private val clearedUpTo = HashMap<String, Long>()

    /** Notification titles that are the app talking about itself, not a person. */
    fun isNoise(title: String?, appLabel: String, text: String?): Boolean {
        val t = title?.trim().orEmpty()
        if (t.isEmpty() || t.equals(appLabel, ignoreCase = true)) return true
        val body = text?.trim().orEmpty()
        return body.startsWith("Checking for new messages", ignoreCase = true) ||
            Regex("^\\d+ (new )?messages?( from \\d+ chats?)?$", RegexOption.IGNORE_CASE).matches(body)
    }

    private val _voicemail = MutableStateFlow(false)
    /** True while a dialer notification mentioning voicemail is showing. Nothing else is known about it. */
    val voicemail: StateFlow<Boolean> = _voicemail.asStateFlow()
    fun setVoicemail(present: Boolean) { _voicemail.value = present }

    /** [stamps] are the times of the messages a notification holds; only unseen ones are counted. */
    @Synchronized
    fun record(
        packageName: String,
        who: String,
        at: Long,
        stamps: Collection<Long> = listOf(at),
        isGroup: Boolean = false,
        signal: Signal = Signal.None,
        links: List<String> = emptyList(),
    ) {
        val key = "$packageName|$who"
        val cleared = clearedUpTo[key] ?: Long.MIN_VALUE
        val known = seen.getOrPut(key) { HashSet() }
        val fresh = stamps.filter { it > cleared && known.add(it) }
        if (fresh.isEmpty()) return
        val old = _list.value
        val prev = old.firstOrNull { it.key == key }
        val next = Conversation(
            key, packageName, who,
            count = (prev?.count ?: 0) + fresh.size,
            at = maxOf(at, prev?.at ?: at),
            kind = kindOf(packageName),
            isGroup = isGroup || prev?.isGroup == true,
            // An urgent message stays urgent until cleared; a question is answered by what follows it.
            signal = if (prev?.signal == Signal.Urgent) Signal.Urgent else signal,
            links = (links + prev?.links.orEmpty()).distinct().take(MAX_LINKS),
        )
        _list.value = (listOf(next) + old.filter { it.key != key }).take(MAX)
    }

    /** Cleared by hand: the same messages won't come back if the notification is posted again. */
    @Synchronized
    fun clear(key: String) {
        seen[key]?.maxOrNull()?.let { clearedUpTo[key] = it }
        remove(key)
    }

    /** The app withdrew its notification (read or archived there), so it is no longer waiting. */
    @Synchronized
    fun resolve(key: String) {
        seen.remove(key)
        remove(key)
    }

    /** You replied, so nothing is being asked of you any more. It stays listed until cleared. */
    @Synchronized
    fun answered(key: String) {
        _list.value = _list.value.map { if (it.key == key) it.copy(signal = Signal.None) else it }
    }

    private fun remove(key: String) {
        _list.value = _list.value.filter { it.key != key }
    }

    @Synchronized
    fun clearAll() {
        seen.clear()
        clearedUpTo.clear()
        _list.value = emptyList()
    }
}
