package com.rohan.calmports.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rohan.calmports.home.QuickAction
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.ports.FeedLimit
import com.rohan.calmports.reader.interpret.ActionSpec
import com.rohan.calmports.reader.interpret.Block
import com.rohan.calmports.reader.interpret.ButtonBlock
import com.rohan.calmports.reader.interpret.FieldBlock
import com.rohan.calmports.reader.interpret.ItemBlock
import com.rohan.calmports.reader.interpret.ScreenModel
import com.rohan.calmports.reader.interpret.TextBlock
import com.rohan.calmports.reader.interpret.Tone
import com.rohan.calmports.service.Session

/** Everything [CalmContent] renders; extracted so screenshots can test it without a live service. */
data class CalmUi(
    val appLabel: String,
    val model: ScreenModel?,
    val items: List<Block> = emptyList(),
    val notice: String? = null,
    val limit: Int? = null,
    val optionsOpen: Boolean = false,
    val searchMode: Boolean = false,
    val searchQuery: String = "",
    val searchCommand: String? = null,
)

interface CalmActions {
    fun back() {}
    fun exit() {}
    fun toggleOptions() {}
    fun closeOptions() {}
    fun press(block: Block, long: Boolean = false) {}
    fun pressAction(handle: Int) {}
    fun setText(fieldKey: String, text: String) {}
    fun searchQuery(text: String) {}
    fun submitSearch() {}
    fun runSearchCommand() {}
    fun voice() {}
    fun lens() {}
    fun isRecentlyEdited(): Boolean = false
    fun loadMore() {}
    fun showMore() {}
    fun showOriginal() {}
    fun recents() {}
    fun screenshot() {}
    fun splitScreen() {}
    fun exportScreen(hideText: Boolean) {}
    fun openSettings() {}
}

/**
 * The quiet version of whatever the real app is showing: text rows on black, no images, no
 * badges, no motion. Taps go back to the real app through [Session].
 *
 * Keyboard height is handled by [com.rohan.calmports.service.OverlayHost.update], so we do NOT
 * add `imePadding()` here (that would double-shrink the overlay above the soft keyboard).
 */
@Composable
fun CalmScreen(session: Session) {
    val projection by session.state.collectAsState()
    val notice by session.notice.collectAsState()
    val searchQuery by session.searchQuery.collectAsState()
    val searchCommand by session.searchCommand.collectAsState()
    val model = projection.model
    var optionsOpen by remember { mutableStateOf(false) }
    var limit by remember(session.app.packageName, model?.signature) {
        mutableStateOf(FeedLimit.initial(session.app.packageName))
    }
    val commandText = when (val cmd = searchCommand) {
        is QuickAction.Todo -> cmd.describe(TodoFormat.today())
        is QuickAction.Note -> cmd.describe()
        is QuickAction.Read -> cmd.describe()
        is QuickAction.Assistant -> cmd.describe()
        null -> null
    }
    BackHandler(enabled = optionsOpen) { optionsOpen = false }

    CompositionLocalProvider(LocalOpenLink provides remember(session) { session::openLink }) { CalmContent(
        ui = CalmUi(
            appLabel = session.app.label,
            model = model,
            items = projection.items,
            notice = notice,
            limit = limit,
            optionsOpen = optionsOpen,
            searchMode = session.searchMode,
            searchQuery = searchQuery,
            searchCommand = commandText,
        ),
        actions = object : CalmActions {
            override fun back() = if (optionsOpen) optionsOpen = false else session.back()
            override fun exit() = session.close()
            override fun toggleOptions() { optionsOpen = !optionsOpen }
            override fun closeOptions() { optionsOpen = false }
            override fun press(block: Block, long: Boolean) = session.press(block, long)
            override fun pressAction(handle: Int) = session.pressAction(handle)
            override fun setText(fieldKey: String, text: String) = session.setText(fieldKey, text)
            override fun searchQuery(text: String) = session.onSearchQueryChanged(text)
            override fun submitSearch() = session.submitSearch()
            override fun runSearchCommand() = session.runSearchCommand()
            override fun voice() = session.launchVoice()
            override fun lens() = session.launchLens()
            override fun isRecentlyEdited(): Boolean = session.isRecentlyEdited()
            override fun loadMore() = session.loadMore(true)
            override fun showMore() { limit = (limit ?: 0) + FeedLimit.STEP }
            override fun showOriginal() = session.showOriginal()
            override fun recents() = session.recents()
            override fun screenshot() = session.screenshot()
            override fun splitScreen() = session.splitScreen()
            override fun exportScreen(hideText: Boolean) = session.exportScreen(hideText)
            override fun openSettings() = session.openSettings()
        },
        modifier = Modifier.statusBarsPadding().navigationBarsPadding(),
    ) }
}

@Composable
fun CalmContent(ui: CalmUi, actions: CalmActions, modifier: Modifier = Modifier) {
    val model = ui.model
    val title = if (ui.searchMode) "Search" else model?.title?.takeIf { it.isNotBlank() } ?: ui.appLabel
    val allOptions = model?.options.orEmpty()
    val tabOptions = allOptions.filter { it.key.startsWith("tab.") }
    val appOptions = allOptions.filterNot { it.key.startsWith("tab.") }
    val footerFields = if (ui.searchMode) emptyList() else model?.footer.orEmpty().filterIsInstance<FieldBlock>()
    val hasComposer = footerFields.isNotEmpty()
    val footerRest = model?.footer.orEmpty().filterNot { it is FieldBlock }
    val headerRows = if (ui.searchMode) model?.header.orEmpty().filterNot { it is FieldBlock } else model?.header.orEmpty()
    val bodyItems = if (ui.searchMode) ui.items.filterNot { it is FieldBlock } else ui.items
    val showBottomTabs = !ui.searchMode && !hasComposer && tabOptions.size in 2..5
    val barActions = model?.actions.orEmpty()

    Column(
        Modifier
            .fillMaxSize()
            .background(Calm.Black)
            .then(modifier),
    ) {
        // Keep the top bar calm and predictable so long action labels never crush the title.
        Header(title, onBack = actions::back) {
            Action(if (ui.optionsOpen) "Done" else "More", actions::toggleOptions, color = Calm.Quiet, align = Alignment.Center)
            Action("Exit", actions::exit, color = Calm.Quiet, align = Alignment.Center)
        }
        Rule()
        if (ui.searchMode && !ui.optionsOpen) {
            SearchPill(ui.searchQuery, actions)
            ui.searchCommand?.let { cmd ->
                ListRow(cmd, onClick = actions::runSearchCommand)
                Rule()
            }
        }
        ui.notice?.let { Note(it) }
        if (ui.optionsOpen) {
            OptionsSheet(
                tabOptions = tabOptions,
                appOptions = appOptions,
                actions = actions,
                modifier = Modifier.weight(1f),
            )
            return@Column
        }
        if (model == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Note(if (ui.searchMode) "Connecting to ${ui.appLabel}\u2026" else "Opening ${ui.appLabel}\u2026")
            }
            return@Column
        }
        Body(
            header = headerRows,
            items = bodyItems,
            footer = footerRest,
            canLoadMore = model.list?.canScrollForward == true,
            limit = ui.limit,
            actions = actions,
            modifier = Modifier.weight(1f),
        )
        if (hasComposer) {
            // Sticky composer bar for chat screens: field + primary action side-by-side above the keyboard.
            Rule()
            ComposerBar(
                fields = footerFields,
                barActions = barActions,
                actions = actions,
            )
        } else if (barActions.isNotEmpty() && !ui.searchMode) {
            Rule()
            ActionBar(barActions, actions)
        }
        if (showBottomTabs) {
            Rule()
            TabBar(tabOptions, actions)
        }
    }
}

@Composable
private fun SearchPill(query: String, actions: CalmActions) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focused = LocalWindowInfo.current.isWindowFocused
    var raised by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (focused && !raised) {
            focus.requestFocus()
            keyboard?.show()
            raised = true
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            .border(1.dp, Calm.Line, RoundedCornerShape(50))
            .padding(start = 20.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Input(
            query,
            actions::searchQuery,
            "Search",
            Modifier.weight(1f).focusRequester(focus),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { actions.submitSearch() }),
        )
        if (query.isNotEmpty()) {
            Action("Clear", { actions.searchQuery("") }, color = Calm.Quiet, style = Type.Detail, align = Alignment.Center)
        } else {
            Action("Voice", actions::voice, color = Calm.Quiet, style = Type.Detail, align = Alignment.Center)
            Action("Lens", actions::lens, color = Calm.Quiet, style = Type.Detail, align = Alignment.Center)
        }
    }
}

@Composable
private fun OptionsSheet(
    tabOptions: List<ActionSpec>,
    appOptions: List<ActionSpec>,
    actions: CalmActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        if (tabOptions.isNotEmpty()) {
            SectionLabel("Tabs")
            tabOptions.forEach { spec ->
                ListRow(
                    spec.label,
                    color = if (spec.selected) Calm.Text else Calm.Quiet,
                    trailing = if (spec.selected) "Active" else null,
                    onClick = { actions.closeOptions(); actions.pressAction(spec.handle) },
                )
            }
            Rule()
        }
        if (appOptions.isNotEmpty()) {
            SectionLabel("App actions")
            appOptions.forEach { spec ->
                ListRow(
                    spec.label,
                    color = Calm.Text,
                    onClick = { actions.closeOptions(); actions.pressAction(spec.handle) },
                )
            }
            Rule()
        }
        SectionLabel("Calm ports")
        ListRow(
            "Calm ports Settings",
            onClick = { actions.closeOptions(); actions.openSettings() },
        )
        ListRow(
            "Show the real app",
            detail = "Leaves a small Calm button to return",
            onClick = { actions.closeOptions(); actions.showOriginal() },
        )
        ListRow(
            "Switch app (Recents)",
            color = Calm.Quiet,
            onClick = { actions.closeOptions(); actions.recents() },
        )
        ListRow(
            "Take screenshot",
            color = Calm.Quiet,
            onClick = { actions.closeOptions(); actions.screenshot() },
        )
        ListRow(
            "Split screen",
            color = Calm.Quiet,
            onClick = { actions.closeOptions(); actions.splitScreen() },
        )
        ListRow(
            "Copy screen, text hidden",
            detail = "Layout only, safe to share for recipes",
            color = Calm.Quiet,
            onClick = { actions.closeOptions(); actions.exportScreen(true) },
        )
        ListRow(
            "Copy screen, full text",
            detail = "Clears from clipboard in 2 min",
            color = Calm.Quiet,
            onClick = { actions.closeOptions(); actions.exportScreen(false) },
        )
    }
}

@Composable
private fun Body(
    header: List<Block>,
    items: List<Block>,
    footer: List<Block>,
    canLoadMore: Boolean,
    limit: Int?,
    actions: CalmActions,
    modifier: Modifier = Modifier,
) {
    val shown = FeedLimit.visible(items, limit)
    val atLimit = FeedLimit.reached(items.size, limit, canLoadMore)
    val rows = remember(header, shown, footer) { header + shown + footer }
    val state = rememberLazyListState()
    LaunchedEffect(canLoadMore, rows.size, atLimit) {
        if (!canLoadMore || atLimit) return@LaunchedEffect
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }.collect { last ->
            if (last >= rows.size - 3) actions.loadMore()
        }
    }
    if (rows.isEmpty()) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Note("Nothing to show here.")
        }
        return
    }
    LazyColumn(state = state, modifier = modifier.fillMaxWidth()) {
        items(rows, key = { it.key }) { block ->
            BlockRow(block, actions)
            if (shouldDivide(block)) Rule()
        }
        if (atLimit) item(key = "calm-enough") {
            Column(Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 24.dp)) {
                Text("That\u2019s enough for now.", style = Type.Row, color = Calm.Text)
                Action("Show ${FeedLimit.STEP} more", actions::showMore, color = Calm.Quiet)
            }
        }
    }
}

private fun shouldDivide(block: Block): Boolean = when (block) {
    is ItemBlock -> block.inList
    is TextBlock -> block.inList
    is ButtonBlock -> true
    is FieldBlock -> false
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BlockRow(block: Block, actions: CalmActions) {
    when (block) {
        is TextBlock -> Column(
            Modifier
                .fillMaxWidth()
                .padding(
                    start = Space.Side,
                    end = Space.Side,
                    top = if (block.heading) 16.dp else 10.dp,
                    bottom = if (block.heading) 6.dp else 10.dp,
                ),
        ) {
            LinkText(
                block.text,
                style = if (block.heading) Type.Title else Type.Row,
                color = Calm.Text,
                fontWeight = if (block.heading) FontWeight.SemiBold else FontWeight.Normal,
            )
            block.detail?.takeIf { it.isNotBlank() }?.let {
                LinkText(
                    it,
                    style = Type.Detail,
                    color = Calm.Quiet,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }

        is ItemBlock -> Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Space.Touch)
                .combinedClickable(
                    enabled = block.enabled && (block.click != null || block.longClick != null),
                    onClick = { actions.press(block) },
                    onLongClick = { if (block.longClick != null) actions.press(block, long = true) },
                )
                .padding(horizontal = Space.Side, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            block.checked?.let { checked ->
                CheckBox(on = checked, enabled = block.enabled)
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                LinkText(
                    block.title,
                    style = Type.Row,
                    color = if (block.enabled) Calm.Text else Calm.Quiet,
                    fontWeight = if (block.selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = if (LinkFinder.find(block.title).isEmpty()) 2 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
                block.secondary?.takeIf { it.isNotBlank() }?.let {
                    LinkText(
                        it,
                        style = Type.Detail,
                        color = Calm.Quiet,
                        maxLines = if (LinkFinder.find(it).isEmpty()) 3 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }

        is FieldBlock -> Column(Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 6.dp)) {
            CalmTextField(block, actions)
            Rule()
        }

        is ButtonBlock -> Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Space.Touch)
                .clickable { actions.pressAction(block.handle) }
                .padding(horizontal = Space.Side, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                block.label,
                style = Type.Row,
                color = if (block.tone == Tone.Muted) Calm.Quiet else Calm.Text,
                fontWeight = if (block.tone == Tone.Primary) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CalmTextField(
    block: FieldBlock,
    actions: CalmActions,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: (() -> Unit)? = null,
) {
    var value by remember(block.key) { mutableStateOf(block.text) }
    LaunchedEffect(block.text) {
        if (block.text != value && !block.password && !actions.isRecentlyEdited()) value = block.text
    }
    BasicTextField(
        value = value,
        onValueChange = { value = it; actions.setText(block.key, it) },
        textStyle = Type.Row.copy(color = Calm.Text),
        cursorBrush = SolidColor(Calm.Text),
        visualTransformation = if (block.password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (block.password) {
            KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction)
        } else {
            KeyboardOptions(imeAction = imeAction)
        },
        keyboardActions = KeyboardActions(
            onSend = { onImeAction?.invoke() },
            onDone = { onImeAction?.invoke() },
        ),
        modifier = modifier.fillMaxWidth().heightIn(min = Space.Touch),
        decorationBox = { inner ->
            Box(Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        block.hint.orEmpty(),
                        style = Type.Row,
                        color = Calm.Quiet,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                inner()
            }
        },
    )
}

@Composable
private fun ComposerBar(
    fields: List<FieldBlock>,
    barActions: List<ActionSpec>,
    actions: CalmActions,
) {
    val primary = fields.first()
    val sendAction = barActions.lastOrNull()
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 4.dp)) {
        if (fields.size > 1) {
            fields.drop(1).forEach { f ->
                CalmTextField(f, actions)
                Rule()
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CalmTextField(
                block = primary,
                actions = actions,
                modifier = Modifier.weight(1f),
                imeAction = if (sendAction != null) ImeAction.Send else ImeAction.Done,
                onImeAction = sendAction?.let { spec -> { actions.pressAction(spec.handle) } },
            )
            barActions.forEach { spec ->
                Action(
                    spec.label,
                    { actions.pressAction(spec.handle) },
                    color = if (spec.tone == Tone.Muted) Calm.Quiet else Calm.Text,
                    align = Alignment.Center,
                )
            }
        }
    }
}

@Composable
private fun ActionBar(barActions: List<ActionSpec>, actions: CalmActions) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 4.dp),
        horizontalArrangement = if (barActions.size == 1) Arrangement.End else Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        barActions.forEach { spec ->
            Action(
                spec.label,
                { actions.pressAction(spec.handle) },
                color = if (spec.tone == Tone.Muted) Calm.Quiet else Calm.Text,
                align = Alignment.Center,
            )
        }
    }
}

@Composable
private fun TabBar(tabs: List<ActionSpec>, actions: CalmActions) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.Side, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            Action(
                tab.label,
                { actions.pressAction(tab.handle) },
                color = if (tab.selected) Calm.Text else Calm.Quiet,
                style = if (tab.selected) Type.Detail.copy(fontWeight = FontWeight.SemiBold) else Type.Detail,
                align = Alignment.Center,
                modifier = Modifier.weight(1f),
            )
        }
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
            .background(Calm.Black.copy(alpha = 0.85f), RoundedCornerShape(50))
            .clickable(onClick = onTap)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}
