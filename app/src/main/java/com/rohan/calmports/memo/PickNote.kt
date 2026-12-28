package com.rohan.calmports.memo

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rohan.calmports.keep.KeepNote
import com.rohan.calmports.keep.LabelSense
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Chip
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import com.rohan.calmports.ui.drawKeep
import com.rohan.calmports.ui.drawNote
import com.rohan.calmports.vault.InboxCard

/**
 * A note of its own, or the end of one you already have. The one named in the words comes first. Labels are for the new note, likely
 * ones first, and choosing one also brings up the notes that have it.
 */
@Composable
internal fun PickNote(cards: List<InboxCard>, words: String?, notes: List<KeepNote>, onNew: (labels: List<String>) -> Unit, onNote: (KeepNote) -> Unit) {
    var find by remember { mutableStateOf("") }
    val one = cards.singleOrNull()
    val said = words ?: cards.joinToString("\n") { it.words }
    val sense = remember(notes) { LabelSense(notes) }
    val likely = remember(sense, said) { sense.suggest(said) }
    /** Typed here and not used before. */
    var made by remember { mutableStateOf(emptyList<String>()) }
    var on by remember { mutableStateOf(cards.flatMap { it.labels }.distinct()) }
    var typing by remember { mutableStateOf<String?>(null) }
    val shown = remember(notes, find, said, on) { KeepNote.likelyFirst(notes.filter { n -> cards.none { it.to == InboxCard.KEEP && it.keepRel == n.rel } && n.has(find) }, said).sortedByDescending { n -> n.card.labels.any { it in on } } }
    // A new note makes no sense for something that already is one.
    val fresh = one == null || one.to != InboxCard.KEEP || one.into.isNotEmpty()
    Text(if (one == null) "${cards.size} chosen" else said.lines().first(), Modifier.padding(horizontal = Space.Side, vertical = 8.dp), style = Type.Row, color = Calm.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Input(find, { find = it }, "Find a note", Modifier.padding(horizontal = Space.Side), underline = true)
    if (fresh) {
        // They stay where they are when one is chosen, so a tap never moves the next one from under your finger.
        val all = remember(likely, sense, made) { (cards.flatMap { it.labels } + made + likely + sense.known).distinctBy(LabelSense::key) }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.Side, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            all.forEach { l -> Chip(l, l in on, l in likely) { on = if (l in on) on - l else on + l } }
            Chip("+ Label", false, false) { typing = if (typing == null) "" else null }
        }
        typing?.let { t ->
            Input(
                t, { typing = it }, "Label name", Modifier.padding(horizontal = Space.Side), underline = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { sense.spelled(t).let { l -> if (l.isNotEmpty()) { made = made + l; if (l !in on) on = on + l } }; typing = null }),
            )
        }
    }
    LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
        if (fresh && find.isBlank()) item(key = "new") { PlaceRow("New note", on.joinToString(", "), "", target = true, off = false, modifier = Modifier, icon = { drawNote(it) }, onClick = { onNew(on) }) }
        if (shown.isEmpty()) item(key = "none") { Note(if (find.isBlank()) "No other notes yet." else "No note has that in it.") }
        items(shown, key = { it.rel }) { n ->
            val inside = if (n.isList) n.items.filter { !it.done }.joinToString(", ") { it.text } else n.rest.replace(Regex("\\s+"), " ")
            PlaceRow(n.name, inside.takeIf { it != n.name }.orEmpty().take(120), "", target = false, off = false, modifier = Modifier, icon = { drawKeep(it) }) { onNote(n) }
        }
        item(key = "end") { Spacer(Modifier.height(32.dp)) }
    }
}
