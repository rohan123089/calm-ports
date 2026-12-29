package com.rohan.calmports.memo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rohan.calmports.agents.Agent
import com.rohan.calmports.agents.AgentJob
import com.rohan.calmports.agents.Readiness
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.drawEventIcon
import com.rohan.calmports.home.drawTodoIcon
import com.rohan.calmports.keep.KeepNote
import com.rohan.calmports.kula.KeepFormat
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.read.Links
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CardActions
import com.rohan.calmports.ui.CheckBox
import com.rohan.calmports.ui.LineIcon
import com.rohan.calmports.ui.LinkText
import com.rohan.calmports.ui.ListRow
import com.rohan.calmports.ui.RaisedCard
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.SwipeToDelete
import com.rohan.calmports.ui.Type
import com.rohan.calmports.ui.WordField
import com.rohan.calmports.ui.drawBook
import com.rohan.calmports.ui.drawFile
import com.rohan.calmports.ui.drawKeep
import com.rohan.calmports.ui.drawLink
import com.rohan.calmports.ui.drawNote
import com.rohan.calmports.ui.drawSend
import com.rohan.calmports.vault.InboxCard
import com.rohan.calmports.vault.VaultLogic
import kotlinx.coroutines.delay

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
    /** Links that were asked and would not say what they are, by card. */
    val silent: Set<String> = emptySet(),
    /** To-dos already ticked, the last ones first. */
    val finished: List<AgendaItem> = emptyList(),
    /** The memo a to-do came from, by its words. */
    val sources: Map<String, InboxCard> = emptyMap(),
    /** Where a to-do is in a plan, by its line: "First, today". */
    val inPlan: Map<String, String> = emptyMap(),
    /** Every Keep note's name, by file, put away ones too. */
    val names: Map<String, String> = emptyMap(),
    /** The AI apps, and whether each can be sent to. */
    val agents: Map<Agent, Readiness> = emptyMap(),
    /** Chats with them that can be carried on. */
    val chats: List<AgentJob> = emptyList(),
)

interface MemoInboxActions {
    fun back() {}
    /** [words] are the card's own put right, when they were changed first. [labels] are for the new Keep note. */
    fun move(cards: List<InboxCard>, to: String, words: String? = null, labels: List<String>? = null) {}
    /** Puts them at the end of a note that is already in Keep. */
    fun addTo(cards: List<InboxCard>, note: KeepNote, words: String? = null) {}
    /** Hands them to an agent, in a new chat or in [chat]. [ask] is what it should do, if you said. */
    fun handTo(cards: List<InboxCard>, to: Agent, chat: AgentJob?, ask: String, words: String? = null) {}
    fun fix(agent: Agent) {}
    /** Something is being sorted, so nothing may take over the screen. */
    fun busy(on: Boolean) {}
    /** Puts a card's words right, and what it became with them. */
    fun reword(card: InboxCard, words: String) {}
    fun delete(cards: List<InboxCard>) {}
    /** Opens its link or file. */
    fun open(card: InboxCard) {}
    /** Shows a link as clean text, here. */
    fun read(card: InboxCard) {}
    fun tick(todo: AgendaItem) {}
    fun reopen(todo: AgendaItem) {}
    fun details(todo: AgendaItem) {}
    fun deleteTodo(todo: AgendaItem) {}
    fun keep() {}
    fun openNote(rel: String) {}
    fun calendar() {}
    fun toRead() {}
    fun undo() {}
    /** What was just done has been up long enough. */
    fun seen() {}
    fun connect() {}
}

/**
 * Memo feeds this, and this feeds everything else. New things are cards; the four places are a plain list under them, each
 * there once. Tap a card and its words can be put right, and the places become where it can go. Swipe a card left to delete it, or
 * hold it to choose several. One by one brings up the next card as soon as the last is dealt with.
 */
@Composable
fun MemoInboxContent(ui: MemoInboxUi, act: MemoInboxActions) {
    var todos by remember { mutableStateOf(false) }
    /** The card being sorted, new or already in a place. */
    var held by remember { mutableStateOf<String?>(null) }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    /** The place whose latest arrivals are showing. */
    var place by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    /** The to-do that is open in its list. */
    var todo by remember { mutableStateOf<String?>(null) }
    /** What a Keep note is being chosen for. */
    var keeping by remember { mutableStateOf<List<InboxCard>>(emptyList()) }
    /** What an agent is being chosen for. */
    var handing by remember { mutableStateOf<List<InboxCard>>(emptyList()) }
    /** The held card's words, once you change them. */
    var edit by remember { mutableStateOf<String?>(null) }
    /** One by one: which were passed over, or null when that is not going on. */
    var passed by remember { mutableStateOf<Set<String>?>(null) }
    var since by remember { mutableLongStateOf(0L) }
    val cards = ui.cards.orEmpty()
    val card = cards.firstOrNull { it.rel == held }
    val several = chosen.isNotEmpty()
    val sending = if (several) cards.filter { it.rel in chosen } else listOfNotNull(card)
    /** New words count only if there are any. */
    fun words() = edit?.takeIf { it.isNotBlank() && card != null && it.trim() != card.words }?.trim()
    fun hold(rel: String?) { held = rel; edit = null; since = System.nanoTime() }
    fun drop() { hold(null); chosen = emptySet(); passed = null }
    /** After a card went somewhere: the next one, or back to the page. */
    fun next(skip: Boolean = false) {
        val seen = passed ?: return drop()
        val now = if (skip) seen + listOfNotNull(held) else seen
        val then = cards.firstOrNull { it.to.isEmpty() && it.rel != held && it.rel !in now }
        if (then == null) drop() else { passed = now; hold(then.rel) }
    }
    val leave: () -> Unit = {
        if (keeping.isNotEmpty()) keeping = emptyList()
        else if (handing.isNotEmpty()) handing = emptyList()
        else if (todos) todos = false
        else if (sending.isNotEmpty()) { words()?.let { act.reword(card!!, it) }; drop() }
        else act.back()
    }
    BackHandler(onBack = leave)
    val busy = sending.isNotEmpty() || keeping.isNotEmpty() || handing.isNotEmpty() || todos
    LaunchedEffect(busy) { act.busy(busy) }
    // Something deleted or moved elsewhere is not still chosen.
    LaunchedEffect(ui.cards) { chosen = chosen.intersect(cards.mapTo(HashSet()) { it.rel }) }
    LaunchedEffect(ui.notice, ui.canUndo, ui.cards) { if (ui.notice.isNotEmpty()) { delay(8_000); act.seen() } }

    Screen {
        Box(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = Space.Side)) {
            Action("Back", leave, Modifier.align(Alignment.CenterStart), color = Calm.Quiet)
            Text(if (keeping.isNotEmpty()) "Keep in" else if (handing.isNotEmpty()) "Send to" else if (todos) "To-do" else "Inbox", style = Type.Title, color = Calm.Text, modifier = Modifier.align(Alignment.Center))
            if (ui.canUndo && keeping.isEmpty() && handing.isEmpty()) Action("Undo", act::undo, Modifier.align(Alignment.CenterEnd), align = Alignment.CenterEnd)
        }
        if (!ui.connected) {
            ListRow("Choose a folder for your Inbox", detail = "To-dos, notes and links are kept there as plain files", onClick = act::connect)
            return@Screen
        }
        if (keeping.isNotEmpty()) {
            PickNote(
                keeping, words(), ui.keep,
                onNew = { act.move(keeping, InboxCard.KEEP, words(), it); keeping = emptyList(); if (!todos) next() },
                onNote = { act.addTo(keeping, it, words()); keeping = emptyList(); if (!todos) next() },
            )
            return@Screen
        }
        if (handing.isNotEmpty()) {
            PickAgent(handing, words(), ui.agents, ui.chats, act::fix) { to, chat, ask -> act.handTo(handing, to, chat, ask, words()); handing = emptyList(); next() }
            return@Screen
        }
        if (todos) {
            TodoList(ui, act, done, { done = it; todo = null }, todo, { todo = it }, onKeep = { edit = null; keeping = listOf(it) })
            return@Screen
        }
        if (ui.cards == null) return@Screen
        // To-dos finished elsewhere read as done; a list that could not be read must not.
        val still = remember(ui.todos, ui.todosKnown) { if (ui.todosKnown) ui.todos.mapTo(HashSet()) { TodoFormat.parseTaskText(it.rawTaskText).title } else null }
        val fresh = cards.filter { it.to.isEmpty() }
        val sorted = cards.filter { it.to.isNotEmpty() }.groupBy { it.to }
        // The one being sorted stands alone, so the places are always in sight.
        val shown = if (card != null && !several) listOf(card) else fresh
        val list = rememberLazyListState()
        LaunchedEffect(held) { if (held != null) list.animateScrollToItem(0) }
        LazyColumn(Modifier.fillMaxSize(), state = list) {
            item(key = "new") {
                Row(Modifier.animateItem().fillMaxWidth().heightIn(min = Space.Touch).padding(horizontal = Space.Side), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Text(if (several) "${chosen.size} chosen" else if (card?.to?.isNotEmpty() == true) "In " + (ui.names[card.into] ?: card.to) else if (passed != null) "${fresh.count { it.rel !in passed.orEmpty() }} to go" else if (fresh.isEmpty()) "Nothing new" else "New", style = Heading, color = Calm.Text)
                    if (several) {
                        Spacer(Modifier.weight(1f))
                        if (fresh.any { it.rel !in chosen }) Action("All", { chosen = fresh.mapTo(HashSet()) { it.rel } }, color = Calm.Quiet)
                        Action("Delete", { act.delete(sending); drop() })
                    } else Text(ui.notice, style = Type.Detail, color = Calm.Quiet, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                    // What was just done has the line to itself while it shows.
                    if (!several && card == null && fresh.size > 1 && ui.notice.isEmpty()) Action("Sort one by one", { passed = emptySet(); place = null; hold(fresh.first().rel) }, color = Calm.Quiet, style = Type.Detail)
                }
            }
            items(shown, key = { it.rel }) { c ->
                SwipeToDelete({ next(); act.delete(listOf(c)) }, Modifier.animateItem(), enabled = !several) {
                    NewCard(
                        c, held == c.rel && !several, c.rel in chosen, several, silent = c.rel in ui.silent,
                        words = if (held == c.rel) edit ?: c.words else c.words, onWords = { edit = it },
                        onTap = { if (several) chosen = if (c.rel in chosen) chosen - c.rel else chosen + c.rel else if (held == c.rel) leave() else { hold(c.rel); place = null } },
                        onHold = { hold(null); passed = null; place = null; chosen = chosen + c.rel },
                        onLook = { if (c.url.isNotEmpty() && Links.page(c.url)) act.read(c) else act.open(c) },
                        onDelete = { next(); act.delete(listOf(c)) },
                        onSkip = if (passed == null) null else ({ words()?.let { act.reword(c, it) }; next(skip = true) }),
                        onShow = shower(c, ui, { found -> done = found in ui.finished; todo = found.rawTaskText; drop(); todos = true }, act)?.let { show -> { words()?.let { act.reword(c, it) }; show() } },
                    )
                }
            }
            item(key = "sorted") {
                Text(if (sending.isNotEmpty()) "Tap where it goes" else "Sorted", Modifier.animateItem().padding(start = Space.Side, end = Space.Side, top = 28.dp, bottom = 8.dp), style = Heading, color = Calm.Text)
            }
            fun place(name: String, count: Int, all: (() -> Unit)?, icon: DrawScope.(Color) -> Unit) {
                val here = sorted[name].orEmpty()
                val open = place == name && sending.isEmpty()
                // A calendar event is made one at a time, in the calendar app.
                val target = all != null && (sending.any { it.to != name } || name == InboxCard.KEEP && sending.size == 1) && (name != InboxCard.CALENDAR || sending.size == 1)
                item(key = "place:$name") {
                    PlaceRow(
                        name, if (open || sending.isNotEmpty()) "" else here.firstOrNull()?.title.orEmpty(), if (count > 0 && sending.isEmpty()) "$count" else "",
                        target = target, off = sending.isNotEmpty() && !target, modifier = Modifier.animateItem(), icon = icon,
                    ) {
                        when {
                            // A second tap meant for the last card must not send the next one.
                            target && passed != null && System.nanoTime() - since < 300_000_000 -> Unit
                            target && name == InboxCard.KEEP -> keeping = sending
                            target -> { act.move(sending.filter { it.to != name }, name, words()); next() }
                            here.isEmpty() && all != null -> all()
                            else -> place = if (open) null else name
                        }
                    }
                }
                if (!open) return
                items(here.take(6), key = { "in:${it.rel}" }) { c ->
                    val done = c.tag(ui.today, still) == "Done"
                    Text(
                        c.title, style = Type.Row.copy(fontSize = 16.sp), color = if (done) Calm.Quiet else Calm.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.animateItem().fillMaxWidth().clickable(role = Role.Button) { hold(c.rel); place = null }.padding(start = INDENT, end = Space.Side, top = 12.dp, bottom = 12.dp),
                    )
                }
                if (all != null) item(key = "all:$name") {
                    Text(
                        if (count > 0) "See all $count" else "Open $name", style = Type.Detail, color = Calm.Quiet,
                        modifier = Modifier.animateItem().fillMaxWidth().clickable(role = Role.Button, onClick = all).padding(start = INDENT, end = Space.Side, top = 14.dp, bottom = 18.dp),
                    )
                }
            }
            place(InboxCard.TODO, ui.todos.size, { todos = true; done = false; todo = null }) { drawTodoIcon(it) }
            place(InboxCard.READ, ui.reading, act::toRead) { drawBook(it) }
            place(InboxCard.KEEP, ui.keep.size, act::keep) { drawKeep(it) }
            place(InboxCard.CALENDAR, ui.events, act::calendar) { drawEventIcon(it) }
            // Files go one at a time, and one that never arrived has nothing to send.
            val sendable = if (sending.size == 1) sending.none { it.wordless && it.file.isEmpty() } else sending.none { it.url.isEmpty() && it.file.isNotEmpty() }
            if (sending.isNotEmpty() && ui.agents.isNotEmpty()) item(key = "agents") {
                PlaceRow("Agents", if (sendable) "" else "Files go one at a time".takeIf { sending.size > 1 }.orEmpty(), "", target = sendable, off = !sendable, modifier = Modifier.animateItem(), icon = { drawSend(it) }) {
                    if (passed == null || System.nanoTime() - since >= 300_000_000) handing = sending
                }
            }
            // Sent to an AI app, or filed in Kula: shown, but not somewhere to send things from here.
            if (sending.isEmpty()) (sorted.keys - InboxCard.PLACES).forEach { name -> place(name, sorted.getValue(name).size, null) { drawNote(it) } }
            item(key = "end") { Spacer(Modifier.height(32.dp)) }
        }
    }
}

/** What "Show" does for a card that is already somewhere: its to-do in the list, or its note. */
private fun shower(c: InboxCard, ui: MemoInboxUi, onTodo: (AgendaItem) -> Unit, act: MemoInboxActions): (() -> Unit)? = when {
    c.to == InboxCard.KEEP && c.keepRel in ui.names -> ({ act.openNote(c.keepRel) })
    c.to == InboxCard.TODO && c.line.isNotEmpty() -> {
        val task = TodoFormat.parseTaskText(c.line.removePrefix("- [ ] ")).title
        (ui.todos.firstOrNull { titleOf(it) == task } ?: ui.finished.firstOrNull { titleOf(it) == task })?.let { { onTodo(it) } }
    }
    else -> null
}

internal fun titleOf(todo: AgendaItem) = TodoFormat.parseTaskText(todo.rawTaskText).title

internal val Heading = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
internal val Edge = 16.dp
/** Where words start after an icon, so everything on the page lines up. */
private val INDENT = 66.dp

/** Something that still needs a place. Raised, so it never looks like the list of places; what can be done with it is inside it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NewCard(
    c: InboxCard, open: Boolean, chosen: Boolean, picking: Boolean, silent: Boolean,
    words: String, onWords: (String) -> Unit,
    onTap: () -> Unit, onHold: () -> Unit, onLook: () -> Unit, onDelete: () -> Unit, onSkip: (() -> Unit)?, onShow: (() -> Unit)?,
) {
    val from = listOf(
        c.from.ifEmpty { if (c.file.isNotEmpty()) "File" else if (c.url.isEmpty()) VaultLogic.localStamp(c.created).takeLast(5).takeIf { ':' in it }.orEmpty() else "" },
        if (c.named) "" else if (silent) "It wouldn't say what this is" else "Not read yet",
    ).filter { it.isNotEmpty() }.joinToString(", ")
    // Words can be put right while they are still here, or in a to-do or note. A link's are the site's own.
    val write = open && c.url.isEmpty() && c.words.isNotEmpty() && c.to in setOf("", InboxCard.TODO, InboxCard.KEEP)
    RaisedCard(open || chosen, Modifier.padding(horizontal = Edge, vertical = 4.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).combinedClickable(role = Role.Button, onLongClick = onHold, onClick = onTap).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (picking) CheckBox(chosen, Modifier.padding(horizontal = 1.dp)) else LineIcon(Calm.Quiet) { if (c.file.isNotEmpty()) drawFile(it) else if (c.url.isNotEmpty()) drawLink(it) else drawNote(it) }
            Column(Modifier.weight(1f)) {
                if (write) WordField(words, onWords, Type.Row.copy(color = Calm.Text), Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics { contentDescription = "Words, tap to change" })
                else LinkText(c.title, style = Type.Row, color = Calm.Text, maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis, bare = false)
                val under = if (write) listOf(from, "tap the words to fix them").filter { it.isNotEmpty() }.joinToString(", ").replaceFirstChar { it.uppercase() } else from
                if (under.isNotEmpty()) Text(under, style = Type.Detail, color = Calm.Quiet, maxLines = if (open) 2 else 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (open) {
            if (write) KeepFormat.urlsIn(words).forEach { LinkText(it, Modifier.padding(start = 50.dp, end = 14.dp, bottom = 14.dp), style = Type.Detail, color = Calm.Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            else if (c.about.isNotEmpty()) LinkText(
                c.about, Modifier.padding(start = 50.dp, end = 14.dp, bottom = 14.dp), style = Type.Detail.copy(fontSize = 15.sp, lineHeight = 21.sp),
                color = Calm.Text, maxLines = 8, overflow = TextOverflow.Ellipsis, bare = false,
            )
            CardActions(listOfNotNull(
                (if (c.url.isNotEmpty() && Links.page(c.url)) "Read" else "Open").takeIf { c.url.isNotEmpty() || c.file.isNotEmpty() }?.let { it to onLook },
                onShow?.let { "Show" to it },
                "Delete" to onDelete,
                onSkip?.let { "Skip" to it },
            ))
        }
    }
}

/** One of the places. While something is being sorted, an outline says it can be tapped to put it there. */
@Composable
internal fun PlaceRow(name: String, latest: String, count: String, target: Boolean, off: Boolean, modifier: Modifier, icon: DrawScope.(Color) -> Unit, onClick: () -> Unit) {
    val line by animateColorAsState(if (target) Color(0xFF5A5A5A) else Color.Transparent, tween(200), label = "place outline")
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.padding(horizontal = Edge, vertical = 2.dp).fillMaxWidth().heightIn(min = 60.dp).clip(shape).border(1.dp, line, shape)
            .clickable(enabled = !off, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LineIcon(if (off) Calm.Dim else Calm.Quiet, icon)
        Column(Modifier.weight(1f)) {
            Text(name, style = Type.Row, color = if (off) Calm.Dim else Calm.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (latest.isNotEmpty()) Text(latest, style = Type.Detail, color = Calm.Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (count.isNotEmpty()) Text(count, style = Type.Detail, color = Calm.Quiet)
    }
}
