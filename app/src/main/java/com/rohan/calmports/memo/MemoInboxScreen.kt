package com.rohan.calmports.memo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CheckRow
import com.rohan.calmports.ui.Header
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.ui.Space
import com.rohan.calmports.vault.InboxCard
import com.rohan.calmports.vault.KeepCard

data class MemoInboxUi(
    val today: String,
    /** Null while the first reading is still going on. */
    val cards: List<InboxCard>? = null,
    val todos: List<AgendaItem> = emptyList(),
    val keep: List<KeepCard> = emptyList(),
    /** False until the to-dos have been read, so nothing looks finished too soon. */
    val todosKnown: Boolean = true,
    val events: Int = 0,
    val reading: Int = 0,
    val connected: Boolean = true,
    val notice: String = "",
    val canUndo: Boolean = false,
)

interface MemoInboxActions {
    fun back() {}
    fun move(card: InboxCard, to: String) {}
    fun letGo(card: InboxCard) {}
    fun tick(todo: AgendaItem) {}
    fun keepAway(card: KeepCard) {}
    fun calendar() {}
    fun toRead() {}
    fun undo() {}
    fun connect() {}
}

private enum class Open { Todo, Keep }

/** Memo feeds this, and this feeds everything else: the four places at the top, then each thing that came in and where it went. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoInboxContent(ui: MemoInboxUi, act: MemoInboxActions) {
    var open by remember { mutableStateOf<Open?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }
    BackHandler { if (open != null) open = null else act.back() }
    Screen {
        Header(when (open) { Open.Todo -> "To-do"; Open.Keep -> "Keep"; null -> "Inbox" }, onBack = { if (open != null) open = null else act.back() }) {
            if (ui.canUndo) Action("Undo", act::undo)
        }
        if (ui.notice.isNotEmpty()) Note(ui.notice)
        if (!ui.connected) {
            ListRow("Choose a folder for your Inbox", detail = "To-dos, notes and links are kept there as plain files", onClick = act::connect)
            return@Screen
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (open == Open.Todo) {
                if (ui.todos.isEmpty()) item { Note("Nothing left to do.") }
                items(ui.todos) { t ->
                    CheckRow(t.title, false, { act.tick(t) }, detail = listOf(TodoFormat.dayLabel(t.day, ui.today), t.time).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { null })
                }
                return@LazyColumn
            }
            if (open == Open.Keep) {
                if (ui.keep.isEmpty()) item { Note("Notes you keep show here.") }
                items(ui.keep, key = { it.rel }) { k ->
                    Column(Modifier.fillMaxWidth().animateContentSize()) {
                        val on = picked == k.rel
                        ListRow(
                            k.title, titleLines = if (on) Int.MAX_VALUE else 2, trailing = if (k.pinned) "Pinned" else null,
                            detail = if (on) k.words.removePrefix(k.title).trim().ifEmpty { null } else null,
                            onClick = { picked = if (on) null else k.rel },
                        )
                        if (on) FlowRow(Modifier.padding(horizontal = Space.Side)) { Action("Let go", { act.keepAway(k) }, color = Calm.Quiet) }
                    }
                }
                return@LazyColumn
            }
            item(key = "places") {
                fun n(count: Int) = if (count > 0) "$count" else null
                ListRow("To-do", trailing = n(ui.todos.size), onClick = { open = Open.Todo })
                ListRow("Keep", trailing = n(ui.keep.size), onClick = { open = Open.Keep })
                ListRow("Calendar", trailing = n(ui.events), onClick = act::calendar)
                ListRow("To read", trailing = n(ui.reading), onClick = act::toRead)
                Rule()
            }
            val cards = ui.cards ?: return@LazyColumn
            if (cards.isEmpty()) item { Note("Say or type something to Memo and it lands here, with where it went.") }
            // To-dos finished elsewhere read as done; a list that could not be read must not.
            val still = if (ui.todosKnown) ui.todos.mapTo(HashSet()) { TodoFormat.parseTaskText(it.rawTaskText).title } else null
            fun section(title: String, list: List<InboxCard>) {
                if (list.isEmpty()) return
                item(key = "hdr:$title") { SectionLabel(title) }
                items(list, key = { it.rel }) { c ->
                    Column(Modifier.fillMaxWidth().animateContentSize()) {
                        val on = picked == c.rel
                        ListRow(
                            c.title, titleLines = if (on) Int.MAX_VALUE else 2, trailing = c.tag(ui.today, still),
                            detail = if (on) c.words.removePrefix(c.title).trim().ifEmpty { null } else null,
                            color = if (c.tag(ui.today, still) == "Done") Calm.Quiet else Calm.Text,
                            onClick = { picked = if (on) null else c.rel },
                        )
                        if (on) FlowRow(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            listOf(InboxCard.TODO, InboxCard.KEEP, InboxCard.READ, InboxCard.CALENDAR).filter { it != c.to }.forEach { p ->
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
