// Copied from Kula Satchel (rohan123089/chrome_like_offline_pdf_editor_with_ocr, satchel/format/.../vault/TodoFormat.kt) so Calm ports reads and writes the vault exactly as Kula does.
// Only the package name changed. Keep in step with the original; do not fork the format.
package com.rohan.calmports.kula

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * Obsidian Tasks-style checkbox lines. Matches desktop `js/todo/todoModel.js` tick/untick / sections.
 */
object TodoFormat {
    private val DONE = "✅"
    private val DUE = "📅"
    private val OPEN = Regex("""^(\s*)- \[ \] (.*)$""")
    private val CLOSED = Regex("""^(\s*)- \[[xX]\] (.*)$""")
    private val DATE = Regex("""(\d{4}-\d{2}-\d{2})""")
    private val LIST_FIELD = Regex("""\[list::\s*([^\]]*?)\s*]""")
    private val WEEKDAYS = listOf("sun", "mon", "tue", "wed", "thu", "fri", "sat")
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    const val LISTS_PATH = "Todo/_lists.md"
    const val NEW_TODO_PATH = "Todo/To-do.md"

    fun today(now: LocalDate = LocalDate.now()): String =
        now.format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun addDays(date: String, n: Int): String {
        val d = LocalDate.parse(date)
        return d.plusDays(n.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
    }

    fun tickedText(text: String, now: LocalDate = LocalDate.now()): String {
        val clean = text.replace(Regex("""\s*$DONE\s*\d{4}-\d{2}-\d{2}"""), "").trimEnd()
        return "$clean $DONE ${today(now)}"
    }

    fun untickedText(text: String): String =
        text.replace(Regex("""\s*$DONE\s*\d{4}-\d{2}-\d{2}"""), "").trimEnd()

    data class TaskLine(val indent: String, val done: Boolean, val text: String, val lineIndex: Int)

    data class ParsedTask(
        val title: String,
        val due: String,
        val list: String,
        val tags: List<String>,
        val raw: String,
    )

    data class ListDef(val id: String, val name: String, val color: String = "plain")

    enum class Section { Overdue, Today, Soon, Later, Undated }

    fun listTasks(noteText: String): List<TaskLine> {
        val out = mutableListOf<TaskLine>()
        noteText.replace("\r\n", "\n").lines().forEachIndexed { i, line ->
            OPEN.matchEntire(line)?.let {
                out += TaskLine(it.groupValues[1], false, it.groupValues[2], i)
            }
            CLOSED.matchEntire(line)?.let {
                out += TaskLine(it.groupValues[1], true, it.groupValues[2], i)
            }
        }
        return out
    }

    fun parseTaskText(text: String): ParsedTask {
        val t = text
        val written = Regex("""$DUE\s*(\d{4}-\d{2}-\d{2})""").find(t)?.groupValues?.getOrNull(1)
            ?: Regex("""\[due::\s*(\d{4}-\d{2}-\d{2})\s*]""").find(t)?.groupValues?.getOrNull(1)
            ?: ""
        // A day that doesn't exist, such as 30 February, counts as no day.
        val due = written.takeIf { runCatching { LocalDate.parse(it) }.isSuccess }.orEmpty()
        val list = LIST_FIELD.find(t)?.groupValues?.getOrNull(1).orEmpty().trim()
        val tags = Regex("""(?:^|\s)#([\p{L}\p{N}_/-]+)""", RegexOption.IGNORE_CASE)
            .findAll(t).map { it.groupValues[1] }.toList()
        val title = t
            .replace(LIST_FIELD, "")
            .replace(Regex("""$DUE\s*\d{4}-\d{2}-\d{2}"""), "")
            .replace(Regex("""\[?due::\s*\d{4}-\d{2}-\d{2}\]?"""), "")
            .replace(Regex("""\s*$DONE\s*\d{4}-\d{2}-\d{2}"""), "")
            .replace(Regex("""[⏫🔼🔽]"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        return ParsedTask(title = title, due = due, list = list, tags = tags, raw = t)
    }

    fun dayOf(task: ParsedTask): String = task.due

    fun sectionFor(due: String, todayStr: String): Section {
        if (due.isEmpty()) return Section.Undated
        return when {
            due < todayStr -> Section.Overdue
            due == todayStr -> Section.Today
            due <= addDays(todayStr, 6) -> Section.Soon
            else -> Section.Later
        }
    }

    fun parseWhen(input: String, todayStr: String): String {
        val s = input.trim().lowercase(Locale.ROOT)
        if (s.isEmpty()) return ""
        if (DATE.matchEntire(s) != null) return s
        if (s == "today") return todayStr
        if (s == "tomorrow" || s == "tmrw") return addDays(todayStr, 1)
        val wd = WEEKDAYS.indexOfFirst { s.startsWith(it) && s.length in 3..9 && !s.any { ch -> ch.isDigit() } }
        if (wd >= 0) {
            val javaCur = LocalDate.parse(todayStr).dayOfWeek
            val target = when (wd) {
                0 -> DayOfWeek.SUNDAY
                1 -> DayOfWeek.MONDAY
                2 -> DayOfWeek.TUESDAY
                3 -> DayOfWeek.WEDNESDAY
                4 -> DayOfWeek.THURSDAY
                5 -> DayOfWeek.FRIDAY
                else -> DayOfWeek.SATURDAY
            }
            var delta = (target.value - javaCur.value + 7) % 7
            if (delta == 0) delta = 7
            return addDays(todayStr, delta)
        }
        val md = Regex("""^([a-z]{3})[a-z]*\.?\s+(\d{1,2})$""").matchEntire(s)
        if (md != null) {
            val mi = MONTHS.indexOf(md.groupValues[1])
            if (mi >= 0) {
                val year = todayStr.take(4).toInt()
                val day = md.groupValues[2].toInt()
                val parsed = runCatching { LocalDate.of(year, mi + 1, day) }.getOrNull() ?: return ""
                var cand = parsed.format(DateTimeFormatter.ISO_LOCAL_DATE)
                if (cand < todayStr) {
                    cand = runCatching { LocalDate.of(year + 1, mi + 1, day) }.getOrNull()
                        ?.format(DateTimeFormatter.ISO_LOCAL_DATE) ?: return ""
                }
                return cand
            }
        }
        return ""
    }

    fun withDue(text: String, due: String): String {
        val clean = text.replace(Regex("""\s*$DUE\s*\d{4}-\d{2}-\d{2}"""), "")
            .replace(Regex("""\s*\[due::\s*\d{4}-\d{2}-\d{2}\s*]"""), "")
            .trimEnd()
        if (due.isEmpty()) return clean
        return "$clean $DUE $due"
    }

    fun withList(text: String, id: String): String {
        val clean = text.replace(LIST_FIELD, "").trimEnd()
        if (id.isEmpty()) return clean
        return "$clean [list:: $id]"
    }

    fun newTaskLine(title: String, due: String = "", listId: String = ""): String {
        val t = title.replace(Regex("""\s+"""), " ").trim()
        require(t.isNotEmpty()) { "Write what you need to do." }
        val listed = if (listId.isNotEmpty()) withList(t, listId) else t
        return "- [ ] ${if (due.isNotEmpty()) withDue(listed, due) else listed}"
    }

    fun dayLabel(due: String, todayStr: String): String {
        if (due.isEmpty()) return ""
        if (due == todayStr) return "Today"
        if (due == addDays(todayStr, 1)) return "Tomorrow"
        if (due == addDays(todayStr, -1)) return "Yesterday"
        val d = LocalDate.parse(due)
        return d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US) + " " +
            d.month.getDisplayName(TextStyle.SHORT, Locale.US) + " " + d.dayOfMonth
    }

    /** Count nested open steps under a parent open task (next lines with deeper indent). */
    fun stepsProgress(noteText: String, parentLineIndex: Int): Pair<Int, Int>? {
        val lines = noteText.replace("\r\n", "\n").lines()
        if (parentLineIndex !in lines.indices) return null
        val parent = OPEN.matchEntire(lines[parentLineIndex]) ?: CLOSED.matchEntire(lines[parentLineIndex]) ?: return null
        val baseIndent = parent.groupValues[1].length
        var done = 0
        var total = 0
        for (i in (parentLineIndex + 1) until lines.size) {
            val open = OPEN.matchEntire(lines[i])
            val closed = CLOSED.matchEntire(lines[i])
            val m = open ?: closed ?: break
            if (m.groupValues[1].length <= baseIndent) break
            total += 1
            if (closed != null) done += 1
        }
        return if (total == 0) null else done to total
    }

    /**
     * Tick the open task whose text equals [matchText].
     * Returns null if zero or multiple matches (caller should show conflict).
     */
    fun tickByText(noteText: String, matchText: String, now: LocalDate = LocalDate.now()): String? {
        val needle = matchText.trim()
        val lines = noteText.replace("\r\n", "\n").lines().toMutableList()
        var at = -1
        for ((i, line) in lines.withIndex()) {
            val m = OPEN.matchEntire(line) ?: continue
            if (m.groupValues[2].trim() == needle) {
                if (at >= 0) return null
                at = i
            }
        }
        if (at < 0) return null
        val m = OPEN.matchEntire(lines[at])!!
        lines[at] = "${m.groupValues[1]}- [x] ${tickedText(m.groupValues[2], now)}"
        return lines.joinToString("\n")
    }

    data class ListsState(val defaultList: String, val lists: List<ListDef>)

    fun parseListsNote(text: String): List<ListDef> = parseListsState(text).lists

    fun parseListsState(text: String): ListsState {
        val out = mutableListOf<ListDef>()
        val re = Regex("""\{\s*id:\s*([A-Za-z0-9_-]+)\s*,\s*name:\s*([^,}]+)(?:,\s*color:\s*([A-Za-z0-9_-]+))?""")
        for (m in re.findAll(text)) {
            out += ListDef(
                id = m.groupValues[1],
                name = m.groupValues[2].trim().trim('"'),
                color = m.groupValues.getOrNull(3)?.trim()?.ifEmpty { null } ?: "plain",
            )
        }
        val (fm, _) = Frontmatter.split(text)
        var defaultList = fm["default-list"].orEmpty().trim().trim('"')
        if (out.isEmpty()) {
            val starter = listOf(
                ListDef("st", "Short term", "sky"),
                ListDef("lt", "Long term", "sage"),
                ListDef("ideas", "Ideas", "lilac"),
            )
            return ListsState(defaultList = "st", lists = starter)
        }
        if (defaultList.isEmpty() || out.none { it.id == defaultList }) defaultList = out.first().id
        return ListsState(defaultList = defaultList, lists = out)
    }

    fun serializeListsNote(state: ListsState, previous: String = ""): String {
        val listLines = state.lists.map { l ->
            "  - { id: ${l.id}, name: ${CaptureFormat.yamlValue(l.name)}, color: ${l.color} }"
        }
        val mine = buildString {
            appendLine("type: todo-lists")
            appendLine("default-list: ${CaptureFormat.yamlValue(state.defaultList.ifBlank { state.lists.firstOrNull()?.id.orEmpty() })}")
            appendLine("lists:")
            listLines.forEach { appendLine(it) }
        }.trimEnd()
        if (previous.isBlank()) {
            return "---\n$mine\n---\n\n# To-do lists\n\nNames, colours and order of your lists.\n"
        }
        val (fm, body) = Frontmatter.split(previous)
        if (fm.isEmpty()) return "---\n$mine\n---\n\n${previous.trimStart()}"
        return "---\n$mine\n---\n$body"
    }

    fun makeListId(name: String, taken: List<String>): String {
        val words = Regex("[a-z0-9]+", RegexOption.IGNORE_CASE).findAll(name.lowercase(Locale.ROOT)).map { it.value }.toList()
        var base = when {
            words.size > 1 -> words.joinToString("") { it.take(1) }
            words.isNotEmpty() -> words[0].take(3)
            else -> "list"
        }
        if (base.length < 2) base = ((words.joinToString("") + "list").take(3))
        var id = base
        var n = 2
        while (id in taken) {
            id = "$base$n"
            n++
        }
        return id
    }

    /** Set 📅 due on the open task whose text equals [matchText]. Empty due clears. Null if not unique. */
    fun setDueByText(noteText: String, matchText: String, due: String): String? {
        val needle = matchText.trim()
        val lines = noteText.replace("\r\n", "\n").lines().toMutableList()
        var at = -1
        for ((i, line) in lines.withIndex()) {
            val m = OPEN.matchEntire(line) ?: continue
            if (m.groupValues[2].trim() == needle) {
                if (at >= 0) return null
                at = i
            }
        }
        if (at < 0) return null
        val m = OPEN.matchEntire(lines[at])!!
        lines[at] = "${m.groupValues[1]}- [ ] ${withDue(m.groupValues[2], due)}"
        return lines.joinToString("\n")
    }

    /** Tick a nested step under a parent by step title; returns null if not found uniquely. */
    fun tickStepByText(
        noteText: String,
        parentMatchText: String,
        stepTitle: String,
        now: LocalDate = LocalDate.now(),
    ): String? {
        val lines = noteText.replace("\r\n", "\n").lines().toMutableList()
        var parentAt = -1
        for ((i, line) in lines.withIndex()) {
            val m = OPEN.matchEntire(line) ?: CLOSED.matchEntire(line) ?: continue
            if (m.groupValues[1].isEmpty() && m.groupValues[2].trim() == parentMatchText.trim()) {
                if (parentAt >= 0) return null
                parentAt = i
            }
        }
        if (parentAt < 0) return null
        val parent = OPEN.matchEntire(lines[parentAt]) ?: CLOSED.matchEntire(lines[parentAt])!!
        val baseIndent = parent.groupValues[1].length
        var stepAt = -1
        for (i in (parentAt + 1) until lines.size) {
            val open = OPEN.matchEntire(lines[i])
            val closed = CLOSED.matchEntire(lines[i])
            val m = open ?: closed ?: break
            if (m.groupValues[1].length <= baseIndent) break
            val parsed = parseTaskText(m.groupValues[2])
            if (parsed.title == stepTitle.trim() || m.groupValues[2].trim() == stepTitle.trim()) {
                if (stepAt >= 0) return null
                stepAt = i
            }
        }
        if (stepAt < 0) return null
        val open = OPEN.matchEntire(lines[stepAt]) ?: return null
        lines[stepAt] = "${open.groupValues[1]}- [x] ${tickedText(open.groupValues[2], now)}"
        return lines.joinToString("\n")
    }

    /** Nested open/closed steps under a parent line. */
    fun listSteps(noteText: String, parentLineIndex: Int): List<TaskLine> {
        val lines = noteText.replace("\r\n", "\n").lines()
        if (parentLineIndex !in lines.indices) return emptyList()
        val parent = OPEN.matchEntire(lines[parentLineIndex]) ?: CLOSED.matchEntire(lines[parentLineIndex]) ?: return emptyList()
        val baseIndent = parent.groupValues[1].length
        val out = mutableListOf<TaskLine>()
        for (i in (parentLineIndex + 1) until lines.size) {
            val open = OPEN.matchEntire(lines[i])
            val closed = CLOSED.matchEntire(lines[i])
            val m = open ?: closed ?: break
            if (m.groupValues[1].length <= baseIndent) break
            out += TaskLine(m.groupValues[1], closed != null, m.groupValues[2], i)
        }
        return out
    }
}
