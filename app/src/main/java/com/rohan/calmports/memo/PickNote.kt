package com.rohan.calmports.memo

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import com.rohan.calmports.keep.KeepNote
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.drawKeep
import com.rohan.calmports.ui.drawNote
import com.rohan.calmports.vault.InboxCard

/** A note of its own, or the end of one you already have. The one named in the words comes first. */
@Composable
internal fun PickNote(cards: List<InboxCard>, words: String?, notes: List<KeepNote>, onNew: () -> Unit, onNote: (KeepNote) -> Unit) {
    var find by remember { mutableStateOf("") }
    val one = cards.singleOrNull()
    val said = words ?: cards.joinToString("\n") { it.words }
    val shown = remember(notes, find, said) { KeepNote.likelyFirst(notes.filter { n -> cards.none { it.to == InboxCard.KEEP && it.keepRel == n.rel } && n.has(find) }, said) }
    // A new note makes no sense for something that already is one.
    val fresh = one == null || one.to != InboxCard.KEEP || one.into.isNotEmpty()
    Note(if (one == null) "${cards.size} chosen" else said.lines().first())
    Input(find, { find = it }, "Find a note", Modifier.padding(horizontal = Space.Side), underline = true)
    LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
        if (fresh && find.isBlank()) item(key = "new") { PlaceRow("New note", "", "", target = true, off = false, modifier = Modifier, icon = { drawNote(it) }, onClick = onNew) }
        if (shown.isEmpty()) item(key = "none") { Note(if (find.isBlank()) "No other notes yet." else "No note has that in it.") }
        items(shown, key = { it.rel }) { n ->
            val inside = if (n.isList) n.items.filter { !it.done }.joinToString(", ") { it.text } else n.rest.replace(Regex("\\s+"), " ")
            PlaceRow(n.name, inside.takeIf { it != n.name }.orEmpty().take(120), "", target = false, off = false, modifier = Modifier, icon = { drawKeep(it) }) { onNote(n) }
        }
        item(key = "end") { Spacer(Modifier.height(32.dp)) }
    }
}
