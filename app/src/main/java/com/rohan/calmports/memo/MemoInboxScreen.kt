package com.rohan.calmports.memo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.keep.KeepNote
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CheckBox
import com.rohan.calmports.ui.Choice
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.LinkText
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import com.rohan.calmports.vault.InboxCard

data class MemoInboxUi(
    val today: String,
    /** Null while the first reading is still going on. */
    val cards: List<InboxCard>? = null,
    val todos: List<AgendaItem> = emptyList(),
    /** The notes on the Keep wall, in its order. */
    val keep: List<KeepNote> = emptyList(),
    /** False until the to-dos have been read, so nothing looks finished too soon. */
    val todosKnown: Boolean = true,
    val events: Int = 0,
    val reading: Int = 0,
    val connected: Boolean = true,
    val notice: String = "",
    val canUndo: Boolean = false,
    /** To-dos already ticked, the last ones first. */
    val finished: List<AgendaItem> = emptyList(),
    /** The memo a to-do came from, by its words. */
    val sources: Map<String, InboxCard> = emptyMap(),
    /** Where a to-do is in a plan, by its line: "First, today". */
    val inPlan: Map<String, String> = emptyMap(),
    /** Every Keep note's name, by file, put away ones too. */
    val names: Map<String, String> = emptyMap(),
)

interface MemoInboxActions {
    fun back() {}
    fun move(card: InboxCard, to: String) {}
    /** Puts it at the end of a note that is already in Keep. */
    fun addTo(card: InboxCard, note: KeepNote) {}
    fun letGo(card: InboxCard) {}
    fun tick(todo: AgendaItem) {}
    fun reopen(todo: AgendaItem) {}
    fun details(todo: AgendaItem) {}
    fun keep() {}
    fun openNote(rel: String) {}
    fun calendar() {}
    fun toRead() {}
    fun undo() {}
    fun connect() {}
}

private fun titleOf(todo: AgendaItem) = TodoFormat.parseTaskText(todo.rawTaskText).title

/** Memo feeds this, and this feeds everything else: the four places at the top, then each thing that came in and where it went. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoInboxContent(ui: MemoInboxUi, act: MemoInboxActions) {
    var todos by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    var todo by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }
    /** The card a Keep note is being chosen for. */
    var keeping by remember { mutableStateOf<InboxCard?>(null) }
    // Kept here, so the list is where you left it after choosing a note.
    val place = rememberLazyListState()
    val back: () -> Unit = { if (keeping != null) keeping = null else if (todos) todos = false else act.back() }
    BackHandler { back() }
    Screen {
        Header(if (keeping != null) "Keep in" else if (todos) "To-do" else "Inbox", onBack = back) {
            if (ui.canUndo && keeping == null) Action("Undo", act::undo)
        }
        if (ui.notice.isNotEmpty() && keeping == null) Note(ui.notice)
        if (!ui.connected) {
            ListRow("Choose a folder for your Inbox", detail = "To-dos, notes and links are kept there as plain files", onClick = act::connect)
            return@Screen
        }
        keeping?.let { card ->
            PickNote(card, ui.keep, onNew = { keeping = null; picked = null; act.move(card, InboxCard.KEEP) }, onNote = { keeping = null; picked = null; act.addTo(card, it) })
            return@Screen
        }
        if (todos) {
            TodoList(ui, act, done, { done = it; todo = null }, todo, { todo = it }, onKeep = { keeping = it })
            return@Screen
        }
        LazyColumn(Modifier.fillMaxSize(), place) {
            item(key = "places") {
                fun n(count: Int) = if (count > 0) "$count" else null
                ListRow("To-do", trailing = n(ui.todos.size), onClick = { todos = true; done = false; todo = null })
                ListRow("Keep", trailing = n(ui.keep.size), onClick = act::keep)
                ListRow("Calendar", trailing = n(ui.events), onClick = act::calendar)
                ListRow("To read", trailing = n(ui.reading), onClick = act::toRead)
                Rule()
            }
            val cards = ui.cards ?: return@LazyColumn
            if (cards.isEmpty()) item { Note("Say or type something to Memo and it lands here, with where it went.") }
            // To-dos finished elsewhere read as done; a list that could not be read must not.
            val still = if (ui.todosKnown) ui.todos.mapTo(HashSet(), ::titleOf) else null
            fun section(title: String, list: List<InboxCard>) {
                if (list.isEmpty()) return
                item(key = "hdr:$title") { SectionLabel(title) }
                items(list, key = { it.rel }) { c ->
                    Column(Modifier.fillMaxWidth().animateContentSize()) {
                        val on = picked == c.rel
                        val tag = c.tag(ui.today, still, ui.names)
                        ListRow(
                            c.title, titleLines = if (on) Int.MAX_VALUE else 2, trailing = tag,
                            detail = if (on) c.words.removePrefix(c.title).trim().ifEmpty { null } else null,
                            color = if (tag == "Done") Calm.Quiet else Calm.Text,
                            onClick = { picked = if (on) null else c.rel },
                        )
                        if (on) FlowRow(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            val task = if (c.to == InboxCard.TODO && c.line.isNotEmpty()) TodoFormat.parseTaskText(c.line.removePrefix("- [ ] ")).title else ""
                            val item = if (task.isEmpty()) null else ui.todos.firstOrNull { titleOf(it) == task } ?: ui.finished.firstOrNull { titleOf(it) == task }
                            if (item != null) Action("Open", { done = item in ui.finished; todo = item.rawTaskText; todos = true })
                            if (c.to == InboxCard.KEEP && c.keepRel in ui.names) Action("Open", { act.openNote(c.keepRel) })
                            // Already in Keep: it can still go into another note.
                            Action(if (c.to == InboxCard.KEEP) "Other note" else InboxCard.KEEP, { keeping = c })
                            listOf(InboxCard.TODO, InboxCard.READ, InboxCard.CALENDAR).filter { it != c.to }.forEach { p ->
                                Action(p, { picked = null; act.move(c, p) })
                            }
                            if (c.to.isEmpty()) Action("Let go", { picked = null; act.letGo(c) }, color = Calm.Quiet)
                        }
                    }
                }
            }
            section("Needs a place", cards.filter { it.to.isEmpty() })
            cards.filter { it.to.isNotEmpty() }.groupBy { it.day }.forEach { (day, list) ->
                section(TodoFormat.dayLabel(day.ifEmpty { ui.today }, ui.today), list)
            }
        }
    }
}

/** A note of its own, or the end of one you already have. The likely ones come first. */
@Composable
private fun PickNote(card: InboxCard, notes: List<KeepNote>, onNew: () -> Unit, onNote: (KeepNote) -> Unit) {
    var find by remember { mutableStateOf("") }
    val shown = remember(notes, find, card) { KeepNote.likelyFirst(notes.filter { it.rel != card.keepRel && it.has(find) }, card.words) }
    // Moving a note to a new one makes no sense when it already is one.
    val fresh = card.to != InboxCard.KEEP || card.into.isNotEmpty()
    Note(card.title)
    Input(find, { find = it }, "Find a note", Modifier.padding(horizontal = Space.Side), underline = true)
    LazyColumn(Modifier.fillMaxSize()) {
        if (fresh && find.isBlank()) item { ListRow("New note", onClick = onNew); Rule() }
        if (shown.isEmpty()) item { Note(if (find.isBlank()) "No other notes yet." else "No note has that in it.") }
        items(shown, key = { it.rel }) { n ->
            val inside = if (n.isList) n.items.filter { !it.done }.joinToString(", ") { it.text } else n.rest.replace(Regex("\\s+"), " ")
            ListRow(n.name, titleLines = 1, links = false, detail = inside.takeIf { it.isNotBlank() && it != n.name }?.let { if (it.length > 60) it.take(59).trimEnd() + "\u2026" else it }, onClick = { onNote(n) })
        }
    }
}

/** What is left and what is finished. The box ticks; the words open what the to-do is connected to. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodoList(
    ui: MemoInboxUi, act: MemoInboxActions, done: Boolean, onDone: (Boolean) -> Unit,
    picked: String?, onPick: (String?) -> Unit, onKeep: (InboxCard) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Choice(if (ui.todos.isEmpty()) "To do" else "To do ${ui.todos.size}", !done, { onDone(false) })
        Choice(if (ui.finished.isEmpty()) "Done" else "Done ${ui.finished.size}", done, { onDone(true) })
    }
    // Headings are words, to-dos are themselves.
    val rows: List<Any> = remember(ui.todos, ui.finished, done, ui.today) {
        if (done) ui.finished.groupBy { it.day }.flatMap { (day, list) -> listOf<Any>(TodoFormat.dayLabel(day, ui.today).ifEmpty { "Earlier" }) + list }
        else ui.todos.sortedWith(compareBy({ it.day }, { it.time })).groupBy { TodoFormat.sectionFor(it.day, ui.today) }.toSortedMap().flatMap { (part, list) ->
            listOf<Any>(when (part) {
                TodoFormat.Section.Overdue -> "Overdue"
                TodoFormat.Section.Today -> "Today"
                TodoFormat.Section.Soon -> "This week"
                TodoFormat.Section.Later -> "Later"
                TodoFormat.Section.Undated -> "No day"
            }) + list
        }
    }
    val list = remember(done) {
        LazyListState(rows.indexOfFirst { it is AgendaItem && it.rawTaskText == picked }.let { if (it > 2) it - 1 else 0 })
    }
    LazyColumn(Modifier.fillMaxSize(), list) {
        if (rows.isEmpty()) item { Note(if (done) "What you tick shows up here, with the day you did it." else "Nothing left to do.") }
        items(rows) { row ->
            if (row !is AgendaItem) { SectionLabel("$row"); return@items }
            val on = picked == row.rawTaskText
            val from = ui.sources[titleOf(row)]
            Column(Modifier.fillMaxWidth().animateContentSize()) {
                ListRow(
                    row.title, color = if (done) Calm.Quiet else Calm.Text,
                    detail = if (done) null else listOf(TodoFormat.dayLabel(row.day, ui.today), row.time, ui.inPlan[row.rawTaskText].orEmpty()).filter { it.isNotEmpty() }.joinToString("  ").ifEmpty { null },
                    onClick = { onPick(if (on) null else row.rawTaskText) },
                    leading = {
                        Box(
                            Modifier.size(width = 32.dp, height = Space.Touch).clickable(role = Role.Checkbox) { if (done) act.reopen(row) else act.tick(row) }
                                .semantics { contentDescription = (if (done) "Not done: " else "Done: ") + row.title },
                            contentAlignment = Alignment.CenterStart,
                        ) { CheckBox(done) }
                    },
                )
                if (on) {
                    if (from != null) {
                        SectionLabel("From Memo" + TodoFormat.dayLabel(from.day, ui.today).let { if (it.isEmpty()) "" else ", $it" })
                        LinkText(from.words, style = Type.Row, color = Calm.Text, modifier = Modifier.padding(horizontal = Space.Side))
                    } else Note("Written in ${row.sourceRel.substringAfterLast('/').removeSuffix(".md")}, not from a memo.")
                    if (!done) FlowRow(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Action("Change day", { act.details(row) })
                        // Its line may have been given another day since the memo made it.
                        if (from != null) Action(InboxCard.KEEP, { onKeep(from.copy(line = "- [ ] ${row.rawTaskText}")) })
                    }
                }
            }
        }
    }
}
