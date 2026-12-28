package com.rohan.calmports.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.rohan.calmports.home.ActionParser
import com.rohan.calmports.home.AssistantHandoff
import com.rohan.calmports.home.QuickAction
import com.rohan.calmports.home.WebSearch
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ports.PortedApps
import com.rohan.calmports.ports.Safety
import com.rohan.calmports.reader.interpret.Block
import com.rohan.calmports.reader.interpret.ButtonBlock
import com.rohan.calmports.reader.interpret.FieldBlock
import com.rohan.calmports.reader.interpret.Interpreter
import com.rohan.calmports.reader.interpret.ItemBlock
import com.rohan.calmports.reader.interpret.ListStitcher
import com.rohan.calmports.reader.interpret.ScreenModel
import com.rohan.calmports.reader.interpret.TextBlock
import com.rohan.calmports.reader.model.UiNode
import com.rohan.calmports.reader.model.WindowSnapshot
import com.rohan.calmports.reader.recipes.RecipeJson
import com.rohan.calmports.reader.service.NodeReader
import com.rohan.calmports.ui.startLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the calm screen shows right now. */
data class Projection(val model: ScreenModel? = null, val items: List<Block> = emptyList())

/**
 * One calm app being shown. It launches the real app, reads its top window on a worker thread
 * whenever it changes, interprets the tree into a [ScreenModel] and publishes it as [state].
 * Taps from the calm screen are performed on the real app's nodes.
 *
 * Shape follows Sidekit's ProjectionController (MIT, see PARTS.md), written fresh and much smaller:
 * no original/projected toggle, no inspector, no keypad.
 */
class Session(
    private val service: CalmService,
    val app: PortedApp,
    private val onEnded: (Session) -> Unit,
    /** Opens one particular chat or mail instead of the app's front page. False if it could not. */
    private val openAt: (() -> Boolean)? = null,
    /** True when the target app/drawer is already visible (direct overlay or handoff). */
    private val alreadyLaunched: Boolean = false,
    /** True when projecting Google Search widget or Pixel Launcher swipe-up search. */
    val searchMode: Boolean = false,
    /** True when projecting Pixel Launcher's swipe-up drawer directly. */
    private val allowHomeAsTarget: Boolean = false,
    /** Optional initial query buffered until the underlying search EditText appears. */
    initialQuery: String = "",
    /** Called when switching directly into another calm app (or Google Search from the drawer). */
    private val onHandoff: ((String) -> Unit)? = null,
    /** Handles local Kula commands typed in search mode (todo / note / read). Returns a short notice. */
    private val onRunLocalCommand: ((QuickAction) -> String?)? = null,
) {
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("calmports-read").apply { start() }
    private val worker = Handler(thread.looper)
    private val reader = NodeReader()
    private val stitcher = ListStitcher()
    private val recipes = RecipeJson.load(service)
    private val overlay = OverlayHost(service, this)

    private val _state = MutableStateFlow(Projection())
    val state: StateFlow<Projection> = _state.asStateFlow()

    private val _searchQuery = MutableStateFlow(initialQuery)
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchCommand = MutableStateFlow(parseCommand(initialQuery))
    val searchCommand: StateFlow<QuickAction?> = _searchCommand.asStateFlow()

    @Volatile private var ended = false
    @Volatile private var projecting = true
    @Volatile private var seenTarget = alreadyLaunched
    @Volatile private var overlayHidden = false
    @Volatile private var suspendOverlayUntil = 0L
    @Volatile private var lastEventClassName: String? = null
    @Volatile private var bufferedSearchText: String? = initialQuery.takeIf { it.isNotBlank() }
    @Volatile private var lastSentSearchText: String? = null
    @Volatile private var lastLocalSearchEditMs = 0L
    @Volatile private var drawerHiddenSinceMs = 0L
    @Volatile private var clickedSearchPlaceholder = false
    private var pendingSearchRunnable: Runnable? = null
    private var pendingReadRunnable: Runnable? = null
    private var refreshPending = false
    private var lastReadAt = 0L
    private var shown = false
    private var latest: ScreenModel? = null
    private var latestTree: UiNode? = null
    private var latestScreen: String? = null
    private val _notice = MutableStateFlow<String?>(null)

    /** A short line about the last export, shown for a few seconds. */
    val notice: StateFlow<String?> = _notice.asStateFlow()
    private var homePackages: Set<String> = emptySet()
    private var calmPackages: Set<String> = emptySet()

    private val launchTimeout = Runnable { if (!shown) end() }

    private fun parseCommand(text: String): QuickAction? =
        if (!searchMode || text.isBlank()) null else ActionParser.parse(text, TodoFormat.today())

    fun start() {
        if (Safety.blocked(app.packageName)) {
            end()
            return
        }
        homePackages = homePackagesOf()
        calmPackages = if (onHandoff != null) {
            val chosen = PortedApps.chosenPackages(service).filterNot(Safety::blocked).toSet()
            if (allowHomeAsTarget) chosen + SessionPolicy.GOOGLE_SEARCH_PACKAGE else chosen
        } else {
            emptySet()
        }
        overlay.show()
        // Wait to take focus until the underlying search window has launched/settled so we don't
        // block the target app from initializing its search box or flashing on launch.
        if (searchMode && alreadyLaunched) overlay.update(focusable = true, imeHeight = 0)
        if (!alreadyLaunched) {
            val openedByCallback = openAt?.invoke() == true
            if (!openedByCallback) {
                val launch = service.packageManager.getLaunchIntentForPackage(app.packageName)
                if (launch == null) {
                    end()
                    return
                }
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                service.startActivity(launch)
            }
        }
        main.postDelayed(launchTimeout, LAUNCH_TIMEOUT_MS)
        requestRead(
            when {
                alreadyLaunched -> ACTION_READ_DELAY_MS
                searchMode -> SEARCH_INITIAL_READ_DELAY_MS
                else -> INITIAL_READ_DELAY_MS
            },
        )
    }

    private fun homePackagesOf(): Set<String> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return service.packageManager.queryIntentActivities(home, 0)
            .map { it.activityInfo.packageName }
            .filter { it != "android" && (allowHomeAsTarget || it != app.packageName) }
            .toSet()
    }

    fun onEvent(event: AccessibilityEvent) {
        if (ended) return
        val pkg = event.packageName?.toString()
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg == app.packageName) {
            lastEventClassName = event.className?.toString()
        }
        // Our own overlay and the keyboard also send content events; window switches to us still end the session.
        if (pkg == service.packageName && event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        requestRead(READ_DELAY_MS)
    }

    private fun requestRead(delayMs: Long, force: Boolean = false) {
        if (ended) return
        if (refreshPending) {
            if (!force) return
            pendingReadRunnable?.let { main.removeCallbacks(it) }
            pendingReadRunnable = null
            refreshPending = false
        }
        refreshPending = true
        val gap = SystemClock.uptimeMillis() - lastReadAt
        val runnable = Runnable {
            pendingReadRunnable = null
            refreshPending = false
            lastReadAt = SystemClock.uptimeMillis()
            worker.post { read() }
        }
        pendingReadRunnable = runnable
        main.postDelayed(runnable, maxOf(delayMs, MIN_READ_GAP_MS - gap))
    }

    // ---- Reading (worker thread) --------------------------------------------------------------

    private fun read(): ScreenModel? {
        if (ended) return null
        if (SystemClock.uptimeMillis() < suspendOverlayUntil) return null
        val windows = try {
            service.windows
        } catch (e: RuntimeException) {
            return null
        }
        var imeHeight = 0
        var target: AccessibilityWindowInfo? = null
        var bubbleLeft = 0
        var bubbleRight = 0
        var open = false
        var hasFloatingVideo = false
        val appBounds = mutableListOf<WindowRect>()
        val systemWindows = mutableListOf<Pair<Int, WindowRect>>()
        val (screenW, screenH) = overlay.screenSize
        for (window in windows.sortedByDescending { it.layer }) {
            val r = android.graphics.Rect().also(window::getBoundsInScreen)
            val wr = WindowRect(r.left, r.top, r.right, r.bottom, window.isFocused, window.isActive)
            when (window.type) {
                AccessibilityWindowInfo.TYPE_INPUT_METHOD -> imeHeight = r.height()
                // A PiP window (WhatsApp call, FaceTime in Chrome, YouTube, Maps) floats above apps,
                // but below TYPE_ACCESSIBILITY_OVERLAY. Track it so the calm overlay steps completely
                // aside instead of covering it, without treating it as the foreground app or split screen.
                AccessibilityWindowInfo.TYPE_APPLICATION -> if (window.isInPictureInPictureMode) {
                    hasFloatingVideo = true
                } else {
                    appBounds.add(wr)
                    if (target == null) target = window
                }
                AccessibilityWindowInfo.TYPE_SYSTEM -> {
                    val sysPkg = window.root?.packageName?.toString()
                    // Non-SystemUI app overlays (WindowManager TYPE_APPLICATION_OVERLAY, such as
                    // WhatsApp's floating call window) are reported as TYPE_SYSTEM by Accessibility.
                    if (sysPkg != service.packageName && sysPkg != SYSTEM_UI && SessionPolicy.isFloatingOverlay(wr, screenW, screenH)) {
                        hasFloatingVideo = true
                    } else {
                        // A bubble or the shade is made room for below; anything else large hides the calm screen.
                        val floating = if (sysPkg == SYSTEM_UI) {
                            Floating.of(r.left, r.top, r.right, r.bottom, screenW, screenH)
                        } else {
                            Floating.None
                        }
                        when (floating) {
                            Floating.BubbleLeft -> bubbleLeft = maxOf(bubbleLeft, r.right)
                            Floating.BubbleRight -> bubbleRight = maxOf(bubbleRight, screenW - r.left)
                            Floating.Open -> open = true
                            Floating.None -> systemWindows.add(window.layer to wr)
                        }
                    }
                }
            }
        }
        val root = target?.root
        if (root == null) {
            if (hasFloatingVideo && !overlayHidden) {
                overlayHidden = true
                main.post { if (!ended) overlay.hide() }
            }
            return null
        }
        val pkg = root.packageName?.toString() ?: return null
        if (pkg == app.packageName) seenTarget = true
        val targetLayer = target.layer
        val isSplit = SessionPolicy.isMultiWindow(appBounds, screenW, screenH)
        val hasBlockingSystem = systemWindows.any { (layer, wr) ->
            layer > targetLayer && SessionPolicy.isBlockingSystemWindow(wr, screenW, screenH)
        }
        val rawDrawerVisible = if (allowHomeAsTarget && pkg == SessionPolicy.PIXEL_LAUNCHER_PACKAGE) {
            visiblePixelDrawer(root)
        } else {
            false
        }
        val drawerVisible = if (allowHomeAsTarget && pkg == SessionPolicy.PIXEL_LAUNCHER_PACKAGE && seenTarget) {
            if (rawDrawerVisible) {
                drawerHiddenSinceMs = 0L
                true
            } else {
                val now = SystemClock.uptimeMillis()
                if (drawerHiddenSinceMs == 0L) drawerHiddenSinceMs = now
                val withinGrace = now - drawerHiddenSinceMs < DRAWER_CLOSE_GRACE_MS
                if (withinGrace) main.post { requestRead(DRAWER_CLOSE_GRACE_MS) }
                withinGrace
            }
        } else {
            drawerHiddenSinceMs = 0L
            rawDrawerVisible
        }
        val decision = SessionPolicy.decide(
            targetPackage = app.packageName,
            topPackage = pkg,
            ownPackage = service.packageName,
            homePackages = homePackages,
            seenTarget = seenTarget,
            isProjecting = projecting,
            isSplitScreen = isSplit,
            hasBlockingSystemWindow = hasBlockingSystem,
            isSafetyBlocked = Safety.blocked(pkg),
            hasFloatingVideo = hasFloatingVideo,
            allowHomeAsTarget = allowHomeAsTarget,
            drawerVisible = drawerVisible,
            calmAppPackages = calmPackages,
        )
        when (decision) {
            ForegroundAction.WaitForLaunch -> return null
            ForegroundAction.Handoff -> {
                main.post {
                    if (!ended) {
                        val handoff = onHandoff
                        if (handoff != null) handoff(pkg) else end()
                    }
                }
                return null
            }
            ForegroundAction.EndSession -> {
                main.post { if (!ended) end() }
                return null
            }
            ForegroundAction.HideTemporarily -> {
                if (!overlayHidden) {
                    overlayHidden = true
                    main.post { if (!ended) overlay.hide() }
                }
                return null
            }
            ForegroundAction.ShowPill -> {
                main.post {
                    if (!ended) {
                        if (!shown) {
                            shown = true
                            main.removeCallbacks(launchTimeout)
                        }
                        overlayHidden = false
                        overlay.showPill(app.label) { showCalm() }
                    }
                }
                return null
            }
            ForegroundAction.ShowCalm -> {
                // Also brings the calm screen back after split screen or a system screen left the pill.
                overlayHidden = false
                main.post { if (!ended && projecting) overlay.show() }
            }
        }
        if (!projecting) return null
        // An open bubble or the shade: hide until it closes, and keep the last reading.
        main.post { if (!ended) overlay.makeRoom(open, bubbleLeft, bubbleRight) }
        if (open) return null
        // The app opened something sensitive (settings, a payment screen): show it as it is.
        if (Safety.blocked(pkg)) {
            main.post { if (projecting && !ended) showOriginal() }
            return null
        }
        val tree = reader.read(root) ?: return null
        if (searchMode && seenTarget) {
            val viewIds = collectViewIds(tree)
            if (SessionPolicy.isInAppBrowserOrMedia(lastEventClassName, viewIds)) {
                main.post { if (projecting && !ended) showOriginal() }
                return null
            }
        }
        val snapshot = WindowSnapshot(pkg, target.title?.toString(), tree, screenW, screenH)
        val model = try {
            Interpreter.interpret(snapshot, recipes.forScreen(snapshot))
        } catch (e: RuntimeException) {
            Log.e(TAG, "Interpreting $pkg failed", e)
            return null
        }
        val items = if (searchMode) {
            stitcher.merge(model.signature, filterSearchNoise(model.items))
        } else {
            stitcher.merge(model.signature, model.items)
        }
        latest = model
        latestTree = tree
        latestScreen = snapshot.screenName
        if (searchMode) flushBufferedSearchText(model)
        main.post { publish(model, items, imeHeight) }
        return model
    }

    private fun filterSearchNoise(blocks: List<Block>): List<Block> {
        val empty = _searchQuery.value.isBlank()
        return blocks.filterNot { block ->
            val label = when (block) {
                is ItemBlock -> block.title
                is ButtonBlock -> block.label
                is TextBlock -> block.text
                is FieldBlock -> return@filterNot false
            }.trim().lowercase()
            label in DUPLICATE_SEARCH_CONTROLS || (empty && label in EMPTY_SEARCH_NOISE)
        }
    }

    private fun visiblePixelDrawer(root: AccessibilityNodeInfo): Boolean {
        val visibleIds = mutableSetOf<String>()
        val ids = SessionPolicy.OVERVIEW_IDS + SessionPolicy.DRAWER_IDS
        for (id in ids) {
            val hits = root.findAccessibilityNodeInfosByViewId("${SessionPolicy.PIXEL_LAUNCHER_PACKAGE}:id/$id") ?: continue
            try {
                if (hits.any { it.isVisibleToUser }) visibleIds.add(id)
            } finally {
                hits.forEach { it.recycle() }
            }
        }
        return SessionPolicy.shouldInterceptPixelDrawer(visibleIds)
    }

    private fun collectViewIds(node: UiNode, out: MutableSet<String> = mutableSetOf()): Set<String> {
        node.idName?.let { out.add(it) }
        node.children.forEach { collectViewIds(it, out) }
        return out
    }

    private fun firstField(model: ScreenModel?): FieldBlock? =
        model?.let { it.header + it.items + it.footer }?.firstOrNull { it is FieldBlock } as? FieldBlock

    /** Finds a clickable "Search" placeholder when Google/Pixel hasn't opened its EditText yet. */
    private fun findSearchPlaceholderHandle(model: ScreenModel): Int? {
        val blocks = model.header + model.items + model.footer
        for (b in blocks) {
            val (title, handle) = when (b) {
                is ItemBlock -> b.title to b.click
                is ButtonBlock -> b.label to b.handle
                else -> continue
            }
            if (handle == null) continue
            val t = title.trim().lowercase()
            if ("search" in t && !com.rohan.calmports.home.SearchWidgetHost.isNonSearchDescription(t)) {
                return handle
            }
        }
        return null
    }

    private fun flushBufferedSearchText(model: ScreenModel) {
        val pending = bufferedSearchText ?: return
        if (parseCommand(pending) != null) return
        val field = firstField(model)
        if (field == null) {
            if (!clickedSearchPlaceholder && pending.isNotBlank()) {
                findSearchPlaceholderHandle(model)?.let { handle ->
                    clickedSearchPlaceholder = true
                    reader.node(handle)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    main.post { requestRead(ACTION_READ_DELAY_MS) }
                }
            }
            return
        }
        clickedSearchPlaceholder = false
        if (pending == lastSentSearchText && field.text == pending) {
            bufferedSearchText = null
            return
        }
        bufferedSearchText = null
        lastSentSearchText = pending
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, pending) }
        reader.node(field.handle)?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        main.post { requestRead(ACTION_READ_DELAY_MS) }
    }

    private fun publish(model: ScreenModel, items: List<Block>, imeHeight: Int) {
        if (ended) return
        if (!shown) {
            shown = true
            main.removeCallbacks(launchTimeout)
        }
        val next = Projection(model, items)
        if (next != _state.value) _state.value = next
        overlay.update(focusable = searchMode || model.hasFields, imeHeight = imeHeight)
    }

    // ---- Actions from the calm screen ---------------------------------------------------------

    private fun liveBlocks(): List<Block> = latest?.let { it.header + it.items + it.footer }.orEmpty()

    /** Handle of the live node for [key], scrolling the real list to find it if it has moved off screen. */
    private fun liveHandle(key: String, long: Boolean): Int? {
        fun find(): Int? = when (val b = liveBlocks().firstOrNull { it.key == key }) {
            is ItemBlock -> if (long) b.longClick else b.click
            is ButtonBlock -> b.handle
            else -> null
        }
        find()?.let { return it }
        for (forward in listOf(true, false)) {
            repeat(SEEK_STEPS) {
                val list = latest?.list ?: return null
                val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                if (reader.node(list.handle)?.performAction(action) != true) return@repeat
                Thread.sleep(SEEK_SETTLE_MS)
                read()
                find()?.let { return it }
            }
        }
        return null
    }

    fun press(block: Block, long: Boolean = false) = onWorker {
        val handle = liveHandle(block.key, long) ?: return@onWorker
        perform(handle, if (long) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK)
        // A tap on a row in a watching app means "show me": reveal the real app, keep a way back.
        if (!long && app.packageName in PortedApps.watchOnOpen) main.postDelayed({ if (!ended) showOriginal() }, WATCH_DELAY_MS)
    }

    fun pressAction(handle: Int) = onWorker { perform(handle, AccessibilityNodeInfo.ACTION_CLICK) }

    fun setText(fieldKey: String, text: String) {
        if (searchMode) {
            onSearchQueryChanged(text, targetFieldKey = fieldKey)
            return
        }
        onWorker {
            val field = liveBlocks().firstOrNull { it.key == fieldKey } as? FieldBlock ?: return@onWorker
            val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
            reader.node(field.handle)?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            main.post { requestRead(ACTION_READ_DELAY_MS) }
        }
    }

    /** True while the user typed in search recently, so stale tree reads won't overwrite the field. */
    fun isRecentlyEdited(): Boolean =
        SystemClock.uptimeMillis() - lastLocalSearchEditMs < LOCAL_EDIT_GRACE_MS

    /** Mirrors typed text into the underlying search engine with buffering & debounce (skips local commands). */
    fun onSearchQueryChanged(text: String, targetFieldKey: String? = null) {
        lastLocalSearchEditMs = SystemClock.uptimeMillis()
        if (_searchQuery.value != text) {
            // Drop stitched rows from previous keystrokes so stale results never stick around.
            stitcher.reset()
        }
        if (text.isBlank()) clickedSearchPlaceholder = false
        _searchQuery.value = text
        val cmd = parseCommand(text)
        _searchCommand.value = cmd
        pendingSearchRunnable?.let { main.removeCallbacks(it) }
        pendingSearchRunnable = null
        if (cmd != null) {
            bufferedSearchText = null
            return
        }
        bufferedSearchText = text
        val task = Runnable {
            pendingSearchRunnable = null
            onWorker {
                val field = targetFieldKey?.let { key -> liveBlocks().firstOrNull { it.key == key } as? FieldBlock }
                    ?: firstField(latest)
                if (field == null) {
                    if (!clickedSearchPlaceholder && text.isNotBlank()) {
                        latest?.let(::findSearchPlaceholderHandle)?.let { handle ->
                            clickedSearchPlaceholder = true
                            reader.node(handle)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            main.post { requestRead(ACTION_READ_DELAY_MS) }
                        }
                    }
                    return@onWorker
                }
                clickedSearchPlaceholder = false
                bufferedSearchText = null
                lastSentSearchText = text
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                }
                reader.node(field.handle)?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                main.post { requestRead(ACTION_READ_DELAY_MS) }
            }
        }
        pendingSearchRunnable = task
        main.postDelayed(task, SET_TEXT_DEBOUNCE_MS)
    }

    /** Executes the parsed local Kula / Assistant command without sending it to Google Search. */
    fun runSearchCommand() {
        val cmd = _searchCommand.value ?: return
        if (cmd is QuickAction.Assistant) {
            showOriginal()
            val ok = AssistantHandoff.send(service, cmd.command)
            if (!ok) postNotice("No Google app found to ask.")
            _searchQuery.value = ""
            _searchCommand.value = null
            stitcher.reset()
            return
        }
        val handler = onRunLocalCommand ?: return
        worker.post {
            val result = handler(cmd)
            main.post {
                if (!ended) {
                    _searchQuery.value = ""
                    _searchCommand.value = null
                    bufferedSearchText = null
                    stitcher.reset()
                    if (!result.isNullOrBlank()) postNotice(result)
                }
            }
        }
    }

    /** Submit the search box: runs local commands first, else sends ACTION_IME_ENTER with exact submit fallback. */
    fun submitSearch(fieldKey: String? = null) {
        if (_searchCommand.value != null) {
            runSearchCommand()
            return
        }
        val currentQuery = _searchQuery.value.trim()
        if (currentQuery.isEmpty()) return
        pendingSearchRunnable?.let { main.removeCallbacks(it) }
        pendingSearchRunnable = null
        submit(fieldKey, currentQuery)
    }

    fun submit(fieldKey: String? = null, fallbackQuery: String? = null) = onWorker {
        val field = fieldKey?.let { key -> liveBlocks().firstOrNull { it.key == key } as? FieldBlock }
            ?: firstField(latest)
        if (field != null) {
            val node = reader.node(field.handle)
            if (node != null) {
                var updated = false
                if (!fallbackQuery.isNullOrBlank() && field.text != fallbackQuery) {
                    val args = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, fallbackQuery)
                    }
                    updated = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    bufferedSearchText = null
                    lastSentSearchText = fallbackQuery
                }
                if (updated) {
                    Thread.sleep(SUBMIT_SETTLE_MS)
                    if (ended) return@onWorker
                }
                val entered = node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                if (entered) {
                    main.post { requestRead(ACTION_READ_DELAY_MS) }
                    return@onWorker
                }
            }
        }
        // Only fall back to exact submit actions (never Voice/Lens/Song search or a random first row).
        val submitLabels = setOf("search", "go", "submit", "enter")
        val searchAction = latest?.actions?.firstOrNull {
            val lbl = it.label.trim().lowercase()
            lbl in submitLabels && !com.rohan.calmports.home.SearchWidgetHost.isNonSearchDescription(lbl)
        }
        if (searchAction != null) {
            perform(searchAction.handle, AccessibilityNodeInfo.ACTION_CLICK)
            return@onWorker
        }
        // Last resort in search mode: open the query directly in the Google app (never Chrome).
        if (searchMode && !fallbackQuery.isNullOrBlank()) {
            main.post {
                if (!ended) WebSearch.openInGoogleApp(service, fallbackQuery)
            }
        }
    }

    /**
     * Opens a link shown on the calm screen. The next reading sees which app came up and steps aside for it
     * (see [SessionPolicy.decide]). If nothing opens it, the calm screen stays and says so.
     */
    fun openLink(url: String) {
        if (!startLink(service, url)) return postNotice("No app can open that link.")
        requestRead(ACTION_READ_DELAY_MS, force = true)
        if (app.packageName in PortedApps.watchOnOpen) main.postDelayed({ if (!ended) showOriginal() }, WATCH_DELAY_MS)
    }

    /** Steps aside to the Calm pill and starts Google voice input so the user can see the mic UI. */
    fun launchVoice() {
        showOriginal()
        runCatching { service.startActivity(WebSearch.voice().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { postNotice("No voice typing found.") }
    }

    /** Steps aside to the Calm pill and launches Google Lens so the camera viewfinder is unobstructed. */
    fun launchLens() {
        showOriginal()
        if (!WebSearch.lens(service)) postNotice("Google Lens was not found.")
    }

    private fun postNotice(message: String) {
        _notice.value = message
        main.postDelayed({ if (_notice.value == message) _notice.value = null }, NOTICE_MS)
    }

    /** Scrolls the real list so more rows appear; the stitcher joins them to what is already shown. */
    fun loadMore(forward: Boolean) = onWorker {
        val list = latest?.list ?: return@onWorker
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (reader.node(list.handle)?.performAction(action) == true) {
            Thread.sleep(SEEK_SETTLE_MS)
            read()
        }
    }

    /** Copies and saves the real screen as JSON (see [ScreenExport]). */
    fun exportScreen(hideText: Boolean) = onWorker {
        val tree = latestTree ?: return@onWorker
        val message = ScreenExport.save(service, tree, latest?.packageName ?: app.packageName, latestScreen, hideText)
        main.post {
            _notice.value = message
            main.postDelayed({ _notice.value = null }, NOTICE_MS)
        }
    }

    /** Hide the calm screen and show the real app, with a small button to come back (video, long reads). */
    fun showOriginal() {
        projecting = false
        overlayHidden = false
        overlay.showPill(app.label) { showCalm() }
    }

    fun showCalm() {
        projecting = true
        overlayHidden = false
        overlay.show()
        requestRead(ACTION_READ_DELAY_MS, force = true)
    }

    /** Hide the overlay and open Android's native Recents / app switcher. */
    fun recents() {
        overlayHidden = true
        suspendOverlayUntil = SystemClock.uptimeMillis() + RECENTS_SUSPEND_MS
        overlay.hide()
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
        requestRead(RECENTS_SUSPEND_MS, force = true)
    }

    /**
     * Hide the overlay so Android captures the real app screen (with Pixel's native preview, Edit,
     * Share and Capture more toolbar), then leave the small Calm pill to return when ready.
     */
    fun screenshot() {
        projecting = false
        overlayHidden = true
        suspendOverlayUntil = SystemClock.uptimeMillis() + SCREENSHOT_HIDE_DELAY_MS + SCREENSHOT_RESTORE_DELAY_MS
        overlay.hide()
        main.postDelayed({
            if (ended) return@postDelayed
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
            main.postDelayed({
                if (!ended && !projecting) {
                    suspendOverlayUntil = 0L
                    overlayHidden = false
                    overlay.showPill(app.label) { showCalm() }
                }
            }, SCREENSHOT_RESTORE_DELAY_MS)
        }, SCREENSHOT_HIDE_DELAY_MS)
    }

    /** Step out to the real app and toggle Android split screen. */
    fun splitScreen() {
        showOriginal()
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
    }

    fun back() {
        if (overlay.consumeBack()) return
        if (searchMode) {
            if (allowHomeAsTarget) {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }
            end()
            return
        }
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        requestRead(ACTION_READ_DELAY_MS)
    }

    private fun perform(handle: Int, action: Int) {
        reader.node(handle)?.performAction(action)
        main.post { requestRead(ACTION_READ_DELAY_MS) }
    }

    private inline fun onWorker(crossinline block: () -> Unit) {
        worker.post { if (!ended) block() }
    }

    fun openSettings() {
        end()
        service.openSettings()
    }

    /** Close the calm screen and leave the real app behind it on the home screen. */
    fun close() {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        end()
    }

    fun end() {
        if (ended) return
        ended = true
        main.removeCallbacksAndMessages(null)
        overlay.destroy()
        thread.quitSafely()
        _state.value = Projection()
        onEnded(this)
    }

    private companion object {
        const val TAG = "CalmSession"
        const val SYSTEM_UI = "com.android.systemui"
        const val INITIAL_READ_DELAY_MS = 400L
        const val SEARCH_INITIAL_READ_DELAY_MS = 120L
        const val READ_DELAY_MS = 120L
        const val ACTION_READ_DELAY_MS = 160L
        const val MIN_READ_GAP_MS = 100L
        const val LAUNCH_TIMEOUT_MS = 8000L
        const val NOTICE_MS = 7000L
        const val WATCH_DELAY_MS = 350L
        const val RECENTS_SUSPEND_MS = 400L
        const val SCREENSHOT_HIDE_DELAY_MS = 180L
        const val SCREENSHOT_RESTORE_DELAY_MS = 500L
        const val SEEK_STEPS = 10
        const val SEEK_SETTLE_MS = 220L
        const val SET_TEXT_DEBOUNCE_MS = 100L
        const val LOCAL_EDIT_GRACE_MS = 500L
        const val DRAWER_CLOSE_GRACE_MS = 350L
        const val SUBMIT_SETTLE_MS = 120L

        val DUPLICATE_SEARCH_CONTROLS = setOf(
            "voice search",
            "search by voice",
            "search by mic",
            "microphone",
            "google lens",
            "lens",
            "search a song",
            "song search",
            "sound search",
            "clear",
            "clear query",
            "ai mode",
        )

        val EMPTY_SEARCH_NOISE = setOf(
            "discover",
            "trending searches",
            "trending",
            "what's trending",
            "ask anything",
        )
    }
}
