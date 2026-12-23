package com.rohan.calmports.home

import com.rohan.calmports.kula.TodoFormat
import java.util.Locale

/** Where a spoken hold-to-speak memo should be saved. */
sealed interface MemoDest {
    data class Todo(val title: String, val due: String, val at: String) : MemoDest {
        fun line(): String =
            TodoFormat.newTaskLine(title, due) + if (at.isNotEmpty()) " [at:: $at]" else ""

        fun confirmation(today: String): String {
            val whenText = listOf(TodoFormat.dayLabel(due, today), at).filter { it.isNotEmpty() }.joinToString(" ")
            return "Added to-do: $title" + if (whenText.isNotEmpty()) " \u00B7 $whenText" else ""
        }
    }

    data class Read(val text: String) : MemoDest {
        fun confirmation(): String = "Added to To read: $text"
    }

    data class Assistant(val command: String) : MemoDest {
        fun confirmation(): String = "Asked Google: $command"
    }

    /** Fallback destination when intent isn't clear: Kula `Inbox/` waiting to be sorted. */
    data class Inbox(val text: String, val needsSort: Boolean = true) : MemoDest {
        fun confirmation(): String = if (needsSort) "Saved to Inbox to sort: $text" else "Saved note: $text"
    }
}

/**
 * Pure Kotlin router for hold-to-speak voice memos.
 *
 * Explicit prefixes (`todo`, `note`, `read`, `hey google`) always win via [ActionParser].
 * Otherwise, clear natural phrases route to To-do or To read, and anything uncertain goes straight
 * to Kula `Inbox/` marked to be sorted.
 */
object MemoRouter {
    private val URL_IN_TEXT = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val READ_PREFIX = Regex(
        """^(?:save(?:\s+(?:this|link|article))?\s+(?:to|for)\s+read(?:ing)?|read\s+later|bookmark)\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val TODO_LEAD = Regex(
        """^(?:remind\s+me\s+(?:to\s+)?|don'?t\s+forget\s+(?:to\s+)?|remember\s+to\s+|(?:i\s+)?(?:need|have|got)\s+to\s+|make\s+sure\s+(?:i\s+|to\s+)?)(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val TASK_VERB_START = Regex(
        """^(?:buy|pick\s+up|get|call|text|email|message|reply\s+to|pay|send|submit|book|schedule|cancel|renew|finish|return|drop\s+off|order|check\s+on|follow\s+up(?:\s+with|\s+on)?)\b\s+(.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val TIME_WORD = Regex("""\b(?:at\s+\d{1,2}(?::\d{2})?(?:am|pm)?|\d{1,2}(?::\d{2})?\s*(?:am|pm))\b""", RegexOption.IGNORE_CASE)
    private val DAY_WORD = Regex(
        """\b(?:today|tomorrow|tmrw|monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tue|wed|thu|fri|sat|sun)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun route(spoken: String, today: String): MemoDest? {
        val text = spoken.trim()
        if (text.isEmpty()) return null

        // 1. Check natural "read later ..." / "bookmark ..." before ActionParser's bare "read ..." rule.
        READ_PREFIX.matchEntire(text)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty()) return MemoDest.Read(target)
        }

        // 2. Explicit commands from ActionParser always win.
        when (val explicit = ActionParser.parse(text, today)) {
            is QuickAction.Todo -> return MemoDest.Todo(explicit.title, explicit.due, explicit.at)
            is QuickAction.Read -> return MemoDest.Read(explicit.text)
            is QuickAction.Assistant -> return MemoDest.Assistant(explicit.command)
            is QuickAction.Note -> return MemoDest.Inbox(explicit.text, needsSort = false)
            null -> Unit
        }

        // 3. Any embedded URL routes to To read.
        if (URL_IN_TEXT.containsMatchIn(text)) {
            return MemoDest.Read(text)
        }

        // 3. Natural spoken to-do / reminder intent.
        TODO_LEAD.matchEntire(text)?.let { m ->
            val body = m.groupValues[1].trim()
            if (body.isNotEmpty()) {
                val parsed = ActionParser.parse("todo $body", today) as? QuickAction.Todo
                return if (parsed != null) {
                    MemoDest.Todo(parsed.title, parsed.due, parsed.at)
                } else {
                    MemoDest.Todo(body, "", "")
                }
            }
        }
        TASK_VERB_START.matchEntire(text)?.let {
            val parsed = ActionParser.parse("todo $text", today) as? QuickAction.Todo
            if (parsed != null) return MemoDest.Todo(parsed.title, parsed.due, parsed.at)
        }
        if (TIME_WORD.containsMatchIn(text) && DAY_WORD.containsMatchIn(text)) {
            val normalized = text.replace(Regex("""\b(\d{1,2}(?::\d{2})?)\s*(am|pm)\b""", RegexOption.IGNORE_CASE), "$1$2")
            val parsed = ActionParser.parse("todo $normalized", today) as? QuickAction.Todo
            if (parsed != null && parsed.title.isNotBlank()) {
                return MemoDest.Todo(parsed.title, parsed.due, parsed.at)
            }
        }

        // 4. Uncertain / freeform thought -> Inbox to be sorted later.
        return MemoDest.Inbox(text, needsSort = true)
    }

    /** Short calm label for displaying inside the Home status pill. */
    fun shortPreview(text: String, maxChars: Int = 44): String {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        return if (clean.length <= maxChars) clean else clean.take(maxChars - 1).trimEnd() + "\u2026"
    }
}
