package com.rohan.calmports.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rohan.calmports.ports.FeedLimit
import com.rohan.calmports.reader.interpret.ActionSpec
import com.rohan.calmports.reader.interpret.Block
import com.rohan.calmports.reader.interpret.ButtonBlock
import com.rohan.calmports.reader.interpret.FieldBlock
import com.rohan.calmports.reader.interpret.ItemBlock
import com.rohan.calmports.reader.interpret.TextBlock
import com.rohan.calmports.service.Session

/**
 * The quiet version of whatever the real app is showing: text rows on black, no images, no
 * badges, no motion. Taps go back to the real app through [Session].
 */
@Composable
fun CalmScreen(session: Session) {
    val projection by session.state.collectAsState()
    val model = projection.model
    var optionsOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = optionsOpen) { optionsOpen = false }

    Column(
        Modifier
            .fillMaxSize()
            .background(Calm.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        TopBar(
            title = model?.title ?: session.app.label,
            actions = model?.actions.orEmpty(),
            hasOptions = true,
            onBack = session::back,
            onExit = session::close,
            onAction = { session.pressAction(it.handle) },
            onOptions = { optionsOpen = !optionsOpen },
        )
        HorizontalDivider(color = Calm.Line)
        if (optionsOpen) {
            Column(Modifier.fillMaxWidth()) {
                model?.options.orEmpty().forEach { spec ->
                    Text(
                        spec.label,
                        color = if (spec.selected) Calm.Text else Calm.Quiet,
                        fontSize = 18.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { optionsOpen = false; session.pressAction(spec.handle) }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                    )
                }
                Text(
                    "Show the real app",
                    color = Calm.Quiet,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { optionsOpen = false; session.showOriginal() }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                )
                Text(
                    "Switch app (Recents)",
                    color = Calm.Quiet,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { optionsOpen = false; session.recents() }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                )
                Text(
                    "Take screenshot",
                    color = Calm.Quiet,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { optionsOpen = false; session.screenshot() }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                )
                Text(
                    "Split screen",
                    color = Calm.Quiet,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { optionsOpen = false; session.splitScreen() }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                )
                listOf("Copy screen, text hidden" to true, "Copy screen, full text" to false).forEach { (label, hide) ->
                    Text(
                        label,
                        color = Calm.Quiet,
                        fontSize = 16.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { optionsOpen = false; session.exportScreen(hide) }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
            HorizontalDivider(color = Calm.Line)
        }
        val notice by session.notice.collectAsState()
        notice?.let { Text(it, color = Calm.Quiet, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
        if (model == null) {
            Text("Opening ${session.app.label}\u2026", color = Calm.Quiet, modifier = Modifier.padding(20.dp))
        } else {
            var limit by remember(session.app.packageName, model.signature) { mutableStateOf(FeedLimit.initial(session.app.packageName)) }
            Body(
                session, model.header, projection.items, model.footer, model.list?.canScrollForward == true,
                limit = limit, onMore = { limit = (limit ?: 0) + FeedLimit.STEP },
            )
        }
    }
}

@Composable
private fun TopBar(
    title: String,
    actions: List<ActionSpec>,
    hasOptions: Boolean,
    onBack: () -> Unit,
    onExit: () -> Unit,
    onAction: (ActionSpec) -> Unit,
    onOptions: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Text("Back", color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onBack))
        Text(
            title,
            color = Calm.Text,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        actions.forEach { a -> Text(a.label, color = Calm.Text, fontSize = 16.sp, modifier = Modifier.clickable { onAction(a) }) }
        if (hasOptions) Text("More", color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onOptions))
        Text("Exit", color = Calm.Quiet, fontSize = 16.sp, modifier = Modifier.clickable(onClick = onExit))
    }
}

@Composable
private fun Body(
    session: Session,
    header: List<Block>,
    items: List<Block>,
    footer: List<Block>,
    canLoadMore: Boolean,
    limit: Int?,
    onMore: () -> Unit,
) {
    val shown = FeedLimit.visible(items, limit)
    val atLimit = FeedLimit.reached(items.size, limit, canLoadMore)
    val rows = remember(header, shown, footer) { header + shown + footer }
    val state = rememberLazyListState()
    // Reaching the last row asks the real app for more; the stitcher joins what arrives.
    // Past the feed limit nothing loads until you ask.
    LaunchedEffect(canLoadMore, rows.size, atLimit) {
        if (!canLoadMore || atLimit) return@LaunchedEffect
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }.collect { last ->
            if (last >= rows.size - 3) session.loadMore(true)
        }
    }
    LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
        items(rows, key = { it.key }) { block -> Row(block, session) }
        if (atLimit) item(key = "calm-enough") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp)) {
                Text("That\u2019s enough for now.", color = Calm.Text, fontSize = 18.sp)
                Text(
                    "Show ${FeedLimit.STEP} more",
                    color = Calm.Quiet,
                    fontSize = 16.sp,
                    modifier = Modifier.clickable(onClick = onMore).padding(top = 10.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Row(block: Block, session: Session) {
    when (block) {
        is TextBlock -> Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(
                block.text,
                color = Calm.Text,
                fontSize = if (block.heading) 20.sp else 17.sp,
                fontWeight = if (block.heading) FontWeight.SemiBold else FontWeight.Normal,
            )
            block.detail?.let { Text(it, color = Calm.Quiet, fontSize = 13.sp) }
        }

        is ItemBlock -> Column(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    enabled = block.enabled && block.click != null,
                    onClick = { session.press(block) },
                    onLongClick = { if (block.longClick != null) session.press(block, long = true) },
                )
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            val mark = when (block.checked) {
                true -> "[x] "
                false -> "[ ] "
                null -> ""
            }
            Text(mark + block.title, color = if (block.enabled) Calm.Text else Calm.Quiet, fontSize = 18.sp)
            block.secondary?.let { Text(it, color = Calm.Quiet, fontSize = 14.sp, maxLines = 2) }
        }

        is FieldBlock -> {
            var value by remember(block.key) { mutableStateOf(block.text) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                BasicTextField(
                    value = value,
                    onValueChange = { value = it; session.setText(block.key, it) },
                    textStyle = TextStyle(color = Calm.Text, fontSize = 18.sp),
                    cursorBrush = SolidColor(Calm.Text),
                    visualTransformation = if (block.password) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = if (block.password) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        if (value.isEmpty()) Text(block.hint.orEmpty(), color = Calm.Quiet, fontSize = 18.sp)
                        inner()
                    },
                )
                HorizontalDivider(color = Calm.Line, modifier = Modifier.padding(top = 6.dp))
            }
        }

        is ButtonBlock -> Text(
            block.label,
            color = Calm.Text,
            fontSize = 18.sp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { session.pressAction(block.handle) }
                .padding(horizontal = 20.dp, vertical = 14.dp),
        )
    }
}

/** The one small thing drawn over the real app while it is showing: a way back to the calm screen. */
@Composable
fun CalmPill(label: String, onTap: () -> Unit) {
    Text(
        "Calm",
        color = Calm.Text,
        fontSize = 14.sp,
        modifier = Modifier
            .background(Calm.Black.copy(alpha = 0.85f), androidx.compose.foundation.shape.RoundedCornerShape(50))
            .clickable(onClick = onTap)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}
