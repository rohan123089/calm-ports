package com.rohan.calmports.apps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ui.Action
import com.rohan.calmports.ui.Calm
import com.rohan.calmports.ui.Note
import com.rohan.calmports.ui.Space
import com.rohan.calmports.ui.Type
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val TileShape = RoundedCornerShape(14.dp)

/** How far the shelf under the pinned apps is pulled open. */
@Stable
internal class PullShelfState(private val scope: CoroutineScope) {
    /** Pixels showing. */
    var open by mutableFloatStateOf(0f)
        private set
    /** The stop it rests on, or is on its way to. 0 is closed. */
    var at by mutableIntStateOf(0)
        private set
    var hiddenHeight by mutableIntStateOf(0)
    var archivedHeight by mutableIntStateOf(0)
    private var moving: Job? = null
    private var dragging = false

    val stops: List<Float> get() = PullShelf.stops(listOf(hiddenHeight, archivedHeight))

    /** Moves with the finger; returns how much of [dy] it used. */
    fun drag(dy: Float): Float {
        moving?.cancel()
        dragging = true
        val before = open
        open = PullShelf.drag(open, dy, stops)
        return open - before
    }

    fun rest(stop: Int, velocity: Float = 0f) {
        dragging = false
        at = stop.coerceIn(0, stops.lastIndex.coerceAtLeast(0))
        val target = stops.getOrElse(at) { 0f }
        moving?.cancel()
        moving = scope.launch {
            Animatable(open).animateTo(target, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), velocity) { open = value.coerceAtLeast(0f) }
        }
    }

    /** A group grew or went away: stay on the same stop. */
    fun resized() { if (!dragging && (at > 0 || open > 0f)) rest(at) }

    fun next() = rest(if (at >= stops.lastIndex) 0 else at + 1)

    fun close() {
        moving?.cancel()
        dragging = false
        at = 0
        open = 0f
    }

    /** Lets go of the line. */
    fun release(velocity: Float) = rest(PullShelf.settle(open, velocity, stops), velocity)

    val scroll = object : NestedScrollConnection {
        // Pushing up closes the shelf before the list itself moves.
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (source == NestedScrollSource.UserInput && available.y < 0f && open > 0f) Offset(0f, drag(available.y)) else Offset.Zero

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (!dragging) return Velocity.Zero
            val stop = PullShelf.settle(open, available.y, stops)
            // Closed by the drag already: let the rest of the flick scroll the list.
            if (open <= 0f && available.y < 0f) { rest(0); return Velocity.Zero }
            rest(stop, available.y)
            return available
        }
    }
}

@Composable
internal fun rememberPullShelf(): PullShelfState {
    val scope = rememberCoroutineScope()
    return remember { PullShelfState(scope) }
}

internal fun Modifier.pullsShelf(state: PullShelfState, enabled: Boolean): Modifier =
    if (enabled) nestedScroll(state.scroll) else this

/** Hidden apps, then archived ones, uncovered as the list slides down off them; and the line you pull. */
@Composable
internal fun PullShelfView(
    state: PullShelfState,
    hidden: List<PortedApp>,
    archived: List<PortedApp>,
    restoring: Set<String>,
    actions: AppsActions,
) {
    val haptic = LocalHapticFeedback.current
    val keyboard = LocalSoftwareKeyboardController.current
    val stops = state.stops
    LaunchedEffect(stops) { state.resized() }
    var felt by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.at) {
        if (state.at != felt) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (state.at > 0) keyboard?.hide()
        felt = state.at
    }
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().clipToBounds().layout { measurable, constraints ->
                val all = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                layout(all.width, state.open.roundToInt()) { all.place(0, 0) }
            }.then(if (state.at == 0) Modifier.clearAndSetSemantics {} else Modifier),
        ) {
            Column(Modifier.fillMaxWidth()) {
                val none = hidden.isEmpty() && archived.isEmpty()
                Group(Modifier.onSizeChanged { state.hiddenHeight = it.height }, shown = { shownOf(state, 0) }) {
                    if (none) Note("Apps you hide or archive wait here. Long-press an app to put it here.")
                    else if (hidden.isNotEmpty()) ShelfRow("Hidden", hidden, false, restoring, actions)
                }
                Group(Modifier.onSizeChanged { state.archivedHeight = it.height }, shown = { shownOf(state, 1) }) {
                    if (archived.isNotEmpty()) ShelfRow("Archived", archived, true, restoring, actions)
                }
            }
        }
        Box(
            // Only the line opens it: pulling anywhere else leaves the drawer.
            Modifier.fillMaxWidth().height(40.dp)
                .draggable(rememberDraggableState { state.drag(it) }, Orientation.Vertical, onDragStopped = { state.release(it) })
                .clickable(role = Role.Button, onClick = state::next)
                .semantics {
                    contentDescription = "Hidden and archived apps"
                    stateDescription = if (state.at == 0) "Closed" else "Open"
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.width(36.dp).height(2.dp).clip(RoundedCornerShape(1.dp)).background(Calm.Quiet))
        }
    }
}

/** How much of group [index] is uncovered, 0 to 1. */
private fun shownOf(state: PullShelfState, index: Int): Float {
    val top = if (index == 0) 0 else state.hiddenHeight
    val height = if (index == 0) state.hiddenHeight else state.archivedHeight
    return if (height <= 0) 0f else ((state.open - top) / height).coerceIn(0f, 1f)
}

@Composable
private fun Group(modifier: Modifier, shown: () -> Float, content: @Composable () -> Unit) =
    Column(modifier.fillMaxWidth().graphicsLayer { alpha = shown() }) { content() }

@Composable
private fun ShelfRow(title: String, apps: List<PortedApp>, archived: Boolean, restoring: Set<String>, actions: AppsActions) {
    var picked by remember { mutableStateOf<String?>(null) }
    Text(title, style = Type.Label, color = Calm.Quiet, modifier = Modifier.padding(horizontal = Space.Side, vertical = 8.dp))
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = Space.Side, end = Space.Side, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        apps.forEach { app ->
            AppTile(
                app,
                Modifier.width(56.dp),
                archived = archived,
                restoring = app.packageName in restoring,
                onOpen = { actions.open(app) },
                onLongClick = { picked = if (picked == app.packageName) null else app.packageName },
            )
        }
    }
    val app = apps.firstOrNull { it.packageName == picked } ?: return
    AppMenu {
        if (archived) {
            Action("Download", { actions.open(app); picked = null })
            Action("Remove ${app.label}", { actions.forgetApp(app); picked = null }, color = Calm.Quiet)
        } else {
            Action("Unhide ${app.label}", { actions.toggleHidden(app); picked = null })
            RemoveAction(app, actions) { picked = null }
        }
    }
}

/** What you can do with the app you are holding. Goes onto a second line rather than squeezing the last choice out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppMenu(content: @Composable () -> Unit) =
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = Space.Side), horizontalArrangement = Arrangement.spacedBy(24.dp)) { content() }

/** "Archive" and "Delete" when Android can keep its data, only delete when it cannot, nothing for the phone's own apps. */
@Composable
internal fun RemoveAction(app: PortedApp, actions: AppsActions, done: () -> Unit) {
    val how = remember(app.packageName) { actions.removal(app) }
    if (how == Removal.None) return
    if (how == Removal.Archive) Action("Archive", { actions.remove(app, Removal.Archive); done() }, color = Calm.Quiet)
    Action(if (how == Removal.Archive) "Delete" else "Delete, keep here", { actions.remove(app, Removal.Delete); done() }, color = Calm.Quiet)
}

/** One app as an icon with its name. Archived ones have a dashed edge and a quieter icon. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppTile(
    app: PortedApp,
    modifier: Modifier,
    archived: Boolean,
    restoring: Boolean,
    onOpen: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val edge = if (archived) {
            Modifier.drawBehind {
                val line = 1.dp.toPx()
                drawRoundRect(
                    Calm.Quiet,
                    topLeft = Offset(line / 2, line / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - line, size.height - line),
                    cornerRadius = CornerRadius(14.dp.toPx()),
                    style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))),
                )
            }
        } else {
            Modifier
        }
        Box(
            Modifier.fillMaxWidth().widthIn(max = 52.dp).aspectRatio(1f).clip(TileShape).then(edge)
                .combinedClickable(onClickLabel = if (archived) "Download ${app.label}" else "Open ${app.label}", onLongClick = onLongClick, onClick = onOpen),
            contentAlignment = Alignment.Center,
        ) {
            SimpleAppIcon(app, Modifier.size(24.dp), tint = if (archived) Calm.Quiet else Calm.Text)
        }
        Text(
            if (restoring) "Getting" else app.label,
            style = Type.Label.copy(fontSize = 11.sp, letterSpacing = 0.sp),
            color = Calm.Quiet,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
