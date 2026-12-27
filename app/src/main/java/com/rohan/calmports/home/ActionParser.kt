package com.rohan.calmports.home

import com.rohan.calmports.kula.TodoFormat
import java.util.Locale

/** What typing on the home screen can do besides finding an app. */
sealed interface QuickAction {
    /** A to-do for Kula: `- [ ] title 📅 date [at:: HH:MM]`. */
    data class Todo(val title: String, val due: String, val at: String) : QuickAction {
        fun line(): String =
            TodoFormat.newTaskLine(title, due) + if (at.isNotEmpty()) " [at:: $at]" else ""

        fun describe(today: String): String {
            val whenText = listOf(TodoFormat.dayLabel(due, today), at).filter { it.isNotEmpty() }.joinToString(" ")
            return "Add to-do: $title" + if (whenText.isNotEmpty()) "  \u00B7 $whenText" else ""
        }
    }

    /** "hey google turn off the lamp": handed to Google's assistant, not saved. */
    data class Assistant(val command: String) : QuickAction {
        fun describe() = "Ask Google: $command"
    }

    /** A link or title, dropped into To read. */
    data class Read(val text: String) : QuickAction {
        fun describe() = "Add to To read: $text"
    }

    /** A quick note, dropped into Kula's Inbox. */
    data class Note(val text: String) : QuickAction {
        fun describe() = "Save note: $text"
    }
}

/**
 * `todo buy milk tomorrow at 9am`, `+ call mum friday`, `note idea for the poster`, `read https://…`.
 * Dates are only the plain words Kula already understands; anything else stays in the title.
 */
object ActionParser {
    private val TODO = Regex("""^(?:(?:todo|task)\s+|\+\s*)(.+)$""", RegexOption.IGNORE_CASE)
    private val NOTE = Regex("""^(?:note|n)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val READ = Regex("""^read\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val ASSISTANT = Regex("""^(?:hey|ok|okay)\s+google[,\s]+(.+)$""", RegexOption.IGNORE_CASE)
    private val TIME = Regex("""^(\d{1,2})(?::(\d{2}))?(am|pm)?$""", RegexOption.IGNORE_CASE)
    private val ISO = Regex("""^\d{4}-\d{2}-\d{2}$""")
    private val DAY_WORDS = setOf(
        "today", "tomorrow", "tmrw",
        "mon", "tue", "wed", "thu", "fri", "sat", "sun",
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
    )

    fun parse(input: String, today: String): QuickAction? {
        val s = input.trim()
        ASSISTANT.matchEntire(s)?.let { return QuickAction.Assistant(it.groupValues[1].trim().trimStart(',', ' ')) }
        READ.matchEntire(s)?.let { return QuickAction.Read(it.groupValues[1].trim()) }
        NOTE.matchEntire(s)?.let { return QuickAction.Note(it.groupValues[1].trim()) }
        val body = TODO.matchEntire(s)?.groupValues?.get(1)?.trim() ?: return null
        val words = body.split(Regex("""\s+""")).toMutableList()

        var at = ""
        for (i in 0 until words.size - 1) {
            if (words[i].equals("at", ignoreCase = true)) {
                val t = time(words[i + 1]) ?: continue
                at = t
                words.removeAt(i + 1)
                words.removeAt(i)
                break
            }
        }
        var due = ""
        for (i in words.indices) {
            val w = words[i].lowercase(Locale.ROOT)
            if (w in DAY_WORDS || ISO.matches(w)) {
                val d = TodoFormat.parseWhen(w, today)
                if (d.isEmpty()) continue
                due = d
                words.removeAt(i)
                if (i > 0 && words[i - 1].equals("on", ignoreCase = true)) words.removeAt(i - 1)
                break
            }
        }
        // A time with no day means today.
        if (at.isNotEmpty() && due.isEmpty()) due = today
        val title = words.joinToString(" ").trim()
        if (title.isEmpty()) return null
        return QuickAction.Todo(title, due, at)
    }

    private val LINK = Regex("""^(?:https?://|www\.)\S+$""", RegexOption.IGNORE_CASE)
    private val REMIND = Regex("""^(?:please\s+)?(?:remind me to|remember to|don't forget to|i need to|i have to|need to|have to)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val CLOCK = Regex("""\bat\s+\d{1,2}(?::\d{2})?\s*(?:am|pm)?\b""", RegexOption.IGNORE_CASE)
    /** Said first, these are things to do. */
    private val DO_WORDS = setOf(
        "buy", "call", "email", "text", "pay", "submit", "finish", "book", "schedule", "pick", "send", "return", "order",
        "clean", "wash", "renew", "ask", "print", "fix", "cancel", "register", "apply", "bring", "pack", "reply", "review",
    )
    /** Said first, these are looking something up. */
    private val ASK_WORDS = setOf(
        "what", "whats", "what's", "who", "whos", "who's", "when", "where", "why", "how", "which", "is", "are", "do", "does",
        "did", "can", "could", "should", "will", "weather", "define", "translate", "best", "open", "search", "find",
    )
    private const val NOTE_WORDS = 6

    /**
     * What plain words with no "todo" or "note" in front were probably meant to be, or null if they look like a
     * search. It is only ever offered, never done by itself.
     */
    fun guess(input: String, today: String): QuickAction? {
        val s = input.trim()
        if (s.isEmpty() || parse(s, today) != null) return null
        if (LINK.matches(s)) return QuickAction.Read(s)
        REMIND.matchEntire(s)?.let { return parse("todo ${it.groupValues[1]}", today) }
        val words = s.split(Regex("""\s+"""))
        val first = words.first().lowercase(Locale.ROOT)
        if (words.size < 2 || s.endsWith("?") || first in ASK_WORDS) return null
        if (first in DO_WORDS) return parse("todo $s", today)
        val dated = words.size >= 3 && words.drop(1).any { it.lowercase(Locale.ROOT) in DAY_WORDS }
        if (dated || CLOCK.containsMatchIn(s)) return parse("todo $s", today)
        return if (words.size >= NOTE_WORDS) QuickAction.Note(s) else null
    }

    /** "9am" -> 09:00, "15:30" -> 15:30. A bare number is not a time. */
    internal fun time(token: String): String? {
        val m = TIME.matchEntire(token.trim()) ?: return null
        val meridiem = m.groupValues[3].lowercase(Locale.ROOT)
        if (m.groupValues[2].isEmpty() && meridiem.isEmpty()) return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        if (meridiem.isNotEmpty()) {
            if (h !in 1..12) return null
            h = h % 12 + if (meridiem == "pm") 12 else 0
        }
        if (h !in 0..23 || min !in 0..59) return null
        return "%02d:%02d".format(h, min)
    }
}
