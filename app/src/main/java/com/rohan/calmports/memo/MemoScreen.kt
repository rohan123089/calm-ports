package com.rohan.calmports.memo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rohan.calmports.agents.Agent
import com.rohan.calmports.agents.AgentJob
import com.rohan.calmports.agents.Readiness
import com.rohan.calmports.inbox.BtnStyle
import com.rohan.calmports.inbox.PillButton
import com.rohan.calmports.plan.Choice
import com.rohan.calmports.plan.Step
import com.rohan.calmports.plan.Template
import com.rohan.calmports.plan.Templates
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Rule
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.SectionLabel
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import kotlinx.coroutines.delay
import java.time.LocalDate

enum class MemoStage { Closed, Recording, Typing, Check, Fill }

/** A line typed for a job that already exists, such as a reply. */
class MemoAsk(val title: String, val hint: String, val button: String = "Send", val onSend: (String) -> Unit)

/** The one drawer that picks a place. [all] offers to change every agent piece at once. */
class PlacePick(
    val title: String = "Send to",
    val current: Place? = null,
    val decide: Boolean = false,
    val all: Boolean = false,
    val places: Boolean = false,
    val not: Agent? = null,
    val chats: List<AgentJob> = emptyList(),
    val onDecide: () -> Unit = {},
    val onChat: (AgentJob) -> Unit = {},
    val onLeaveOut: (() -> Unit)? = null,
    val onPick: (Place, Boolean) -> Unit,
)

/** A template being filled in, for [day]. */
class Filling(val template: Template, val day: LocalDate, val choices: List<Choice>, values: List<String>, picked: Map<Int, Choice> = emptyMap()) {
    var values by mutableStateOf(values)
    var tip by mutableStateOf("")
    /** The line whose to-dos are showing. */
    var at by mutableIntStateOf(-1)
    private var picked = picked
    val empty get() = values.all { it.isBlank() }

    fun set(i: Int, text: String) { values = values.mapIndexed { k, v -> if (k == i) text else v }; tip = "" }
    fun pick(i: Int, c: Choice) { picked = picked + (i to c); set(i, c.text); at = -1 }
    fun hear(words: String) { values = Templates.fill(words, template.lines, values); tip = "" }

    /** The to-do a line was picked from, unless its words were changed since. */
    fun source(i: Int): Choice? = picked[i]?.takeIf { it.rel.isNotEmpty() && it.text == values[i].trim() }

    /** What to offer under a line: everything when it is empty, then whatever matches what you type. */
    fun offers(i: Int): List<Choice> {
        val typed = values[i].trim()
        val used = values.map { it.trim().lowercase() }
        return choices.filter { it.text.trim().lowercase() !in used && it.text.contains(typed, ignoreCase = true) }.take(4)
    }

    fun steps() = template.lines.indices.filter { values[it].isNotBlank() }.map { i ->
        val from = source(i)
        Step(template.lines[i], values[i].trim(), rel = from?.rel.orEmpty(), raw = from?.raw.orEmpty())
    }
}

class MemoState {
    var filling by mutableStateOf<Filling?>(null)
    /** Closed before it was saved, so opening it again carries on. */
    var kept: Filling? = null
    var stage by mutableStateOf(MemoStage.Closed)
    var text by mutableStateOf("")
    var to by mutableStateOf<Place?>(null)
    var parts by mutableStateOf<List<Part>>(emptyList())
    var ask by mutableStateOf<MemoAsk?>(null)
    var pick by mutableStateOf<PlacePick?>(null)
    var tip by mutableStateOf(TIP)
    val open get() = stage != MemoStage.Closed || pick != null

    fun type(draft: String) { ask = null; to = null; text = draft; stage = MemoStage.Typing }
    fun ask(a: MemoAsk) { ask = a; text = ""; to = null; stage = MemoStage.Typing }
    fun fill(f: Filling) { ask = null; kept = null; filling = f; stage = MemoStage.Fill }
    fun check(p: List<Part>) { ask = null; parts = p; tip = TIP; stage = MemoStage.Check }
    /** Leaves the rest as it was, so it can fade out unchanged. Opening it again starts fresh. */
    fun close() {
        if (stage == MemoStage.Fill) kept = filling?.takeUnless { it.empty }
        stage = MemoStage.Closed
        pick = null
    }

    companion object { const val TIP = "Tap the words to fix them, or the place to change it." }
}

interface MemoActions {
    fun typed(text: String) {}
    fun discard() {}
    fun next() {}
    fun go() {}
    fun fix(agent: Agent) {}
    fun holdStart() {}
    fun holdEnd() {}
    fun template(t: Template) {}
    fun save() {}
}

/** What the place button under a piece says. */
fun placeLabel(p: Part, parts: List<Part>, readiness: Map<Agent, Readiness>, jobs: List<AgentJob>): String {
    val name = p.place.label
    val chat = p.chat?.let { id -> jobs.firstOrNull { it.id == id } }
    return when {
        p.place.agent != null && readiness[p.place.agent] != Readiness.Ready -> "$name, kept until it's ready"
        chat != null -> "$name, in \u201C${chat.title}\u201D"
        p.lostChat.isNotEmpty() -> "$name, new chat. No \u201C${p.lostChat}\u201D found"
        p.unsure -> "$name for now, not sure"
        p.after != null && p.place.agent != null && parts.getOrNull(p.after)?.place?.agent != null ->
            if (p.after == parts.indexOf(p) - 1) "$name, after the one above" else "$name, after part ${p.after + 1}"
        p.picked -> "$name, picked for you"
        else -> name
    }
}

/** Everything Memo shows on top of Home and the Inbox. */
@Composable
fun MemoContent(
    s: MemoState,
    words: String,
    level: Float,
    listening: Boolean,
    readiness: Map<Agent, Readiness>,
    jobs: List<AgentJob>,
    nextLabel: String,
    act: MemoActions,
    autoFocus: Boolean = true,
    templates: List<Template> = emptyList(),
) {
    var last by remember { mutableStateOf(s.stage) }
    if (s.stage != MemoStage.Closed) last = s.stage
    AnimatedVisibility(s.stage != MemoStage.Closed, enter = fadeIn(), exit = fadeOut()) {
        // Nothing underneath should react while this is open.
        Box(Modifier.fillMaxSize().background(Calm.Black).clickable(remember { MutableInteractionSource() }, null) {}) {
            when (last) {
                MemoStage.Recording -> Recording(words, level)
                MemoStage.Typing -> Typing(s, nextLabel, act, autoFocus, templates)
                MemoStage.Check -> Check(s, words, listening, readiness, jobs, act)
                MemoStage.Fill -> s.filling?.let { FillIn(it, words, listening, act) }
                MemoStage.Closed -> Unit
            }
        }
        BackHandler(enabled = (s.stage == MemoStage.Typing || s.stage == MemoStage.Check || s.stage == MemoStage.Fill) && s.pick == null) { act.discard() }
    }
    PlaceDrawer(s, readiness, act)
}

@Composable
private fun Recording(words: String, level: Float) {
    val loud by animateFloatAsState(level, label = "level")
    Screen {
        Spacer(Modifier.height(28.dp))
        Canvas(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = Space.Side).semantics { contentDescription = "Recording" }) {
            // The same row of dots as Home, rising with your voice.
            val step = size.width / 24
            repeat(24) { i ->
                val lift = loud * (0.35f + 0.65f * kotlin.math.abs(kotlin.math.sin(i * 1.7f))) * size.height * 0.42f
                val x = step * (i + 0.5f)
                drawLine(Calm.Text, Offset(x, center.y - lift), Offset(x, center.y + lift + 0.1f), 6.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        val scroll = rememberScrollState()
        LaunchedEffect(words) { scroll.animateScrollTo(scroll.maxValue) }
        Text(
            words.replace('\n', ' ').ifEmpty { "Listening" },
            style = Type.Title,
            color = if (words.isEmpty()) Calm.Quiet else Calm.Text,
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = Space.Side, vertical = 20.dp),
        )
        Rule()
        Note("Let go when you're done", Modifier.padding(vertical = 12.dp))
    }
}

/** The lines of a template, each with a few to-dos to tap instead of typing. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FillIn(f: Filling, words: String, listening: Boolean, act: MemoActions) {
    val keys = LocalFocusManager.current
    Screen {
        val names = f.template.lines.take(2)
        // What it hears stays put; the rest scrolls, so a keyboard leaves room for the line and its to-dos.
        val now = if (listening) words.replace('\n', ' ').ifEmpty { "Listening" } else f.tip
        if (now.isNotEmpty()) Note(now, Modifier.padding(top = 12.dp))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(f.template.name, style = Type.Title, color = Calm.Text, modifier = Modifier.padding(start = Space.Side, end = Space.Side, top = 20.dp))
            Note(if (names.size == 2) "Tap a line, or hold to say \u201C${names[0]} \u2026 ${names[1]} \u2026\u201D" else "Tap a line, or hold to say it")
            f.template.lines.forEachIndexed { i, label ->
                val view = remember { BringIntoViewRequester() }
                // The keyboard and the to-dos take a moment to arrive.
                LaunchedEffect(f.at == i) { if (f.at == i) repeat(3) { delay(250); view.bringIntoView() } }
                Column(Modifier.bringIntoViewRequester(view)) {
                    SectionLabel(label)
                    BasicTextField(
                        value = f.values[i],
                        onValueChange = { f.set(i, it.replace('\n', ' ')) },
                        textStyle = Type.Row.copy(color = Calm.Text),
                        cursorBrush = SolidColor(Calm.Text),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.Side).onFocusChanged { if (it.isFocused) f.at = i }
                            .semantics { contentDescription = label },
                        decorationBox = { inner ->
                            Box(Modifier.heightIn(min = Space.Touch).padding(vertical = 10.dp), contentAlignment = Alignment.CenterStart) {
                                if (f.values[i].isEmpty()) Text("Nothing yet", style = Type.Row, color = Calm.Quiet)
                                inner()
                            }
                        },
                    )
                    AnimatedVisibility(f.at == i && !listening) {
                        Column {
                            f.offers(i).forEach { c ->
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = Space.Touch).clickable { keys.clearFocus(); f.pick(i, c) }.padding(start = Space.Side + 14.dp, end = Space.Side),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) { Text(c.text, style = Type.Detail, color = Calm.Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                }
                Rule()
            }
        }
        Rule()
        HoldRow(act, ink = Calm.Text) { PillButton("Save", BtnStyle.Primary, onClick = { keys.clearFocus(); act.save() }, enabled = !f.empty, modifier = Modifier.heightIn(min = Space.Touch)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Typing(s: MemoState, nextLabel: String, act: MemoActions, autoFocus: Boolean, templates: List<Template>) {
    val focus = remember { FocusRequester() }
    val keys = LocalFocusManager.current
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Screen {
        s.ask?.let { Text(it.title, style = Type.Title, color = Calm.Text, modifier = Modifier.padding(start = Space.Side, end = Space.Side, top = 20.dp)) }
        BasicTextField(
            value = s.text,
            onValueChange = { s.text = it; act.typed(it) },
            textStyle = Type.Title.copy(color = Calm.Text, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
            cursorBrush = SolidColor(Calm.Text),
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = Space.Side, vertical = 20.dp).focusRequester(focus),
            decorationBox = { inner ->
                Box {
                    if (s.text.isEmpty()) Text(s.ask?.hint ?: "What do you need?", style = Type.Title.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = Calm.Quiet)
                    inner()
                }
            },
        )
        if (s.ask == null && s.text.isBlank() && templates.isNotEmpty()) FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            templates.forEach { t -> Action(t.name, { keys.clearFocus(); act.template(t) }) }
        }
        Rule()
        if (s.ask == null) {
            Action(
                s.to?.label ?: "Let it decide",
                {
                    keys.clearFocus()
                    s.pick = PlacePick(current = s.to, decide = true, places = true, onDecide = { s.to = null }, onPick = { p, _ -> s.to = p })
                },
                Modifier.fillMaxWidth().padding(horizontal = Space.Side),
            )
            Rule()
        }
        Buttons("Discard", act::discard, nextLabel, act::next, enabled = s.text.isNotBlank())
    }
}

@Composable
private fun Check(s: MemoState, words: String, listening: Boolean, readiness: Map<Agent, Readiness>, jobs: List<AgentJob>, act: MemoActions) {
    val keys = LocalFocusManager.current
    Screen {
        Note(if (listening) words.replace('\n', ' ').ifEmpty { "Listening" } else s.tip, Modifier.padding(top = 12.dp))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            s.parts.forEachIndexed { i, p ->
                Column(Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 14.dp)) {
                    BasicTextField(
                        value = p.text,
                        onValueChange = { v -> s.parts = s.parts.mapIndexed { k, old -> if (k == i) old.copy(text = v) else old } },
                        textStyle = Type.Row.copy(color = Calm.Text),
                        cursorBrush = SolidColor(Calm.Text),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Part ${i + 1}, words" },
                        decorationBox = { inner -> Box { if (p.text.isEmpty()) Text("Left out", style = Type.Row, color = Calm.Quiet); inner() } },
                    )
                    Spacer(Modifier.height(8.dp))
                    PillButton(placeLabel(p, s.parts, readiness, jobs), BtnStyle.Secondary, onClick = {
                        keys.clearFocus()
                        s.pick = pickFor(s, i, jobs)
                    })
                }
                Rule()
            }
        }
        Rule()
        HoldRow(act, "Hold to change") {
            PillButton("Go", BtnStyle.Primary, onClick = act::go, enabled = s.parts.any { it.text.isNotBlank() }, modifier = Modifier.heightIn(min = Space.Touch))
        }
    }
}

/** Discard, a word to hold and speak, and the way on. */
@Composable
private fun HoldRow(act: MemoActions, hold: String = "Hold to speak", ink: Color = Calm.Quiet, go: @Composable () -> Unit) {
    val start by rememberUpdatedState(act::holdStart)
    val end by rememberUpdatedState(act::holdEnd)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Action("Discard", act::discard, color = Calm.Quiet)
        Box(
            Modifier.heightIn(min = Space.Touch).pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    start()
                    try { waitForUpOrCancellation() } finally { end() }
                }
            },
            contentAlignment = Alignment.Center,
        ) { Text(hold, style = Type.Row, color = ink, maxLines = 1) }
        go()
    }
}

private fun pickFor(s: MemoState, i: Int, jobs: List<AgentJob>): PlacePick {
    val part = s.parts[i]
    fun moved(p: Part, to: Place) = p.copy(place = to, picked = false, unsure = false, named = true, chat = null, lostChat = "")
    return PlacePick(
        current = part.place.takeIf { part.chat == null },
        all = s.parts.count { it.place.agent != null } > 1,
        places = true,
        chats = recentChats(jobs),
        onChat = { j ->
            s.parts = s.parts.mapIndexed { k, p -> if (k == i) moved(p, j.place).copy(chat = j.id) else p }
        },
        onLeaveOut = { s.parts = MemoParser.without(s.parts, i) },
        onPick = { to, all ->
            s.parts = s.parts.mapIndexed { k, p -> if (k == i || (all && p.place.agent != null)) moved(p, to) else p }
        },
    )
}

/** Chats something was really sent to, newest first. */
fun recentChats(jobs: List<AgentJob>) = jobs.filter {
    it.place.agent != null && it.anchor.isNotEmpty() &&
        it.state in setOf(com.rohan.calmports.agents.JobState.Sent, com.rohan.calmports.agents.JobState.Answered, com.rohan.calmports.agents.JobState.Done)
}.sortedByDescending { it.sentAt }.take(2)

@Composable
private fun Buttons(left: String, onLeft: () -> Unit, right: String, onRight: () -> Unit, enabled: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Action(left, onLeft, color = Calm.Quiet)
        PillButton(right, BtnStyle.Primary, onClick = onRight, enabled = enabled, modifier = Modifier.heightIn(min = Space.Touch))
    }
}

/** Tap, slide up, tap your pick, gone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaceDrawer(s: MemoState, readiness: Map<Agent, Readiness>, act: MemoActions) {
    var shown by remember { mutableStateOf<PlacePick?>(null) }
    if (s.pick != null) shown = s.pick
    val open = s.pick != null
    AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(remember { MutableInteractionSource() }, null) { s.pick = null }.semantics { contentDescription = "Close" })
        BackHandler { s.pick = null }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(open, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            val p = shown ?: return@AnimatedVisibility
            var all by remember(p) { mutableStateOf(false) }
            fun close(then: () -> Unit) { s.pick = null; then() }
            Column(
                Modifier.fillMaxWidth().background(Color(0xFF0E0E0E)).clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = Space.Side),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(p.title, style = Type.Title, color = Calm.Text)
                    if (p.all) Action(
                        if (all) "All agent parts" else "Just this part", { all = !all },
                        color = if (all) Calm.Text else Calm.Quiet, style = Type.Detail, align = Alignment.CenterEnd,
                    )
                }
                if (p.decide) DrawerRow("Let it decide", "Splits the memo and picks for you", if (p.current == null) "\u2713" else "") { close(p.onDecide) }
                val agents = Agent.entries.filter { it != p.not }.sortedBy { readiness[it] != Readiness.Ready }
                agents.forEach { a ->
                    val state = readiness[a] ?: Readiness.Missing
                    val place = Place.of(a)
                    if (state == Readiness.Ready) DrawerRow(a.label, goodAt(a), if (p.current == place) "\u2713" else "") { close { p.onPick(place, all) } }
                    else DrawerRow(a.label, state.words, "Fix", dim = true) { close { act.fix(a) } }
                }
                if (p.chats.isNotEmpty()) {
                    SectionLabel("Carry on with")
                    p.chats.forEach { j -> DrawerRow(j.title, j.place.label, "") { close { p.onChat(j) } } }
                }
                if (p.places) FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Place.notAgents.forEach { x ->
                        PillButton(x.label, BtnStyle.Ghost, selected = p.current == x, onClick = { close { p.onPick(x, false) } }, modifier = Modifier.heightIn(min = Space.Touch))
                    }
                    p.onLeaveOut?.let { leave -> PillButton("Leave out", BtnStyle.Ghost, onClick = { close(leave) }, modifier = Modifier.heightIn(min = Space.Touch)) }
                }
            }
        }
    }
}

private fun goodAt(a: Agent) = when (a) {
    Agent.Claude -> "Thinking, writing, code"
    Agent.ChatGpt -> "Questions, writing, code"
    Agent.Antigravity -> "Building and fixing code"
    Agent.Instinct -> "Errands and bookings"
}

@Composable
private fun DrawerRow(title: String, detail: String, mark: String, dim: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick).padding(horizontal = Space.Side, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.Row, color = if (dim) Calm.Quiet else Calm.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = Type.Detail, color = Calm.Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (mark.isNotEmpty()) Text(mark, style = Type.Row, color = Calm.Text)
    }
}
