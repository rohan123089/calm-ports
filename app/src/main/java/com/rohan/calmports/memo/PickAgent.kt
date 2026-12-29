package com.rohan.calmports.memo

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rohan.calmports.agents.Agent
import com.rohan.calmports.agents.AgentJob
import com.rohan.calmports.agents.Readiness
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import com.rohan.calmports.ui.drawNote
import com.rohan.calmports.ui.drawSend
import com.rohan.calmports.vault.InboxCard

/** Who gets it: a new chat with an agent, or one you already have. What to do with it is up to you to say. */
@Composable
internal fun PickAgent(
    cards: List<InboxCard>, words: String?, agents: Map<Agent, Readiness>, chats: List<AgentJob>,
    onFix: (Agent) -> Unit, onPick: (to: Agent, chat: AgentJob?, ask: String) -> Unit,
) {
    var ask by remember { mutableStateOf("") }
    val one = cards.singleOrNull()
    val file = one != null && one.url.isEmpty() && one.file.isNotEmpty()
    Text(if (one == null) "${cards.size} chosen" else if (one.url.isEmpty()) (words ?: one.words).lines().first() else one.title, Modifier.padding(horizontal = Space.Side, vertical = 8.dp), style = Type.Row, color = Calm.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Input(ask, { ask = it }, "What should it do? You can leave this empty", Modifier.padding(horizontal = Space.Side), singleLine = false, underline = true)
    // The rest are typed for you. A file has to be handed over by the phone, so the last tap is yours.
    if (file) Note("The file opens in the app you pick. Press send there.")
    // A file needs only the app, not the access that typing does.
    fun ready(a: Agent) = agents[a] == Readiness.Ready || file && agents[a] != null && agents[a] != Readiness.Missing
    LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
        items(agents.keys.sortedBy { !ready(it) }, key = { it.name }) { a ->
            val ok = ready(a)
            PlaceRow(a.label, if (ok) goodAt(a) else agents.getValue(a).words, if (ok) "" else "Fix", target = ok, off = false, modifier = Modifier, icon = { drawSend(it) }) { if (ok) onPick(a, null, ask) else onFix(a) }
        }
        val open = if (file) emptyList() else chats.filter { c -> c.place.agent?.let(::ready) == true }
        if (open.isNotEmpty()) item(key = "chats") { Text("Carry on with", Modifier.padding(start = Space.Side, end = Space.Side, top = 28.dp, bottom = 8.dp), style = Heading, color = Calm.Text) }
        items(open, key = { "chat:${it.id}" }) { c ->
            PlaceRow(c.title, c.place.label, "", target = false, off = false, modifier = Modifier, icon = { drawNote(it) }) { c.place.agent?.let { onPick(it, c, ask) } }
        }
        item(key = "end") { Spacer(Modifier.height(32.dp)) }
    }
}
