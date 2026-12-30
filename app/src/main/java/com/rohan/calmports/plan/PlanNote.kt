package com.rohan.calmports.plan

/**
 * A day's plan as a note in Kula, `Todo/Plan/2026-12-30.md`, which the laptop (Ondah) reads and writes too:
 *
 *     - **First ✓** Edema lecture
 *     - **Then** Ten questions
 *     - **Later, skipped** Laundry
 *
 * Everything else in the note belongs to whoever wrote it and is never touched. Pure text work, unit-tested directly.
 */
object PlanNote {
    private val LINE = Regex("""^- \*\*(.+?)( ✓|, skipped)?\*\* (.*\S)\s*$""")

    fun path(date: String) = "Todo/Plan/$date.md"

    fun read(text: String): List<Step> = text.lines().mapNotNull { l ->
        LINE.matchEntire(l)?.let { m ->
            val state = when (m.groupValues[2]) { " ✓" -> StepState.Done; ", skipped" -> StepState.Skipped; else -> StepState.Open }
            Step(m.groupValues[1].trim(), m.groupValues[3].trim(), state)
        }
    }

    private fun one(s: String) = s.replace(Regex("""\s+"""), " ").trim()

    /** A step as the note can hold it: one line, and no marks in its name. */
    fun plain(s: Step) = s.copy(label = one(s.label.replace("*", "")).ifEmpty { "Later" }, text = one(s.text))

    fun line(s: Step): String = plain(s).let {
        val mark = when (it.state) { StepState.Done -> " ✓"; StepState.Skipped -> ", skipped"; StepState.Open -> "" }
        "- **${it.label}$mark** ${it.text}"
    }

    /** The note with [steps] where its lines were. [text] is null when there is no note yet. */
    fun write(text: String?, date: String, steps: List<Step>): String {
        val lines = steps.filter { it.text.isNotBlank() }.map(::line)
        if (text == null) return "---\ntype: day-plan\ndate: $date\n---\n${lines.joinToString("\n")}\n"
        val old = text.replace("\r\n", "\n").split('\n')
        val at = old.indexOfFirst(LINE::matches)
        val rest = old.filterNot(LINE::matches).toMutableList()
        if (at >= 0) rest.addAll(at, lines) else {
            while (rest.isNotEmpty() && rest.last().isBlank()) rest.removeAt(rest.lastIndex)
            rest += lines + ""
        }
        return rest.joinToString("\n")
    }

    /** What the note would hold. Where a to-do came from is only known on this phone, so it doesn't count. */
    private fun shape(steps: List<Step>) = steps.map { plain(it).let { p -> Triple(p.label.lowercase(), p.text, p.state) } }
    fun same(a: List<Step>, b: List<Step>) = shape(a) == shape(b)

    private fun key(s: Step) = one(s.text).lowercase()

    /** [steps] with the to-dos this phone knows they were picked from. */
    private fun withSources(steps: List<Step>, from: List<Step>): List<Step> {
        val known = from.filter { it.rel.isNotEmpty() }.associateBy(::key)
        return steps.map { s -> if (s.rel.isNotEmpty()) s else known[key(s)]?.let { s.copy(rel = it.rel, raw = it.raw) } ?: s }
    }

    /**
     * One plan out of this phone's ([mine]) and the note's ([theirs]). [base] is what both last agreed on.
     * A change on one side is taken; changes on both are put together line by line.
     */
    fun settle(base: List<Step>, mine: List<Step>, theirs: List<Step>): List<Step> = when {
        same(mine, base) -> withSources(theirs, mine)
        same(theirs, base) || same(theirs, mine) -> mine
        else -> {
            val was = base.associateBy(::key)
            val my = mine.associateBy(::key)
            val kept = theirs.mapNotNull { t ->
                val b = was[key(t)]
                val m = my[key(t)]
                when {
                    // Taken out here. It stays if it was ticked or skipped over there meanwhile.
                    m == null -> t.takeIf { b == null || it.state != b.state }
                    b == null -> t.copy(state = if (t.state == StepState.Open) m.state else t.state)
                    else -> t.copy(label = if (m.label != b.label) m.label else t.label, state = if (m.state != b.state) m.state else t.state)
                }
            }
            val there = theirs.map(::key).toSet()
            withSources(kept + mine.filter { key(it) !in there && key(it) !in was }, mine)
        }
    }
}
