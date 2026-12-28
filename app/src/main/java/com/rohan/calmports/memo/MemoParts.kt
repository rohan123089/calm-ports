package com.rohan.calmports.memo

import com.rohan.calmports.agents.Agent
import com.rohan.calmports.agents.AgentJob
import com.rohan.calmports.home.ActionParser
import com.rohan.calmports.home.MemoDest
import com.rohan.calmports.home.MemoRouter
import com.rohan.calmports.home.QuickAction

/** Everywhere a piece of a memo can go. */
enum class Place(val label: String, val agent: Agent? = null) {
    Claude("Claude", Agent.Claude),
    ChatGpt("ChatGPT", Agent.ChatGpt),
    Antigravity("Antigravity", Agent.Antigravity),
    Instinct("Instinct", Agent.Instinct),
    Todo("To-do"),
    Calendar("Calendar"),
    Read("To read"),
    Kula("Keep");

    companion object {
        fun of(agent: Agent) = entries.first { it.agent == agent }
        val notAgents = entries.filter { it.agent == null }
    }
}

/**
 * One piece of a memo. [after] is the index of the piece it waits for, [chat] the job whose chat it carries on,
 * [lostChat] the name of a chat that was asked for but not found.
 */
data class Part(
    val text: String,
    val place: Place,
    val picked: Boolean = false,
    val unsure: Boolean = false,
    /** You named the place, so there is nothing to check. */
    val named: Boolean = false,
    val after: Int? = null,
    val chat: Long? = null,
    val lostChat: String = "",
    /** The Keep note you named. */
    val into: NoteName? = null,
)

/** A note in Keep, as far as Memo needs to know it. */
data class NoteName(val rel: String, val name: String, val list: Boolean = false)

/** Splits a memo into pieces and decides where each belongs. Plain rules, on the phone, no AI involved. */
object MemoParser {
    private const val NAMES = "claude|chat ?gpt|codex|anti-?\\s?gravity|instinct"
    private const val ASK = "(?:have|ask|tell|get|let)"
    private const val LEAD = "(?:(?:and|then|also|once (?:that|it|this)(?:'s| is)(?: all)? done|when (?:that|it|this)(?:'s| is)(?: all)? done|after that),?\\s+)*"
    private val ic = RegexOption.IGNORE_CASE

    /** Speech often hears "Claude" as "cloud". Only put right where an agent's name belongs. */
    private val misheard = Regex("\\b(have|ask|tell) (?:cloud|clod|claud|clawed|clyde)\\b(?! (?:storage|provider|service))", ic)
    private val cut = Regex(
        "(?<!\\b(?:dr|mr|mrs|ms|st|vs))[.!?;]+\\s+|\\n+|,?\\s+(?=(?:(?:and then|then|and|also) )?(?:$ASK (?:$NAMES)|remind me)\\b)",
        ic,
    )
    private val onlyJoin = Regex("(?:and|then|and then|also),?", ic)
    private val everything = Regex("(?:use |send )?(?:(?:all|everything|this) to )?($NAMES)(?: for (?:all|everything|this)(?: of (?:it|this))?)?", ic)
    private val sticky = Regex("^(?:hey |use )?($NAMES)(?:,|:| for (?:all|everything|this)\\b)", ic)
    private val askLead = Regex("^$LEAD$ASK ((?:$NAMES)(?:(?:, and |, | and )(?:$NAMES))*)\\b,?\\s*(?:to )?", ic)
    private val nameLead = Regex("^$LEAD(?:hey |use )?(?:$NAMES)[,:]\\s*", ic)
    private val joinLead = Regex("^$LEAD", ic)
    private val name = Regex("\\b(?:$NAMES)\\b", ic)
    private val chatWords = Regex("\\b(?:the|my) ([\\w ]{2,40}?) chat\\b(?: (?:in|with|on) (?:$NAMES))?,?\\s*(?:to )?", ic)
    private val linked = Regex("^(?:and )?then\\b|^(?:once|after|when) (?:that|it|this)\\b", ic)
    private val todoLead = Regex("^$LEAD(?:remind me|don'?t (?:let me )?forget|remember to|(?:i )?(?:need|have|got) to|make sure i|to-?do\\b|task\\b)", ic)
    private val day = Regex("\\b(?:today|tonight|tomorrow|(?:mon|tues|wednes|thurs|fri|satur|sun)day)\\b", ic)
    private val time = Regex("\\bat (?:noon|midnight|\\d)|\\b\\d{1,2}(?::\\d{2})?\\s?(?:am|pm)\\b|\\bat noon\\b", ic)
    private val build = Regex("^$LEAD(?:build|fix|code|add|change|test|make|update|deploy|merge)\\b.*\\b(?:code|bugs?|app|site|website|page|screen|button|links?|login|repo|branch)\\b", ic)
    private val think = Regex("^$LEAD(?:plan|write|draft|summari[sz]e|research|explain|compare|review|outline|brainstorm)\\b", ic)
    private val errand = Regex("^$LEAD(?:book|reserve)\\b|^${LEAD}find (?:me |a |an |out )", ic)

    fun startsNew(words: String) = listOf(askLead, sticky, todoLead, build, think, errand).any { it.containsMatchIn(misheard.replace(words, "$1 Claude")) }

    fun agentNamed(words: String): Agent? {
        val hit = name.findAll(words).lastOrNull()?.value?.lowercase() ?: return null
        return when {
            "claude" in hit -> Agent.Claude
            "gpt" in hit || "codex" in hit -> Agent.ChatGpt
            "grav" in hit -> Agent.Antigravity
            else -> Agent.Instinct
        }
    }

    private fun agentsNamed(words: String) = name.findAll(words).mapNotNull { agentNamed(it.value) }.distinct().toList()

    /** What the agent is sent: the job itself, without "have Claude" in front. */
    fun message(text: String): String {
        var t = text.trim()
        t = askLead.replaceFirst(t, "")
        t = nameLead.replaceFirst(t, "")
        t = joinLead.replaceFirst(t, "")
        chatWords.find(t)?.takeIf { it.range.first < 6 }?.let { t = t.substring(it.range.last + 1) }
        t = t.trim().trimEnd(',', ' ')
        return t.ifEmpty { text.trim() }.replaceFirstChar { it.uppercase() }
    }

    fun title(text: String): String {
        val line = message(text).lineSequence().first().trimEnd('.', ',', '!')
        return if (line.length <= 60) line else line.take(59).trimEnd() + "\u2026"
    }

    fun parse(memo: String, ready: Set<Agent>, today: String, jobs: List<AgentJob> = emptyList(), notes: List<NoteName> = emptyList()): List<Part> {
        val heard = misheard.replace(memo.trim()) { "${it.groupValues[1]} Claude" }
        val pieces = ArrayList<String>()
        var carry = ""
        for (raw in heard.split(cut)) {
            val piece = raw.trim()
            if (piece.isEmpty()) continue
            // A lone "and then" belongs to what follows it.
            if (onlyJoin.matches(piece)) { carry = "$carry$piece "; continue }
            pieces.add(carry + piece)
            carry = ""
        }
        if (pieces.isEmpty()) return emptyList()

        var forAll: Agent? = null
        if (pieces.size > 1) {
            everything.matchEntire(pieces[0].trimEnd('.', ','))?.let {
                forAll = agentNamed(it.groupValues[1])
                pieces.removeAt(0)
            }
        }
        val out = ArrayList<Part>()
        for (text in pieces) {
            sticky.find(text)?.let { forAll = agentNamed(it.groupValues[1]) }
            val todo = todoLead.containsMatchIn(text)
            val asked = askLead.find(text)?.groupValues?.get(1)?.let(::agentsNamed).orEmpty()
            val direct = asked.ifEmpty { listOfNotNull(sticky.find(text)?.let { agentNamed(it.groupValues[1]) }) }
            val chatName = chatWords.find(text)?.groupValues?.get(1)?.trim().orEmpty()
            val inText = agentNamed(text).takeIf { chatName.isNotEmpty() }
            val chosen = direct.ifEmpty { listOfNotNull(inText) }.ifEmpty { if (todo) emptyList() else listOfNotNull(forAll) }
            val chat = if (chatName.isEmpty()) null else jobs.firstOrNull { j ->
                j.place.agent != null && j.anchor.isNotEmpty() && j.title.contains(chatName, ignoreCase = true) &&
                    (chosen.isEmpty() || j.place.agent in chosen)
            }
            val previous = out.lastIndex.takeIf { it >= 0 && linked.containsMatchIn(text) && out[it].place.agent != null }

            if (chat != null) {
                out.add(Part(text, chat.place, named = true, after = previous, chat = chat.id))
            } else if (chosen.isNotEmpty()) {
                chosen.forEach { out.add(Part(text, Place.of(it), named = true, after = previous, lostChat = chatName)) }
            } else {
                out.add(route(text, todo, ready, today, notes).let { if (it.place.agent != null) it.copy(after = previous) else it })
            }
        }
        return out
    }

    private fun route(text: String, todo: Boolean, ready: Set<Agent>, today: String, notes: List<NoteName>): Part {
        if (todo) return Part(text, Place.Todo, named = true)
        if (onTodo.matches(text.trim())) return Part(text, Place.Todo, named = true)
        toNote(text, notes)?.let { return Part(text, Place.Kula, named = true, into = it.first) }
        val guess = when {
            build.containsMatchIn(text) -> Agent.Antigravity
            think.containsMatchIn(text) -> Agent.Claude
            errand.containsMatchIn(text) -> Agent.Instinct
            else -> null
        }
        if (guess != null && guess in ready) return Part(text, Place.of(guess), picked = true)
        if (day.containsMatchIn(text) && time.containsMatchIn(text)) return Part(text, Place.Calendar)
        return when (val dest = MemoRouter.route(joinLead.replaceFirst(text, "").trimEnd('.', '!'), today)) {
            is MemoDest.Todo -> Part(text, Place.Todo)
            is MemoDest.Read -> Part(text, Place.Read)
            is MemoDest.Inbox -> Part(text, Place.Kula, unsure = dest.needsSort, named = !dest.needsSort)
            else -> Part(text, Place.Kula, unsure = true)
        }
    }

    /** True when a typed memo is one clear thing, so Send is enough. */
    fun sure(parts: List<Part>, ready: Set<Agent>): Boolean {
        val p = parts.singleOrNull() ?: return false
        return p.named && p.lostChat.isEmpty() && (p.place.agent == null || p.place.agent in ready)
    }

    /** True when it is nothing but to-dos and things for notes you named, which are saved without checking and can be undone. */
    fun clear(parts: List<Part>) = parts.isNotEmpty() && parts.all { it.place == Place.Todo && !it.unsure || it.into != null }

    private val addLead = Regex("^$LEAD(?:please )?(?:add|put|stick|write) ", ic)
    /** Your to-do list is To-do, even when a note is called that too; "in Keep" or "note" means the note. */
    private val onTodo = Regex("^$LEAD(?:please )?(?:add|put|stick|write) (.+?) (?:to|on|onto|in|into) (?:my |the |our )?to-?\\s?dos?(?: list)?[.!]?$", ic)
    private val between = Regex("\\s(?:to|on|onto|in|into)\\s", ic)
    private val before = Regex("^(?:to|on|onto|in|into)\\s+", ic)

    /** A note's name as said: "my grocery list" is the note called Groceries. */
    private fun called(name: String): List<String> {
        var w = Regex("[\\p{L}\\p{N}]+").findAll(name.lowercase()).map { it.value }.toList()
        while (w.lastOrNull() in setOf("note", "notes", "list", "keep", "in")) w = w.dropLast(1)
        if (w.firstOrNull() in setOf("my", "the", "our")) w = w.drop(1)
        return w.map { if (it.length > 4 && it.endsWith("ies")) it.dropLast(3) + "y" else if (it.length > 3) it.removeSuffix("s") else it }
    }

    /**
     * "Add eggs to Groceries", "add to Groceries eggs" or "Groceries: eggs": the note and what goes in it. Null unless the name
     * is exactly one note's, so nothing is ever added to a note that was only guessed.
     */
    fun toNote(text: String, notes: List<NoteName>): Pair<NoteName, String>? {
        if (notes.isEmpty()) return null
        val names = notes.groupBy { called(it.name) }
        fun find(name: String) = called(name).ifEmpty { null }?.takeIf { it.joinToString("") !in setOf("todo", "todos") || Regex("\\b(?:keep|note)\\b", ic).containsMatchIn(name) }?.let { names[it]?.singleOrNull() }
        fun give(note: NoteName, what: String): Pair<NoteName, String>? {
            val w = what.trim().trimEnd(',', '.', '!').trim()
            if (w.isEmpty()) return null
            // Commas make a list of it, so a checklist gets one item each.
            val each = if (note.list && ',' in w) w.split(Regex(",\\s*(?:and\\s+)?|\\s+and\\s+", ic)) else listOf(w)
            return note to each.map { cap(it.trim()) }.filter { it.isNotEmpty() }.joinToString("\n")
        }
        val t = text.trim()
        val rest = addLead.find(t)?.let { t.substring(it.range.last + 1) }
        if (rest == null) {
            val colon = t.indexOf(':').takeIf { it in 2..40 } ?: return null
            return find(t.take(colon))?.let { give(it, t.substring(colon + 1)) }
        }
        between.findAll(rest).toList().asReversed().forEach { m -> find(rest.substring(m.range.last + 1))?.let { return give(it, rest.take(m.range.first)) } }
        val named = before.find(rest)?.let { rest.substring(it.range.last + 1) } ?: return null
        val words = Regex("\\S+").findAll(named).toList()
        for (n in minOf(6, words.size - 1) downTo 1) find(named.take(words[n - 1].range.last + 1))?.let { return give(it, named.substring(words[n].range.first)) }
        return null
    }

    /**
     * A to-do's line after the memo behind it was put right. Its day, time and list stay as they are, except for a day or time
     * the words themselves changed. [said] is the day of the memo. Null when the line no longer has the old words in it.
     */
    fun reworded(raw: String, old: String, new: String, said: String, today: String, done: Boolean = false): String? {
        fun flat(s: String) = s.replace(Regex("\\s+"), " ").trim()
        val a = todo(old, said)
        val b = todo(new, said)
        val at = raw.indexOf(flat(a.title), ignoreCase = true)
        if (at < 0 || b.title.isBlank()) return null
        var out = raw.replaceRange(at, at + flat(a.title).length, flat(b.title))
        if (done) return out
        // "Tomorrow" typed now means tomorrow from now.
        if (a.due != b.due) out = com.rohan.calmports.kula.TodoFormat.withDue(out, if (b.due.isEmpty()) "" else todo(new, today).due)
        if (a.at != b.at) out = out.replace(Regex("\\s*\\[at::[^\\]]*]"), "") + if (b.at.isEmpty()) "" else " [at:: ${b.at}]"
        return out
    }

    /** The to-do a piece turns into. */
    fun todo(text: String, today: String): QuickAction.Todo {
        val bare = joinLead.replaceFirst(text, "").trim().trimEnd('.', ',', '!').let { onTodo.matchEntire(it)?.groupValues?.get(1)?.trim() ?: it }
        val body = bare.replace(Regex("^(?:please )?remind me (?:to )?|^(?:to-?do|task)[: ]+", ic), "").ifEmpty { bare }
        (MemoRouter.route(body, today) as? MemoDest.Todo)?.let { return QuickAction.Todo(cap(it.title), it.due, it.at) }
        val spaced = body.replace(Regex("\\bat noon\\b", ic), "at 12pm").replace(Regex("\\bat midnight\\b", ic), "at 12am").replace(Regex("\\b(\\d{1,2}(?::\\d{2})?)\\s+(am|pm)\\b", ic), "$1$2")
        return (ActionParser.parse("todo $spaced", today) as? QuickAction.Todo)?.let { it.copy(title = cap(it.title)) }
            ?: QuickAction.Todo(cap(body), "", "")
    }

    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    private val order = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth")

    /** "Give the second one to Claude", "send everything to Instinct". Null if it can't tell. */
    fun switch(words: String, parts: List<Part>, ready: Set<Agent>): List<Part>? {
        val fixed = words.replace(Regex("\\b(?:to|use) (?:cloud|clod|claud|clawed)\\b", ic), "to Claude")
        val to = Place.of(agentNamed(fixed)?.takeIf { it in ready } ?: return null)
        fun moved(p: Part) = p.copy(place = to, picked = false, unsure = false, named = true, chat = null, lostChat = "", into = null)
        if (Regex("\\b(?:all|everything|both)\\b", ic).containsMatchIn(fixed)) {
            return parts.map { if (it.place.agent != null) moved(it) else it }
        }
        val spoken = order.indexOfFirst { Regex("\\b$it\\b", ic).containsMatchIn(fixed) }
        val last = Regex("\\blast\\b", ic).containsMatchIn(fixed)
        val at = when { last -> parts.lastIndex; spoken >= 0 -> spoken; parts.size == 1 -> 0; else -> return null }
        if (at !in parts.indices) return null
        return parts.mapIndexed { i, p -> if (i == at) moved(p) else p }
    }

    /** Takes one piece out and keeps the links between the others right. */
    fun without(parts: List<Part>, at: Int): List<Part> = parts.filterIndexed { i, _ -> i != at }.map {
        val a = it.after
        it.copy(after = when { a == null || a == at -> null; a > at -> a - 1; else -> a })
    }
}
