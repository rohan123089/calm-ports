package com.rohan.calmports.keep

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.rohan.calmports.kula.KeepFormat
import com.rohan.calmports.read.Links
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.CheckBox
import com.rohan.calmports.ui.Input
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Screen
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import com.rohan.calmports.vault.SaveResult
import com.rohan.calmports.vault.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Satchel's note colours, its dark set. */
private val TINTS = mapOf(
    "butter" to Color(0xFF3A3321), "blush" to Color(0xFF3B2A26), "sage" to Color(0xFF2B3326), "sky" to Color(0xFF26323A),
    "lilac" to Color(0xFF302B3A), "teal" to Color(0xFF243533), "rose" to Color(0xFF3A262D), "plain" to Color(0xFF141414),
)

private fun tint(name: String) = TINTS[name] ?: TINTS.getValue("plain")
private val Edge = Color(0x22FFFFFF)
/** Second-line text on a coloured note: the usual grey is too faint there. */
private val Soft = Color(0xFFB4B4B4)
private val CardShape = RoundedCornerShape(8.dp)

const val ARCHIVE = "Archive"
const val TRASH = "Trash"

/** Which notes a filter shows: null is everything that is not put away. */
fun shownNotes(notes: List<KeepNote>, filter: String?, query: String): List<KeepNote> = notes.filter { n ->
    when (filter) {
        TRASH -> n.card.trashed
        ARCHIVE -> n.card.archived && !n.card.trashed
        null -> !n.card.archived && !n.card.trashed
        else -> !n.card.archived && !n.card.trashed && filter in n.card.labels
    } && n.has(query)
}

interface KeepActions {
    fun back() {}
    fun open(note: KeepNote?) {}
    fun tick(note: KeepNote, item: KeepFormat.ChecklistLine) {}
    fun move(shown: List<KeepNote>, rel: String, index: Int) {}
    fun undo() {}
}

/** Saving goes on when you leave Keep or press Home right after writing. */
private val saver = CoroutineScope(SupervisorJob() + Dispatchers.Main)

/** Keep, the same notes and the same wall as Kula and Satchel, read from the folder on this phone. [start] is a note to open at once. */
@Composable
fun KeepScreen(vault: Vault, arrived: Int, start: String? = null, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var notes by remember { mutableStateOf<List<KeepNote>?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf("") }
    var undo by remember { mutableStateOf<(() -> SaveResult)?>(null) }
    /** Null is the wall. A new note has no file until something is written in it. */
    var editing by remember { mutableStateOf(start?.let { Editing(it, System.nanoTime()) }) }

    LaunchedEffect(tick, arrived) { withContext(Dispatchers.IO) { runCatching { vault.keepNotes() }.getOrNull() }?.let { notes = it } }

    /** What this screen last wrote in each note, so two quick changes are not mistaken for one made somewhere else. */
    val wrote = remember { java.util.concurrent.ConcurrentHashMap<String, String>() }
    /** The file a new note got, by its place in [Editing], so saving it twice never makes two. */
    val made = remember { HashMap<Long, String>() }

    fun work(done: String, back: (() -> SaveResult)?, op: () -> SaveResult) {
        saver.launch {
            val r = withContext(Dispatchers.IO) { runCatching(op).getOrElse { SaveResult.IoError(it.message.orEmpty()) } }
            notice = if (r == SaveResult.Saved) done else "That didn't save. The note may have changed somewhere else."
            undo = if (r == SaveResult.Saved) back else null
            tick++
        }
    }
    fun change(note: KeepNote, done: String = "", op: (String) -> String) {
        var before = ""
        var after = ""
        work(done, { vault.swapNote(note.rel, after, before) }) {
            vault.changeFile(note.rel, "keep") { now -> before = now; after = op(now); after }
        }
    }

    /**
     * Writes the words you changed, then [op], onto whatever the file says now. If its words were changed somewhere else while the
     * note was open, that version stays and yours becomes a note of its own, so neither is lost.
     */
    fun save(note: KeepNote, title: String, rest: String, changed: Boolean, done: String, op: (String) -> String) {
        var before = ""
        var after = ""
        var clash = false
        work(done, if (done.isEmpty()) null else ({ vault.swapNote(note.rel, after, before) })) {
            val r = vault.changeFile(note.rel, "keep") { now ->
                val n = KeepNote(note.rel, now)
                clash = changed && wrote[note.rel] != now && (n.title != note.title || n.rest != note.rest)
                before = now
                after = op(if (changed && !clash) KeepNote.written(now, title, rest) else now)
                wrote[note.rel] = after
                after
            }
            // The same goes for a note that was deleted somewhere else while you wrote in it.
            if (clash && r == SaveResult.Saved || changed && r == SaveResult.Conflict) {
                var own = ""
                val saved = vault.newKeepNote(KeepFormat.composeBody(title, rest)) { own = it }
                val all = if (own.isEmpty()) null else runCatching { vault.keepNotes() }.getOrNull()
                // Still writing? Then you go on in your own note, not over the other one.
                if (all != null && all.any { it.rel == own }) saver.launch {
                    notes = all
                    editing?.let { if (it.rel == note.rel) editing = it.copy(rel = own) }
                }
                saved
            } else r
        }
    }

    fun saveNew(key: Long, title: String, rest: String): SaveResult = synchronized(made) {
        val rel = made[key]
        if (rel != null) vault.changeFile(rel, "keep") { KeepNote.written(it, title, rest) }
        else vault.newKeepNote(KeepFormat.composeBody(title, rest)) { made[key] = it }
    }

    AnimatedContent(
        editing,
        transitionSpec = {
            (fadeIn(tween(200)) + scaleIn(spring(stiffness = Spring.StiffnessMediumLow), initialScale = if (targetState == null) 1.03f else 0.94f)) togetherWith
                (fadeOut(tween(140)) + scaleOut(tween(180), targetScale = if (targetState == null) 0.94f else 1.03f))
        },
        contentKey = { it?.key },
        label = "keep",
    ) { e ->
        if (e == null) {
            KeepWall(
                notes, notice, undo != null, photo = { rel, m -> VaultPhoto(vault, rel, m) },
                act = object : KeepActions {
                    override fun back() = onClose()
                    override fun open(note: KeepNote?) { notice = ""; undo = null; editing = Editing(note?.rel, System.nanoTime()) }
                    override fun tick(note: KeepNote, item: KeepFormat.ChecklistLine) =
                        change(note) { KeepFormat.tickChecklistItem(it, item.text, !item.done) ?: it }
                    override fun move(shown: List<KeepNote>, rel: String, index: Int) {
                        val ranks = KeepNote.moved(shown, rel, index)
                        if (ranks.isEmpty()) return
                        // Shown in its new place at once; the files follow.
                        notes = notes?.map { n -> ranks[n.rel]?.let { KeepNote(n.rel, KeepFormat.withRank(n.text, it)) } ?: n }?.sortedWith(KeepNote.ORDER)
                        work("", null) {
                            ranks.map { (r, rank) -> vault.changeFile(r, "move note") { KeepFormat.withRank(it, rank) } }.firstOrNull { it != SaveResult.Saved } ?: SaveResult.Saved
                        }
                    }
                    override fun undo() { undo?.let { back -> work("Undone", null, back) } }
                },
            )
        } else {
            val note = notes?.firstOrNull { it.rel == e.rel }
            if (e.rel != null && note == null) { LaunchedEffect(notes) { if (notes != null) editing = null }; return@AnimatedContent }
            val sense = remember(notes) { LabelSense(notes.orEmpty()) }
            KeepEditor(
                note, sense = sense, photo = { rel, m -> VaultPhoto(vault, rel, m) },
                act = object : EditorActions {
                    override fun close(title: String, rest: String, changed: Boolean) {
                        // A note opened from somewhere else goes back there, not to the wall.
                        if (e.rel != null && e.rel == start) onClose() else editing = null
                        if (!changed) return
                        if (note == null) {
                            if (title.isBlank() && rest.isBlank()) return
                            work("Kept", null) { saveNew(e.key, title, rest) }
                            return
                        }
                        save(note, title, rest, true, "", { it })
                    }
                    override fun keep(title: String, rest: String) {
                        if (note != null) return save(note, title, rest, true, "", { it })
                        if (title.isBlank() && rest.isBlank()) return
                        saver.launch {
                            val all = withContext(Dispatchers.IO) { runCatching { saveNew(e.key, title, rest); vault.keepNotes() }.getOrNull() }
                            val rel = synchronized(made) { made[e.key] }
                            if (all == null || all.none { it.rel == rel }) return@launch
                            notes = all
                            if (editing?.key == e.key) editing = e.copy(rel = rel)
                        }
                    }
                    override fun change(title: String, rest: String, changed: Boolean, op: (String) -> String) {
                        if (note != null) save(note, title, rest, changed, "", op)
                    }
                    override fun away(title: String, rest: String, changed: Boolean, done: String, op: (String) -> String) {
                        if (note == null) return
                        editing = null
                        save(note, title, rest, changed, done, op)
                    }
                    override fun openLink(url: String) {
                        if (runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.isFailure) notice = "No app can open this."
                    }
                    override fun openFile(rel: String) {
                        scope.launch {
                            val uri = withContext(Dispatchers.IO) { vault.noteFile(rel) }
                            val ok = uri != null && runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, context.contentResolver.getType(uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                            }.isSuccess
                            if (!ok) notice = "Can't open that file here."
                        }
                    }
                },
            )
        }
    }
}

private data class Editing(val rel: String?, val key: Long)

/** What the wall remembers while a note is in your hand. */
private class DragState {
    var rel by mutableStateOf<String?>(null)
    var pointer by mutableStateOf(Offset.Zero)
    var grab = Offset.Zero
    var settleRel by mutableStateOf<String?>(null)
    val settle = Animatable(Offset.Zero, Offset.VectorConverter)
    var lastSwap = 0L
}

@Composable
fun KeepWall(notes: List<KeepNote>?, notice: String, canUndo: Boolean, photo: @Composable (String, Modifier) -> Unit, act: KeepActions) {
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf<String?>(null) }
    BackHandler {
        when {
            searching -> { searching = false; query = "" }
            filter != null -> filter = null
            else -> act.back()
        }
    }
    Screen {
        Row(
            Modifier.fillMaxWidth().padding(start = Space.Side, end = Space.Side, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Action("Back", { act.back() }, color = Calm.Quiet)
            Row(
                Modifier.weight(1f).heightIn(min = Space.Touch).clip(CircleShape).background(tint("plain")).border(1.dp, Edge, CircleShape)
                    .then(if (searching) Modifier else Modifier.clickable { act.open(null) }).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (searching) Input(query, { query = it }, "Search Keep") else Text("Take a note…", style = Type.Row, color = Calm.Quiet, maxLines = 1)
            }
            Action(if (searching) "Close" else "Search", { searching = !searching; query = "" }, color = Calm.Quiet)
        }
        val all = notes.orEmpty()
        val filters = remember(all) {
            listOf<String?>(null) + all.filter { !it.card.archived && !it.card.trashed }.flatMap { it.card.labels }.distinct().sorted() +
                listOfNotNull(ARCHIVE.takeIf { all.any { n -> n.card.archived && !n.card.trashed } }, TRASH.takeIf { all.any { n -> n.card.trashed } })
        }
        if (filters.size > 1) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                filters.forEach { f -> Action(f ?: "All", { filter = f }, color = if (filter == f) Calm.Text else Calm.Quiet, style = Type.Detail) }
            }
        }
        if (notice.isNotEmpty() || canUndo) {
            Row(Modifier.fillMaxWidth().padding(end = Space.Side), verticalAlignment = Alignment.CenterVertically) {
                Note(notice, Modifier.weight(1f))
                if (canUndo) Action("Undo", act::undo, style = Type.Detail)
            }
        }
        val shown = remember(all, filter, query) { shownNotes(all, filter, query) }
        if (notes != null && shown.isEmpty()) {
            Note(if (query.isNotBlank()) "Nothing matches." else if (filter != null) "Nothing here." else "Tap Take a note to start. Notes from Memo land here too.")
        }
        Wall(shown, canDrag = filter == null && query.isBlank(), photo, act)
    }
}

@Composable
private fun Wall(shown: List<KeepNote>, canDrag: Boolean, photo: @Composable (String, Modifier) -> Unit, act: KeepActions) {
    val grid = rememberLazyStaggeredGridState()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 88.dp.toPx() }
    val drag = remember { DragState() }
    var order by remember { mutableStateOf<List<String>?>(null) }
    val latest by rememberUpdatedState(shown)
    val list = remember(shown, order) { order?.let { o -> val by = shown.associateBy { it.rel }; o.mapNotNull { by[it] } } ?: shown }

    fun at(p: Offset) = grid.layoutInfo.visibleItemsInfo.firstOrNull {
        p.x >= it.offset.x && p.x < it.offset.x + it.size.width && p.y >= it.offset.y && p.y < it.offset.y + it.size.height
    }
    fun home(rel: String) = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == rel }?.let { Offset(it.offset.x.toFloat(), it.offset.y.toFloat()) }

    fun reorder() {
        val rel = drag.rel ?: return
        val o = order ?: return
        val over = at(drag.pointer)?.key as? String ?: return
        val now = System.currentTimeMillis()
        // Pinned notes stay together, and a swap waits a moment so notes never flicker back and forth.
        if (over == rel || now - drag.lastSwap < 140L || latest.firstOrNull { it.rel == rel }?.card?.pinned != latest.firstOrNull { it.rel == over }?.card?.pinned) return
        drag.lastSwap = now
        order = o.toMutableList().also { val to = o.indexOf(over); it.remove(rel); it.add(to, rel) }
    }

    fun drop() {
        val rel = drag.rel ?: return
        val from = home(rel)?.let { drag.pointer - drag.grab - it } ?: Offset.Zero
        val to = order?.indexOf(rel) ?: -1
        scope.launch {
            drag.settle.snapTo(from)
            drag.settleRel = rel
            drag.rel = null
            if (to >= 0 && latest.getOrNull(to)?.rel != rel) act.move(latest, rel, to)
            order = null
            drag.settle.animateTo(Offset.Zero, spring(0.72f, Spring.StiffnessMedium))
            if (drag.settleRel == rel) drag.settleRel = null
        }
    }

    val holding = drag.rel
    LaunchedEffect(holding) {
        while (holding != null) {
            withFrameNanos { }
            val h = grid.layoutInfo.viewportSize.height
            val y = drag.pointer.y
            val dy = when { y < edge -> -(edge - y) / edge * 30f; y > h - edge -> (y - (h - edge)) / edge * 30f; else -> 0f }
            if (dy != 0f) { grid.scrollBy(dy); reorder() }
        }
    }

    LazyVerticalStaggeredGrid(
        StaggeredGridCells.Fixed(2),
        Modifier.fillMaxSize().padding(horizontal = 12.dp).then(
            if (!canDrag) Modifier else Modifier.pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { p ->
                        val rel = at(p)?.key as? String ?: return@detectDragGesturesAfterLongPress
                        drag.settleRel = null
                        drag.grab = p - (home(rel) ?: Offset.Zero)
                        drag.pointer = p
                        order = latest.map { it.rel }
                        drag.rel = rel
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDrag = { c, _ -> if (drag.rel != null) { c.consume(); drag.pointer = c.position; reorder() } },
                    onDragEnd = ::drop, onDragCancel = ::drop,
                )
            },
        ),
        state = grid, userScrollEnabled = drag.rel == null, verticalItemSpacing = 8.dp,
        horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp),
    ) {
        items(list, key = { it.rel }) { n ->
            val held = drag.rel == n.rel
            val lift by animateFloatAsState(if (held) 1f else 0f, spring(0.6f, Spring.StiffnessMedium), label = "lift")
            Box(
                Modifier.animateItem(placementSpec = if (held) null else spring(0.85f, Spring.StiffnessMediumLow))
                    .zIndex(if (held || drag.settleRel == n.rel) 1f else 0f)
                    .graphicsLayer {
                        val t = when {
                            drag.rel == n.rel -> home(n.rel)?.let { drag.pointer - drag.grab - it } ?: Offset.Zero
                            drag.settleRel == n.rel -> drag.settle.value
                            else -> Offset.Zero
                        }
                        translationX = t.x
                        translationY = t.y - lift * 28.dp.toPx()
                        scaleX = 1f + 0.05f * lift
                        scaleY = scaleX
                        rotationZ = -1.2f * lift
                    },
            ) { Face(n, drag.rel == null, photo, act) }
        }
    }
}

/** A note on the wall: its photo, title, first lines or items, and its labels, on its own colour. */
@Composable
private fun Face(n: KeepNote, browsing: Boolean, photo: @Composable (String, Modifier) -> Unit, act: KeepActions) {
    val plainPhoto = n.photos.isNotEmpty() && n.rest.isEmpty() && n.title.lowercase() in setOf("", "photo", "note", "shared photo", "shared file")
    Column(Modifier.fillMaxWidth().clip(CardShape).background(tint(n.card.color)).border(1.dp, Edge, CardShape).clickable(enabled = browsing) { act.open(n) }) {
        n.photos.firstOrNull()?.let { photo(it, Modifier.fillMaxWidth()) }
        if (plainPhoto) return@Column
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (n.card.pinned) Text("Pinned", style = Type.Label, color = Soft)
            if (n.title.isNotEmpty()) Text(n.title, style = Type.Detail.copy(fontWeight = FontWeight.SemiBold), color = Calm.Text, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (n.isList) {
                n.items.sortedBy { it.done }.take(5).forEach { item ->
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = browsing) { act.tick(n, item) }.padding(start = (8 * item.nested.coerceAtMost(2)).dp, top = 3.dp, bottom = 3.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.size(16.dp).border(1.5.dp, Soft, RoundedCornerShape(3.dp)).background(if (item.done) Soft else Color.Transparent, RoundedCornerShape(3.dp)))
                        Text(item.text, style = Type.Detail, color = if (item.done) Soft else Calm.Text, textDecoration = if (item.done) TextDecoration.LineThrough else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (n.items.size > 5) Text("${n.items.size - 5} more", style = Type.Label, color = Soft)
            } else if (n.rest.isNotEmpty()) {
                Text(n.rest.take(400), style = Type.Detail, color = Soft, maxLines = 6, overflow = TextOverflow.Ellipsis)
            }
            n.files.firstOrNull()?.let { Text(if (it.kind == "voice") "Voice note" else it.label, style = Type.Label, color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val foot = listOfNotNull(n.links.firstOrNull()?.let(Links::host)?.takeIf { it.isNotEmpty() }, n.remind.takeIf { it.isNotEmpty() }) + n.card.labels.take(3)
            if (foot.isNotEmpty()) Text(foot.joinToString("   "), style = Type.Label, color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

interface EditorActions {
    fun close(title: String, rest: String, changed: Boolean) {}
    /** Saves the words without leaving, because the screen is going away by itself. */
    fun keep(title: String, rest: String) {}
    /** Changes the note and stays in it. Unsaved words go along. */
    fun change(title: String, rest: String, changed: Boolean, op: (String) -> String) {}
    /** Puts the note away and goes back to the wall. */
    fun away(title: String, rest: String, changed: Boolean, done: String, op: (String) -> String) {}
    fun openLink(url: String) {}
    fun openFile(rel: String) {}
}

/** The note itself, full screen on its own colour. It saves when you leave. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeepEditor(note: KeepNote?, photo: @Composable (String, Modifier) -> Unit, act: EditorActions, sense: LabelSense = LabelSense(emptyList())) {
    var title by remember { mutableStateOf(note?.title.orEmpty()) }
    var rest by remember { mutableStateOf(note?.rest.orEmpty()) }
    // The note reloads after each change; anything typed since then stays.
    var base by remember { mutableStateOf(title to rest) }
    LaunchedEffect(note?.text) {
        if (note == null) return@LaunchedEffect
        if (title == base.first) title = note.title
        if (rest == base.second) rest = note.rest
        base = note.title to note.rest
    }
    var item by remember { mutableStateOf("") }
    var label by remember { mutableStateOf<String?>(null) }
    // Asked at the moment of saving, never remembered from an earlier drawing of the screen.
    fun changed() = title != base.first || rest != base.second
    fun change(op: (String) -> String) = act.change(title, rest, changed(), op)
    var left by remember { mutableStateOf(false) }
    fun away(done: String, op: (String) -> String) { left = true; act.away(title, rest, changed(), done, op) }
    fun close() {
        // An item typed but not added yet is still something you wrote.
        if (note != null && item.isNotBlank()) away("") { KeepNote.withItem(KeepNote(note.rel, it), item) }
        else { left = true; act.close(title, rest, changed()) }
    }
    // Home, a call or another app can take this screen away without Back, so what you wrote is saved then too.
    fun keep() {
        if (left) return
        if (note != null && item.isNotBlank()) { val t = item; item = ""; change { KeepNote.withItem(KeepNote(note.rel, it), t) } }
        else if (changed()) act.keep(title, rest)
    }
    // Written as { } because two references to a local function count as the same, and the newer one would be thrown away.
    val keepNow by rememberUpdatedState({ keep() })
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { keepNow() }
    DisposableEffect(Unit) { onDispose { keepNow() } }
    BackHandler { close() }
    Column(Modifier.fillMaxSize().background(tint(note?.card?.color ?: "plain")).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Action("Back", { close() }, Modifier.weight(1f), color = Soft)
            if (note != null) {
                if (note.card.trashed) Action("Restore", { away("Restored") { KeepFormat.withTrashed(it, false) } })
                else {
                    Action(if (note.card.pinned) "Unpin" else "Pin", { change { KeepFormat.withPinned(it, !note.card.pinned) } }, color = Soft)
                    Action(
                        if (note.card.archived) "Unarchive" else "Archive",
                        { away(if (note.card.archived) "Back on the wall" else "Archived") { KeepFormat.withArchived(it, !note.card.archived) } }, color = Soft,
                    )
                    Action("Trash", { away("Moved to Trash") { KeepFormat.withTrashed(it, true) } }, color = Soft)
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.Side, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            note?.photos?.forEach { photo(it, Modifier.fillMaxWidth().clip(CardShape).clickable { act.openFile(it) }) }
            Words(title, { title = it }, "Title", big = true)
            if (note != null && note.isList) {
                if (note.aside.isNotEmpty()) Text(note.aside, style = Type.Row, color = Soft)
                note.items.sortedBy { it.done }.forEach { line ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = Space.Touch).clickable { change { KeepFormat.tickChecklistItem(it, line.text, !line.done) ?: it } }.padding(start = (16 * line.nested.coerceAtMost(3)).dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CheckBox(line.done)
                        Text(line.text, style = Type.Row, color = if (line.done) Soft else Calm.Text, textDecoration = if (line.done) TextDecoration.LineThrough else null)
                    }
                }
                val add = { if (item.isNotBlank()) { val t = item; item = ""; change { KeepNote.withItem(KeepNote(note.rel, it), t) } } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Input(item, { item = it }, "Add item", Modifier.weight(1f), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }))
                    if (item.isNotBlank()) Action("Add", add)
                }
            } else {
                Words(rest, { rest = it }, "Note", big = false)
            }
            note?.links?.forEach { url -> Text(Links.host(url).ifEmpty { url }, style = Type.Detail.copy(textDecoration = TextDecoration.Underline), color = Calm.Text, modifier = Modifier.heightIn(min = 40.dp).clickable { act.openLink(url) }) }
            note?.files?.forEach { f -> Action(if (f.kind == "voice") "Play voice note" else f.label, { act.openFile(f.rel) }, color = Soft) }
            if (note != null && note.remind.isNotEmpty()) Text("Reminder: ${note.remind}", style = Type.Detail, color = Soft)
            if (note != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.Center) {
                note.card.labels.forEach { l -> Action("$l ×", { change { t -> KeepFormat.withLabels(t, note.card.labels - l) } }, style = Type.Detail) }
                val adding = label
                fun give(l: String) { label = null; change { t -> KeepFormat.withLabels(t, (KeepFormat.parseCard(t).labels + l).distinct()) } }
                // What fits the note, or while you type, the labels of yours that start that way.
                val offer = remember(sense, adding, title, rest, note.card.labels) {
                    if (adding.isNullOrBlank()) sense.suggest("$title\n$rest", note.card.labels, note.rel)
                    else sense.known.filter { it.startsWith(adding.trim(), ignoreCase = true) && it !in note.card.labels }.take(4)
                }
                offer.forEach { l -> Action("+ $l", { give(l) }, style = Type.Detail) }
                if (adding == null) Action("+ Label", { label = "" }, color = Soft, style = Type.Detail)
                else Input(
                    adding, { label = it }, "Label name", keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        val l = sense.spelled(adding)
                        if (l.isNotEmpty()) give(l) else label = null
                    }),
                )
            }
        }
        if (note != null) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.Side, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            KeepFormat.COLORS.forEach { c ->
                Box(
                    Modifier.size(32.dp).clip(CircleShape).background(tint(c)).border(if (c == note.card.color) 2.dp else 1.dp, if (c == note.card.color) Calm.Text else Color(0x55FFFFFF), CircleShape)
                        .semantics { contentDescription = c }.clickable { change { KeepFormat.withColor(it, c) } },
                )
            }
            if (!note.isList) Action("Checklist", { change(KeepFormat::asChecklist) }, color = Soft)
        }
    }
}

@Composable
private fun Words(value: String, onChange: (String) -> Unit, hint: String, big: Boolean) {
    val style = if (big) Type.Title else Type.Row.copy(lineHeight = Type.Title.lineHeight)
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth().heightIn(min = if (big) 0.dp else 200.dp), textStyle = style.copy(color = Calm.Text), cursorBrush = SolidColor(Calm.Text),
        decorationBox = { inner -> Box { if (value.isEmpty()) Text(hint, style = style, color = Soft); inner() } },
    )
}

private val shots = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

@Composable
private fun VaultPhoto(vault: Vault, rel: String, modifier: Modifier) {
    val context = LocalContext.current
    val shot by produceState(shots.get(rel), rel) {
        if (value == null) value = withContext(Dispatchers.IO) { runCatching { decode(context, vault, rel) }.getOrNull() }?.also { shots.put(rel, it) }
    }
    val b = shot
    if (b == null) Box(modifier.aspectRatio(1.6f).background(Color(0x11FFFFFF)))
    else Image(b.asImageBitmap(), "Photo", modifier.aspectRatio((b.width.toFloat() / b.height).coerceIn(0.9f, 2f)), contentScale = ContentScale.Crop)
}

private fun decode(context: Context, vault: Vault, rel: String): Bitmap? {
    val uri = vault.noteFile(rel) ?: return null
    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
        val most = maxOf(info.size.width, info.size.height)
        if (most > 960) d.setTargetSize((info.size.width * 960L / most).toInt().coerceAtLeast(1), (info.size.height * 960L / most).toInt().coerceAtLeast(1))
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
}
