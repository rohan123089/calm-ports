package com.rohan.calmports.memo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CardActions
import com.rohan.calmports.ui.CheckBox
import com.rohan.calmports.ui.LinkText
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.RaisedCard
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.SwipeToDelete
import com.rohan.calmports.ui.Type
import com.rohan.calmports.vault.InboxCard

/** What is left, and what is done by day. The box ticks; the words raise the to-do into a card with what it is connected to. */
@Composable
internal fun TodoList(
    ui: MemoInboxUi, act: MemoInboxActions, done: Boolean, onDone: (Boolean) -> Unit,
    picked: String?, onPick: (String?) -> Unit, onKeep: (InboxCard) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Tab(if (ui.todos.isEmpty()) "To do" else "To do ${ui.todos.size}", !done) { onDone(false) }
        Tab(if (ui.finished.isEmpty()) "Done" else "Done ${ui.finished.size}", done) { onDone(true) }
        Text(ui.notice, style = Type.Detail, color = Calm.Quiet, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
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
    // The same words can be on a list twice, so each also carries which one it is.
    val keys = remember(rows) {
        val met = HashMap<String, Int>()
        rows.map { r -> (if (r is AgendaItem) "${r.sourceRel}|${r.rawTaskText}" else "part|$r").let { k -> "$k|${met.merge(k, 1, Int::plus)}" } }
    }
    val list = remember(done) { LazyListState(rows.indexOfFirst { it is AgendaItem && it.rawTaskText == picked }.let { if (it > 2) it - 1 else 0 }) }
    LazyColumn(Modifier.fillMaxSize(), list) {
        if (rows.isEmpty()) item { Note(if (done) "What you tick shows up here, with the day you did it." else "Nothing left to do.") }
        itemsIndexed(rows, key = { i, _ -> keys[i] }) { _, row ->
            if (row !is AgendaItem) { SectionLabel("$row", Modifier.animateItem()); return@itemsIndexed }
            val on = picked == row.rawTaskText
            SwipeToDelete({ onPick(null); act.deleteTodo(row) }, Modifier.animateItem()) {
                if (on) RaisedCard(true, Modifier.padding(horizontal = Edge, vertical = 4.dp)) { Line(ui, act, row, done, INSIDE) { onPick(null) }; About(ui, act, row, done, onKeep) { onPick(null) } }
                else Line(ui, act, row, done, Space.Side) { onPick(row.rawTaskText) }
            }
        }
        item(key = "end") { Spacer(Modifier.height(32.dp)) }
    }
}

/** As far in as everything else in a card. */
private val INSIDE = 14.dp

@Composable
private fun Tab(label: String, on: Boolean, onClick: () -> Unit) =
    Box(Modifier.heightIn(min = Space.Touch).clickable(role = Role.Tab, onClick = onClick).semantics { selected = on }, contentAlignment = Alignment.CenterStart) {
        Text(label, style = Heading, color = if (on) Calm.Text else Calm.Quiet)
    }

@Composable
private fun Line(ui: MemoInboxUi, act: MemoInboxActions, row: AgendaItem, done: Boolean, side: androidx.compose.ui.unit.Dp, onTap: () -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onTap).padding(horizontal = side), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(width = 42.dp, height = 56.dp).clickable(role = Role.Checkbox) { if (done) act.reopen(row) else act.tick(row) }
                .semantics { contentDescription = (if (done) "Not done: " else "Done: ") + row.title },
            contentAlignment = Alignment.CenterStart,
        ) { CheckBox(done) }
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            LinkText(row.title, style = Type.Row, color = if (done) Calm.Quiet else Calm.Text, bare = false)
            val under = if (done) "" else listOf(TodoFormat.dayLabel(row.day, ui.today), row.time, ui.inPlan[row.rawTaskText].orEmpty()).filter { it.isNotEmpty() }.joinToString(", ")
            if (under.isNotEmpty()) Text(under, style = Type.Detail, color = Calm.Quiet)
        }
    }

/** Where a to-do came from, and what can be done with it. */
@Composable
private fun About(ui: MemoInboxUi, act: MemoInboxActions, row: AgendaItem, done: Boolean, onKeep: (InboxCard) -> Unit, onClose: () -> Unit) {
    val from = ui.sources[titleOf(row)]
    val indent = Modifier.padding(start = INSIDE + 42.dp, end = 14.dp, bottom = 14.dp)
    if (from != null) Column(indent) {
        Text("From Memo" + TodoFormat.dayLabel(from.day, ui.today).let { if (it.isEmpty()) "" else ", " + if (it.endsWith("day") && ' ' !in it) it.lowercase() else it }, style = Type.Detail, color = Calm.Quiet)
        LinkText(from.words, style = Type.Detail, color = Calm.Text)
    } else Text("Written in ${row.sourceRel.substringAfterLast('/').removeSuffix(".md")}, not from a memo", indent, style = Type.Detail, color = Calm.Quiet)
    CardActions(listOfNotNull(
        if (done) null else "Change day" to { act.details(row) },
        // Its line may have been given another day since the memo made it.
        if (done || from == null) null else "Keep" to { onKeep(from.copy(line = "- [ ] ${row.rawTaskText}")) },
        "Delete" to { onClose(); act.deleteTodo(row) },
    ))
}
