package com.rohan.calmports

import com.rohan.calmports.ui.LocalFinish
import com.rohan.calmports.home.LearnedWords
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.provider.Settings
import android.os.Bundle
import android.provider.AlarmClock
import android.speech.RecognizerIntent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.rohan.calmports.apps.AppsActions
import com.rohan.calmports.apps.AppArchive
import com.rohan.calmports.apps.AppsContent
import com.rohan.calmports.apps.AppsUi
import com.rohan.calmports.apps.Favorites
import com.rohan.calmports.apps.HiddenApps
import com.rohan.calmports.apps.Removal
import com.rohan.calmports.calendar.CalendarActions
import com.rohan.calmports.calendar.CalendarApp
import com.rohan.calmports.calendar.CalendarContent
import com.rohan.calmports.calendar.CalendarReader
import com.rohan.calmports.calendar.CalendarGridState
import com.rohan.calmports.calendar.CalendarList
import com.rohan.calmports.calendar.CalendarPrefs
import com.rohan.calmports.calendar.CalendarSettingsActions
import com.rohan.calmports.calendar.CalendarSettingsContent
import com.rohan.calmports.calendar.CalendarSettingsUi
import com.rohan.calmports.calendar.CalendarUi
import com.rohan.calmports.calendar.ColorUse
import com.rohan.calmports.calendar.EventActions
import com.rohan.calmports.calendar.EventContent
import com.rohan.calmports.calendar.EventDetails
import com.rohan.calmports.calendar.EventReader
import com.rohan.calmports.calendar.EventUi
import com.rohan.calmports.calendar.PhoneCalendar
import com.rohan.calmports.days.Answer
import com.rohan.calmports.days.Day
import com.rohan.calmports.days.DayActions
import com.rohan.calmports.days.DayCard
import com.rohan.calmports.days.DayKeeper
import com.rohan.calmports.days.DayLog
import com.rohan.calmports.days.DaySaver
import com.rohan.calmports.days.DaysActions
import com.rohan.calmports.days.DaysContent
import com.rohan.calmports.days.DaysUi
import com.rohan.calmports.days.Sources
import com.rohan.calmports.home.ActionParser
import com.rohan.calmports.home.Agenda
import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.CalEvent
import com.rohan.calmports.home.Kind
import com.rohan.calmports.home.AssistantHandoff
import com.rohan.calmports.home.ContactFormat
import com.rohan.calmports.home.ContactsReader
import com.rohan.calmports.home.HomeActions
import com.rohan.calmports.home.HomeContent
import com.rohan.calmports.home.HomeData
import com.rohan.calmports.home.HomeUi
import com.rohan.calmports.home.QuickAction
import com.rohan.calmports.home.QuickCalc
import com.rohan.calmports.home.GoogleSuggest
import com.rohan.calmports.home.PersonQuery
import com.rohan.calmports.home.SearchEntry
import com.rohan.calmports.home.SearchKind
import com.rohan.calmports.home.SearchMemory
import com.rohan.calmports.home.SearchMemoryStore
import com.rohan.calmports.home.SearchResult
import com.rohan.calmports.home.SearchWidgetHost
import com.rohan.calmports.home.SmartQuery
import com.rohan.calmports.home.Suggest
import com.rohan.calmports.home.SystemSettingsSearch
import com.rohan.calmports.home.UniversalSearch
import com.rohan.calmports.home.UsageReader
import com.rohan.calmports.home.WebSearch
import com.rohan.calmports.read.ReadEntry
import com.rohan.calmports.inbox.InboxItem
import com.rohan.calmports.inbox.InboxLogic
import com.rohan.calmports.inbox.InboxPrefs
import com.rohan.calmports.inbox.InboxScreen
import com.rohan.calmports.inbox.dial
import com.rohan.calmports.home.DriveAccount
import com.rohan.calmports.home.DriveClient
import com.rohan.calmports.home.DriveFile
import com.rohan.calmports.home.DriveFormat
import com.rohan.calmports.home.DriveStore
import com.rohan.calmports.keep.KeepScreen
import com.rohan.calmports.kula.SafeEdit
import com.rohan.calmports.kula.TodoFormat
import com.rohan.calmports.modes.FrictionGate
import com.rohan.calmports.modes.ModeEngine
import com.rohan.calmports.modes.ModesScreen
import com.rohan.calmports.modes.OpenDecision
import com.rohan.calmports.notify.MessageInbox
import com.rohan.calmports.notify.MessageListener
import com.rohan.calmports.notify.SourceKind
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.ports.PortedApps
import com.rohan.calmports.ports.Safety
import com.rohan.calmports.read.ToReadScreen
import com.rohan.calmports.service.CalmService
import com.rohan.calmports.setup.CalmOffContent
import com.rohan.calmports.setup.DriveAccountsContent
import com.rohan.calmports.setup.ESSENTIAL
import com.rohan.calmports.agents.Agent
import com.rohan.calmports.agents.AgentActions
import com.rohan.calmports.agents.AgentJob
import com.rohan.calmports.agents.AgentRunner
import com.rohan.calmports.agents.AgentWatch
import com.rohan.calmports.agents.Agents
import com.rohan.calmports.agents.AgentsUi
import com.rohan.calmports.agents.HandOver
import com.rohan.calmports.agents.JobLogic
import com.rohan.calmports.agents.JobSender
import com.rohan.calmports.agents.JobState
import com.rohan.calmports.agents.JobStore
import com.rohan.calmports.agents.Outcome
import com.rohan.calmports.agents.Readiness
import com.rohan.calmports.memo.MemoActions
import com.rohan.calmports.memo.Filling
import com.rohan.calmports.plan.Choice
import com.rohan.calmports.plan.DayPlan
import com.rohan.calmports.plan.Keep
import com.rohan.calmports.plan.PlanStore
import com.rohan.calmports.plan.PlanSync
import com.rohan.calmports.plan.StepState
import com.rohan.calmports.plan.Template
import com.rohan.calmports.plan.Templates
import com.rohan.calmports.plan.TemplatesActions
import com.rohan.calmports.plan.TemplatesContent
import com.rohan.calmports.memo.MemoAsk
import com.rohan.calmports.memo.MemoContent
import com.rohan.calmports.memo.MemoHold
import com.rohan.calmports.memo.MemoParser
import com.rohan.calmports.memo.NoteName
import com.rohan.calmports.memo.MemoStage
import com.rohan.calmports.memo.MemoState
import com.rohan.calmports.memo.Part
import com.rohan.calmports.memo.Place
import com.rohan.calmports.memo.PlacePick
import com.rohan.calmports.setup.HomeAppsContent
import com.rohan.calmports.setup.GesturesContent
import com.rohan.calmports.setup.AppSwitch
import com.rohan.calmports.setup.AppsSettingsContent
import com.rohan.calmports.setup.AppSettingsUi
import com.rohan.calmports.setup.SettingsActions
import com.rohan.calmports.setup.countsText
import com.rohan.calmports.setup.SettingsContent
import com.rohan.calmports.setup.SettingsUi
import com.rohan.calmports.setup.SetupScreen
import com.rohan.calmports.setup.doneSteps
import com.rohan.calmports.ui.CalmTheme
import com.rohan.calmports.vault.SaveResult
import com.rohan.calmports.vault.Vault
import com.rohan.calmports.vault.VaultStatus
import com.rohan.calmports.memo.MemoInboxActions
import com.rohan.calmports.memo.MemoInboxContent
import com.rohan.calmports.memo.MemoInboxUi
import com.rohan.calmports.sync.KulaSync
import com.rohan.calmports.sync.SyncContent
import com.rohan.calmports.vault.Filed
import com.rohan.calmports.vault.InboxCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Screens opened on top of the three you swipe between. */
private enum class Page { Apps, Settings, Setup, Modes, HomeApps, AppSettings, Connections, ToRead, MemoInbox, Keep, Sync, DriveAccounts, CalendarSettings, Days, Gestures, Templates }

private const val INBOX = 0
private const val HOME = 1
private const val CALENDAR = 2

class MainActivity : ComponentActivity() {
    companion object {
        /** Open straight into search. */
        const val EXTRA_SEARCH = "search"
        /** Back from sending something out of the Inbox. */
        const val EXTRA_INBOX = "inbox"
        /** Open straight into Calm ports Settings (e.g. from the search overlay More sheet). */
        const val EXTRA_SETTINGS = "settings"

        /** The package of an app a mode just stopped. */
        const val EXTRA_STOPPED = "stopped"
    }

    /** Bumped whenever something on the phone may have changed. */
    private var refresh by mutableIntStateOf(0)
    /** Goes up when sync brought something in. */
    private var arrived by mutableIntStateOf(0)
    /** Bumped when Home is pressed while we are already showing. */
    private var goHome by mutableIntStateOf(0)
    private val pages = mutableStateListOf<Page>()
    /** An app waiting behind the pause screen. */
    private var gate by mutableStateOf<Gate?>(null)
    /** Search was opened by swiping up on the Pixel home screen, so Back from it returns there. */
    private var fromSwipe = false
    private var widgetContainer: FrameLayout? = null
    private var pendingWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    private class Gate(val app: PortedApp, val seconds: Int, val note: String, val canOpen: Boolean, val openAt: (() -> Boolean)?)

    /** A calm app that was asked for while the service that makes it calm was not running. */
    private class CalmOff(val app: PortedApp, val openAt: (() -> Boolean)?)

    /** The event or to-do shown on top of whatever you were looking at. */
    private var shownItem by mutableStateOf<AgendaItem?>(null)
    /** The note Keep opens with, when you came from something that is in it. */
    private var keepStart by mutableStateOf<String?>(null)
    private val calendarPrefs by lazy { CalendarPrefs(applicationContext) }
    /** Kept here so the calendar is where you left it after opening another page. */
    private val calendarGrid by lazy { CalendarGridState(calendarPrefs.mode, calendarPrefs.hourDp) }
    private var gridEvents by mutableStateOf<List<CalEvent>?>(null)
    private var gridFailed by mutableStateOf(false)
    private var calmOff by mutableStateOf<CalmOff?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        JobStore.load(this)
        LearnedWords.start(this)
        if (DayKeeper.on(this)) DaySaver.schedule(this)
        KulaSync.start(this)
        com.rohan.calmports.read.LinkJob.start(this)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        if (!homePrefs().getBoolean("setup_done", false)) pages.add(Page.Setup)
        else if (savedInstanceState == null) openTarget(intent)

        // Keep the user-bound Google Search widget inflated & attached behind Calm ports so its
        // PendingIntents stay live for overlay search without ever flashing Google's UI.
        val root = FrameLayout(this)
        val hiddenSlot = FrameLayout(this).apply {
            alpha = 0f
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val compose = ComposeView(this).apply {
            setContent {
                val words = LearnedWords.words
                val writing = LearnedWords.on
                val finish = remember(words, writing) { { t: String -> if (writing) words.rest(t) else "" } }
                CalmTheme { androidx.compose.runtime.CompositionLocalProvider(LocalFinish provides finish) { App() } }
            }
        }
        root.addView(hiddenSlot, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(compose, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        widgetContainer = hiddenSlot
        setContentView(root)
        attachSearchWidget()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                // While you are looking, the laptop's changes come in within the minute.
                launch {
                    KulaSync.onArrived = { runOnUiThread { arrived++; refresh++ } }
                    try { while (true) { KulaSync.soon(this@MainActivity, 0); delay(60_000) } } finally { KulaSync.onArrived = null }
                }
                ModeEngine.applyGrayscale(this@MainActivity)
                withContext(Dispatchers.IO) { MessageListener.syncOrRebind(this@MainActivity) }
                attachSearchWidget()
                refresh++
            }
        }
    }

    override fun onStart() {
        super.onStart()
        runCatching { SearchWidgetHost.host(this).startListening() }
    }

    override fun onStop() {
        runCatching { SearchWidgetHost.host(this).stopListening() }
        super.onStop()
    }

    override fun onDestroy() {
        SearchWidgetHost.attachView(null)
        widgetContainer = null
        super.onDestroy()
    }

    private fun attachSearchWidget() {
        val slot = widgetContainer ?: return
        val boundId = SearchWidgetHost.boundWidgetId(this)
        if (boundId != AppWidgetManager.INVALID_APPWIDGET_ID && SearchWidgetHost.attachedId() == boundId && slot.childCount > 0) {
            return
        }
        slot.removeAllViews()
        val view = SearchWidgetHost.createBoundView(this)
        SearchWidgetHost.attachView(view, if (view != null) boundId else AppWidgetManager.INVALID_APPWIDGET_ID)
        if (view != null) {
            slot.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pages.clear()
        shownItem = null
        gate = null
        calmOff = null
        fromSwipe = false
        openTarget(intent)
        goHome++
    }

    private fun openTarget(intent: Intent) {
        intent.getStringExtra(EXTRA_STOPPED)?.let { pkg ->
            intent.removeExtra(EXTRA_STOPPED)
            showStop(PortedApp(pkg, appLabel(pkg), pkg), null)
            return
        }
        if (intent.getBooleanExtra(EXTRA_SETTINGS, false)) {
            pages.add(Page.Settings)
            return
        }
        if (intent.getBooleanExtra(EXTRA_INBOX, false)) {
            pages.add(Page.MemoInbox)
            return
        }
        if (!intent.getBooleanExtra(EXTRA_SEARCH, false)) return
        fromSwipe = true
        pages.add(Page.Apps)
    }

    /** Apps being downloaded again, until they are back or it did not work. */
    private var restoring by mutableStateOf<Set<String>>(emptySet())
    /** Something to say in the drawer about an app being removed or fetched. */
    private var archiveNotice by mutableStateOf("")

    private fun restore(app: PortedApp) {
        archiveNotice = when (AppArchive.restore(this, app)) {
            AppArchive.Restore.Asked -> { restoring = restoring + app.packageName; "" }
            AppArchive.Restore.Store -> ""
            AppArchive.Restore.Failed -> "The Play Store could not open for ${app.label}."
        }
    }

    /** Set when Home opens the drawer, so it comes up from the bottom then, and not on coming back to it from Settings. */
    private var drawerRises = false

    private fun homePrefs() = getSharedPreferences("calm_home", MODE_PRIVATE)

    @Composable
    private fun App() {
        val pager = rememberPagerState(initialPage = HOME) { 3 }
        LaunchedEffect(goHome) { pager.scrollToPage(HOME) }
        val vault = remember { Vault(applicationContext) }

        var now by remember { mutableStateOf(LocalDateTime.now()) }
        // Wakes just as each minute turns, so the clock is never behind.
        LaunchedEffect(refresh) { while (true) { now = LocalDateTime.now(); delay(60_010L - (System.currentTimeMillis() % 60_000)) } }
        var data by remember { mutableStateOf<HomeData?>(null) }
        val appState by lifecycle.currentStateFlow.collectAsState()
        val showing = appState.isAtLeast(Lifecycle.State.RESUMED)
        var calendarTick by remember { mutableIntStateOf(0) }
        var readTick by remember { mutableIntStateOf(0) }
        var readAt by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
        androidx.compose.runtime.DisposableEffect(refresh) {
            val watch = object : android.database.ContentObserver(android.os.Handler(mainLooper)) {
                override fun onChange(selfChange: Boolean) { calendarTick++ }
            }
            val watching = CalendarReader.granted(this@MainActivity) &&
                runCatching { contentResolver.registerContentObserver(android.provider.CalendarContract.CONTENT_URI, true, watch) }.isSuccess
            onDispose { if (watching) contentResolver.unregisterContentObserver(watch) }
        }
        // Read again when you come back, when the calendar changes, at midnight, and every few minutes while it's on screen.
        LaunchedEffect(refresh, now.toLocalDate(), calendarTick, showing) {
            if (!showing && data != null) return@LaunchedEffect
            // A burst of calendar changes is read once, not once each.
            if (calendarTick != readTick) delay(maxOf(400L, readAt + 15_000 - System.currentTimeMillis()))
            readTick = calendarTick
            while (true) {
                readAt = System.currentTimeMillis()
                withContext(Dispatchers.IO) { runCatching { HomeData.load(applicationContext, vault) }.getOrNull() }?.let { data = it }
                delay(3 * 60_000L)
            }
        }
        // Your lists, calendar and past searches help finish your words from the first day.
        LaunchedEffect(data) {
            val d = data ?: return@LaunchedEffect
            val lines = withContext(Dispatchers.Default) {
                val todos = (d.todos + d.undated).map { it.title } + d.done.orEmpty().values.flatten().map { Agenda.stripMeta(TodoFormat.parseTaskText(it).title) }
                val events = d.agenda.flatMap { it.items }.filter { it.kind == Kind.Event }.map { it.title }.distinct()
                val searches = SearchMemoryStore.load(applicationContext).filter(SearchMemory::isWeb).map { it.label }
                (todos + events + searches).map { it to 1.0 }
            }
            LearnedWords.seed(applicationContext, lines)
        }
        val apps = remember(refresh) { PortedApps.launchable(this) }
        val calm = remember(refresh) { val picked = PortedApps.chosenPackages(this); apps.map { it.packageName }.filter { it in picked && !Safety.blocked(it) }.toSet() }
        val archived = remember(refresh) { AppArchive.shelf(this, apps.mapTo(HashSet()) { it.packageName }) }
        val favorites = remember(refresh) { Favorites.list(this, (apps + archived).map { it.packageName }.toSet(), PortedApps.homeSuggestions) }
        LaunchedEffect(apps) { restoring = restoring - apps.mapTo(HashSet()) { it.packageName } }
        // Android does not say when its own question was turned down, so a download is not waited for forever.
        LaunchedEffect(restoring) {
            if (restoring.isNotEmpty()) { delay(3 * 60_000L); restoring = emptySet() }
        }
        DisposableEffect(Unit) {
            val stop = AppArchive.watch(
                this@MainActivity,
                changed = { refresh++ },
                failed = { pkg, wasRestoring, cancelled ->
                    if (wasRestoring) restoring = restoring - pkg
                    if (!cancelled) archiveNotice = if (wasRestoring) "Could not download that app. Try its Play Store page." else "Android could not archive that app. Hold it and choose Delete."
                },
            )
            onDispose { stop() }
        }
        val hidden = remember(refresh) { HiddenApps.list(this) }
        val byPackage = remember(apps) { apps.associateBy { it.packageName } }

        fun push(p: Page) { pages.add(p) }
        fun pop() {
            val left = pages.removeLastOrNull()
            if (left == Page.Setup) homePrefs().edit().putBoolean("setup_done", true).apply()
            // Reading everything again takes long enough to see. The drawer already does it for each thing it changes.
            if (left != Page.Apps) refresh++
            if (fromSwipe && pages.isEmpty()) {
                fromSwipe = false
                moveTaskToBack(true)
            }
        }

        val g = gate
        if (g != null) {
            BackHandler { gate = null }
            FrictionGate(
                appLabel = g.app.label,
                seconds = g.seconds,
                note = g.note,
                canOpen = g.canOpen,
                onOpen = {
                    ModeEngine.recordOpen(this, g.app.packageName)
                    ModeEngine.pass.allow(g.app.packageName)
                    gate = null
                    launch(g.app, g.openAt)
                },
                onCancel = { gate = null },
            )
            return
        }

        val off = calmOff
        if (off != null) {
            val connected by CalmService.connected.collectAsState()
            // Back from Settings with the service on: carry on to the app that was asked for.
            LaunchedEffect(connected) {
                if (connected) {
                    calmOff = null
                    launch(off.app, off.openAt)
                }
            }
            BackHandler { calmOff = null }
            CalmOffContent(
                appLabel = off.app.label,
                switchedOn = remember(refresh) { CalmService.isEnabled(this) },
                onBack = { calmOff = null },
                onSettings = { runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } },
                onAppInfo = {
                    runCatching {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    }
                },
                onOpenNormally = {
                    calmOff = null
                    openNormally(off.app, off.openAt)
                },
            )
            return
        }

        // Declared before the screens, so a screen with its own Back step gets it first.
        BackHandler(enabled = pages.isNotEmpty()) { pop() }
        val top = pages.lastOrNull()
        // Home stays where it is behind the drawer, so it is already there when the drawer slides off. Over another app there is no Home behind.
        val covered = top == Page.Apps
        if (top == null || covered && !fromSwipe) {
            androidx.compose.foundation.layout.Box(if (covered) Modifier.clearAndSetSemantics {} else Modifier) {
                Main(pager, vault, now, data, apps, calm, favorites, byPackage, ::push, covered)
            }
        }
        when (top) {
            null -> Unit
            // Keyed, so each swipe up starts with an empty search box.
            Page.Apps -> key(goHome) { Apps(pager, vault, data, apps, archived, byPackage, calm, favorites, hidden, ::push, ::pop) }
            Page.Setup -> SetupScreen(refresh, changed = { refresh++ }, onDone = ::pop)
            Page.Settings -> {
                val connected by CalmService.connected.collectAsState()
                val hears by MessageListener.connected.collectAsState()
                val setup = remember(refresh, connected, hears) {
                    com.rohan.calmports.setup.setupSummary(com.rohan.calmports.setup.doneSteps(this), com.rohan.calmports.setup.stepTrouble(this).keys)
                }
                // Looked at again every few seconds, so the name changes when a window starts or ends.
                var mode by remember(refresh) { mutableStateOf(ModeEngine.currentMode(this)?.name) }
                LaunchedEffect(refresh) { while (true) { delay(5_000); mode = ModeEngine.currentMode(this@MainActivity)?.name } }
                var shownCalendars by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(refresh) {
                    shownCalendars = withContext(Dispatchers.IO) {
                        if (!CalendarReader.granted(applicationContext)) "Not allowed yet"
                        else runCatching { CalendarList.read(applicationContext) }.getOrNull()?.let { list -> "${list.count { it.shown }} of ${list.size} calendars shown" }
                    }
                }
                val settingsUi = remember(refresh, apps, favorites, calm, hidden, connected) {
                    // Only apps still on the phone are counted, the same ones the Apps page lists.
                    fun known(packages: Collection<String>) = packages.count { it in byPackage }
                    val drives = com.rohan.calmports.home.LocalDriveStore.folders(this).size + DriveStore.accounts(this).size
                    SettingsUi(
                        daysOn = DayKeeper.on(this),
                        templateCount = PlanStore.templates(this).size,
                        apps = if (apps.isEmpty()) null else countsText(
                            known(favorites) to "pinned", known(InboxPrefs(this).sources()) to "in Messages",
                            known(calm.filter { !Safety.blocked(it) }) to "plain text", known(hidden) to "hidden", none = "Nothing changed yet",
                        ),
                        connections = listOfNotNull(
                            if (vault.hasVault()) "Kula" else null,
                            if (drives == 0) null else if (drives == 1) "1 Google Drive" else "$drives Google Drives",
                        ).joinToString().ifEmpty { "Nothing connected" },
                        gestures = listOfNotNull(
                            if (connected && CalmService.pixelHomeEnabled(this)) "Pixel gestures" else null,
                            if (connected && CalmService.swipeEnabled(this)) "swipe up" else null,
                            if (connected && CalmService.overlaySearchEnabled(this)) "calm Google search" else null,
                            if (SearchMemoryStore.googleOn(this)) "Google suggestions" else null,
                        ).joinToString().ifEmpty { "All off" }.replaceFirstChar { it.uppercase() },
                    )
                }
                SettingsContent(
                    settingsUi.copy(setup = setup, mode = mode, calendar = shownCalendars),
                    object : SettingsActions {
                        override fun back() = pop()
                        override fun setup() = push(Page.Setup)
                        override fun modes() = push(Page.Modes)
                        override fun apps() = push(Page.AppSettings)
                        override fun calendar() = push(Page.CalendarSettings)
                        override fun days() = push(Page.Days)
                        override fun connections() = push(Page.Connections)
                        override fun templates() = push(Page.Templates)
                        override fun gestures() = push(Page.Gestures)
                    },
                )
            }
            Page.Connections -> com.rohan.calmports.setup.ConnectionsContent(
                kulaConnected = remember(refresh) { vault.hasVault() },
                syncState = remember(refresh) { KulaSync.status(this).let { if (!it.paired) "Off" else if (it.error.isNotEmpty()) "Check" else "On" } },
                onSync = { push(Page.Sync) },
                driveCount = remember(refresh) { com.rohan.calmports.home.LocalDriveStore.folders(this).size + DriveStore.accounts(this).size },
                onBack = ::pop,
                onSetup = { push(Page.Setup) },
                onDisconnectKula = { vault.disconnect(); refresh++ },
                onDrives = { push(Page.DriveAccounts) },
                onAiApps = { startActivity(Intent(this, com.rohan.calmports.agents.AgentTestActivity::class.java)) },
            )
            Page.Gestures -> {
                val connected by CalmService.connected.collectAsState()
                val swipe = remember(refresh) { CalmService.swipeEnabled(this) }
                val pixelHome = remember(refresh) { CalmService.pixelHomeEnabled(this) }
                val overlaySearch = remember(refresh) { CalmService.overlaySearchEnabled(this) }
                val bindWidget = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                    val id = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
                        ?: pendingWidgetId
                    if (result.resultCode == RESULT_OK && id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                        SearchWidgetHost.replaceWidgetId(this, id)
                        attachSearchWidget()
                    } else if (id != AppWidgetManager.INVALID_APPWIDGET_ID && id != SearchWidgetHost.boundWidgetId(this)) {
                        runCatching { SearchWidgetHost.host(this).deleteAppWidgetId(id) }
                    }
                    pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
                    refresh++
                }
                GesturesContent(
                    accessibilityOn = connected,
                    swipeOn = swipe,
                    pixelHomeOn = pixelHome,
                    defaultIsCalm = remember(refresh) { HomeMode.isDefault(this) },
                    overlaySearchOn = overlaySearch,
                    widgetBound = remember(refresh) { SearchWidgetHost.isBound(this) },
                    onBack = ::pop,
                    onSetup = { push(Page.Setup) },
                    onSwipe = { CalmService.setSwipe(this, !swipe); refresh++ },
                    onPixelHome = {
                        val next = !pixelHome
                        if (next && HomeMode.isOn(this)) HomeMode.set(this, false)
                        CalmService.setPixelHome(this, next)
                        refresh++
                    },
                    onOverlaySearch = { CalmService.setOverlaySearch(this, !overlaySearch); refresh++ },
                    onBindWidget = {
                        val provider = SearchWidgetHost.findGoogleSearchProvider(this)
                        if (provider != null && SearchWidgetHost.trySilentBind(this, provider.provider) != null) {
                            attachSearchWidget()
                            refresh++
                        } else {
                            val pair = SearchWidgetHost.bindOrPickIntent(this)
                            if (pair != null) {
                                val (id, bindIntent) = pair
                                pendingWidgetId = id
                                runCatching { bindWidget.launch(bindIntent) }
                            } else {
                                refresh++
                            }
                        }
                    },
                    googleSuggestOn = remember(refresh) { SearchMemoryStore.googleOn(this) },
                    onGoogleSuggest = { SearchMemoryStore.setGoogle(this, !SearchMemoryStore.googleOn(this)); refresh++ },
                    finishOn = LearnedWords.on,
                    learned = LearnedWords.count,
                    onFinish = { LearnedWords.switch(this, !LearnedWords.on) },
                    onForget = { LearnedWords.forget(this) },
                )
            }
            Page.DriveAccounts -> {
                var localFolders by remember { mutableStateOf(com.rohan.calmports.home.LocalDriveStore.folders(this)) }
                var accounts by remember { mutableStateOf(DriveStore.accounts(this)) }
                var status by remember { mutableStateOf("") }
                var pendingEmail by remember { mutableStateOf<String?>(null) }
                val playOk = remember { DriveClient.isPlayServicesAvailable(this) }

                val localFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                    if (uri != null) {
                        com.rohan.calmports.home.LocalDriveStore.add(this@MainActivity, uri)
                        localFolders = com.rohan.calmports.home.LocalDriveStore.folders(this@MainActivity)
                        status = "Added local folder."
                        refresh++
                    }
                }

                fun saveAuthorized(accessToken: String?, fallbackEmail: String?) {
                    if (accessToken.isNullOrBlank()) {
                        status = "Authorization did not return a token."
                        return
                    }
                    lifecycleScope.launch {
                        val fetched = withContext(Dispatchers.IO) { DriveClient.fetchEmail(accessToken) }
                        val email = fetched ?: fallbackEmail
                        if (email.isNullOrBlank()) {
                            status = "Connected, but could not read the account email."
                        } else {
                            val existing = DriveStore.accounts(this@MainActivity).firstOrNull { it.email.equals(email, ignoreCase = true) }
                            DriveStore.add(this@MainActivity, DriveAccount(email, existing?.label.orEmpty()))
                            accounts = DriveStore.accounts(this@MainActivity)
                            status = "Connected $email"
                            refresh++
                        }
                    }
                }

                val authLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
                    val target = pendingEmail
                    pendingEmail = null
                    if (res.resultCode != RESULT_OK) {
                        status = "Cancelled."
                        return@rememberLauncherForActivityResult
                    }
                    val auth = DriveClient.resultFromIntent(this@MainActivity, res.data)
                    saveAuthorized(auth?.accessToken, target)
                }

                fun launchAuth(req: com.google.android.gms.auth.api.identity.AuthorizationRequest, fallbackEmail: String?) {
                    if (!playOk) {
                        status = "Google Play Services is not available on this phone."
                        return
                    }
                    pendingEmail = fallbackEmail
                    lifecycleScope.launch {
                        val result = runCatching { DriveClient.authorize(this@MainActivity, req) }.getOrElse { err ->
                            pendingEmail = null
                            status = "Google Drive sign-in failed: ${err.message ?: "check OAuth client ID & SHA-1"}"
                            return@launch
                        }
                        if (result.hasResolution()) {
                            val pi = result.pendingIntent
                            if (pi != null) {
                                runCatching {
                                    authLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(pi.intentSender).build())
                                }.onFailure {
                                    pendingEmail = null
                                    status = "Could not open Google sign-in."
                                }
                            } else {
                                pendingEmail = null
                                status = "Could not start Google sign-in."
                            }
                        } else {
                            pendingEmail = null
                            saveAuthorized(result.accessToken, fallbackEmail)
                        }
                    }
                }

                DriveAccountsContent(
                    localFolders = localFolders,
                    accounts = accounts,
                    status = status,
                    playServicesOk = playOk,
                    onBack = ::pop,
                    onAddLocal = { localFolderPicker.launch(null) },
                    onRenameLocal = { folder, label ->
                        com.rohan.calmports.home.LocalDriveStore.rename(this@MainActivity, folder.uri, label)
                        localFolders = com.rohan.calmports.home.LocalDriveStore.folders(this@MainActivity)
                        refresh++
                    },
                    onRemoveLocal = { folder ->
                        com.rohan.calmports.home.LocalDriveStore.remove(this@MainActivity, folder.uri)
                        localFolders = com.rohan.calmports.home.LocalDriveStore.folders(this@MainActivity)
                        status = "Removed ${folder.displayName}"
                        refresh++
                    },
                    onAdd = { launchAuth(DriveClient.buildAddAccountRequest(), null) },
                    onReconnect = { acc -> launchAuth(DriveClient.buildReconnectRequest(acc.email), acc.email) },
                    onRename = { acc, label ->
                        DriveStore.rename(this@MainActivity, acc.email, label)
                        accounts = DriveStore.accounts(this@MainActivity)
                        refresh++
                    },
                    onRemove = { acc ->
                        DriveStore.remove(this@MainActivity, acc.email)
                        accounts = DriveStore.accounts(this@MainActivity)
                        status = "Removed ${acc.email}"
                        refresh++
                    },
                )
            }
            Page.CalendarSettings -> CalendarSettingsPage(vault, ::pop)
            Page.Modes -> ModesScreen(onClose = ::pop)
            Page.Days -> DaysPage(apps, ::pop)
            Page.Templates -> TemplatesPage(::pop)
            Page.ToRead -> ToReadScreen(onClose = ::pop)
            Page.Keep -> KeepScreen(vault, arrived, start = keepStart, onClose = ::pop)
            Page.Sync -> {
                val scope = rememberCoroutineScope()
                var busy by remember { mutableStateOf(false) }
                var notice by remember { mutableStateOf("") }
                var times by remember { mutableIntStateOf(0) }
                fun work(op: () -> String) {
                    if (busy) return
                    busy = true
                    scope.launch {
                        notice = withContext(Dispatchers.IO) { runCatching(op).getOrElse { it.message.orEmpty() } }
                        busy = false
                        times++
                        refresh++
                    }
                }
                SyncContent(
                    remember(refresh, times) { KulaSync.status(this) }, System.currentTimeMillis(), remember(refresh) { vault.hasVault() }, busy, notice, onBack = ::pop,
                    onPair = { code -> work { KulaSync.pair(this, code).ifEmpty { KulaSync.runOnce(this); "Connected." } } },
                    onSync = { work { KulaSync.runOnce(this); "" } },
                    onUnpair = { work { KulaSync.unpair(this); "Disconnected." } },
                )
            }
            Page.MemoInbox -> MemoInboxPage(vault, data, pager, ::push, ::pop)
            Page.HomeApps -> HomeAppsContent(
                apps = favorites.mapNotNull { pkg -> byPackage[pkg] ?: archived.firstOrNull { it.packageName == pkg } },
                onBack = ::pop,
                onMove = { app, by -> Favorites.save(this, Favorites.move(favorites, app.packageName, by)); refresh++ },
                onRemove = { app -> Favorites.save(this, favorites - app.packageName); refresh++ },
            )
            Page.AppSettings -> {
                val prefs = remember { InboxPrefs(this) }
                var inbox by remember { mutableStateOf(prefs.sources()) }
                AppsSettingsContent(
                    AppSettingsUi(
                        apps = apps,
                        on = mapOf(AppSwitch.Pinned to favorites.toSet(), AppSwitch.Inbox to inbox, AppSwitch.Calm to calm, AppSwitch.Hidden to hidden),
                        noCalm = remember(apps) { apps.map { it.packageName }.filter { Safety.blocked(it) }.toSet() },
                        pinsFull = favorites.size >= Favorites.MAX,
                    ),
                    onBack = ::pop,
                    onOrder = { push(Page.HomeApps) },
                ) { app, switch ->
                    val pkg = app.packageName
                    when (switch) {
                        AppSwitch.Pinned -> Favorites.save(this, Favorites.toggle(favorites, pkg))
                        AppSwitch.Hidden -> HiddenApps.save(this, HiddenApps.toggle(hidden, pkg))
                        AppSwitch.Calm -> PortedApps.choose(this, pkg, pkg !in calm)
                        AppSwitch.Inbox -> {
                            inbox = if (pkg in inbox) inbox - pkg else inbox + pkg
                            prefs.saveSources(inbox)
                            MessageListener.instance?.reload()
                        }
                    }
                    refresh++
                }
            }
        }
        ShownItem(vault, data, calendarTick)
    }

    /** An event or to-do, over whatever page it was opened from, so going back puts you right where you were. */
    @Composable
    private fun ShownItem(vault: Vault, data: HomeData?, calendarTick: Int) {
        val item = shownItem
        var last by remember { mutableStateOf<AgendaItem?>(null) }
        if (item != null && last != item) last = item
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        LaunchedEffect(item) { if (item != null) focus.clearFocus() }
        AnimatedVisibility(
            item != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(260)) { it / 12 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 12 },
        ) {
            val showing = last ?: return@AnimatedVisibility
            BackHandler { shownItem = null }
            var notice by remember(showing) { mutableStateOf("") }
            var read by remember(showing) { mutableStateOf<Result<EventDetails?>?>(null) }
            if (showing.kind == Kind.Event) LaunchedEffect(showing, refresh, calendarTick) {
                read = withContext(Dispatchers.IO) { EventReader.read(applicationContext, showing) }
            }
            fun open(intent: Intent, problem: String) { notice = if (runCatching { startActivity(intent) }.isSuccess) "" else problem }
            val details = read?.getOrNull()
            androidx.compose.foundation.layout.Box(Modifier.pointerInput(Unit) {}) {
                EventContent(
                    EventUi(showing, LocalDate.now(), details, gone = read?.isSuccess == true && details == null, failed = read?.isFailure == true, notice = notice, said = remember(showing) { if (showing.kind == Kind.Todo) PlanStore.said(this@MainActivity, showing.title) else "" }),
                    object : EventActions {
                        override fun back() { shownItem = null }
                        override fun openSource() {
                            val source = details?.source ?: return
                            if (source.showsEvent && CalendarApp.openEvent(this@MainActivity, details.item, source.app)) return
                            val app = source.app?.let { packageManager.getLaunchIntentForPackage(it) }
                            if (app == null) notice = "${source.name} couldn't be opened." else open(app, "${source.name} couldn't be opened.")
                        }
                        override fun openInCalendar() {
                            if (!CalendarApp.openEvent(this@MainActivity, details?.item ?: showing)) notice = "No calendar app could open that."
                        }
                        override fun openLink(url: String) = open(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "Nothing could open that link.")
                        override fun openMap(place: String) = open(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))), "No maps app found.")
                        override fun tick() = editTodo(data, showing, { vault.tickTodo(showing.sourceRel, it, showing.rawTaskText) }, ::saved)
                        override fun reschedule(newDue: String) =
                            editTodo(data, showing, { vault.rescheduleTodo(showing.sourceRel, it, showing.rawTaskText, newDue) }, ::saved)
                        private fun saved(problem: String) { if (problem.isEmpty()) shownItem = null else notice = problem }
                        override fun openNote() {
                            lifecycleScope.launch {
                                val uri = withContext(Dispatchers.IO) { runCatching { vault.fileUri(showing.sourceRel) }.getOrNull() }
                                val opened = uri != null && listOf("text/markdown", "text/plain").any { type ->
                                    runCatching {
                                        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                    }.isSuccess
                                }
                                notice = if (opened) "" else "Nothing on this phone could open that note."
                            }
                        }
                    },
                )
            }
        }
    }

    /** Writes only if the note is still as it was when the list was read. [done] gets what went wrong, or nothing. */
    private fun editTodo(data: HomeData?, todo: AgendaItem, write: (SafeEdit.Snapshot) -> SaveResult, done: (String) -> Unit) {
        val snapshot = data?.todoSnapshots?.get(todo.sourceRel)
        lifecycleScope.launch {
            val result = if (snapshot == null) SaveResult.Conflict else withContext(Dispatchers.IO) {
                runCatching { write(snapshot) }.getOrElse { SaveResult.IoError(it.message.orEmpty()) }
            }
            done(saveNotice(result, saved = ""))
            refresh++
        }
    }

    /** The name of a memo's place as the Inbox shows it, and the exact line it becomes there. */
    private fun placeOf(place: Place, text: String): Pair<String, String> = when (place) {
        Place.Todo -> InboxCard.TODO to MemoParser.todo(text, TodoFormat.today()).line()
        Place.Read -> InboxCard.READ to com.rohan.calmports.read.ReadList.linesFor(MemoParser.message(text), today = TodoFormat.today()).singleOrNull().orEmpty()
        else -> place.label to ""
    }

    private fun sendOn(vault: Vault, to: String, line: String, text: String, rel: String, into: String = "", labels: List<String>? = null): SaveResult = when (to) {
        InboxCard.TODO -> vault.addTodoLineResult(line)
        InboxCard.READ -> vault.addToReadResult(MemoParser.message(text))
        InboxCard.KEEP -> if (into.isEmpty()) vault.keepFromInbox(rel, labels) else vault.addToKeepNote(into, rel, InboxCard.spread(line))
        else -> SaveResult.Saved
    }

    /** What a memo that names a note puts in it, on one line. Empty when that is simply its own words. */
    private fun addedTo(note: NoteName, text: String): String = MemoParser.toNote(text, listOf(note))?.second.orEmpty().let(InboxCard::oneLine)

    /** Takes a memo that was just filed out of its place again, and puts its card away. */
    private fun takeBack(vault: Vault, rel: String): Boolean {
        val card = vault.readText(rel)?.let { InboxCard.parse(rel, it) } ?: return false
        return vault.moveCard(card, "", "") { SaveResult.Saved } == SaveResult.Saved && vault.changeFile(rel, "undo memo", InboxCard::letGo) == SaveResult.Saved
    }

    /** Opens what puts an agent right: its page in the store, Screen access, or the app to sign in. False if nothing could open it. */
    private fun openFix(agent: Agent, state: Readiness?): Boolean {
        val go = when (state) {
            Readiness.Missing -> agent.packageName?.let { Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$it")) }
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${agent.label}&c=apps"))
            Readiness.NoAccess -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            else -> Agents.onPhone(this)[agent]?.let { packageManager.getLaunchIntentForPackage(it.packageName) }
        } ?: return true
        if (state == Readiness.SignedOut) JobStore.signedOut(this, agent, false)
        return runCatching { startActivity(go) }.isSuccess
    }

    @Composable
    private fun MemoInboxPage(vault: Vault, data: HomeData?, pager: PagerState, push: (Page) -> Unit, pop: () -> Unit) {
        val scope = rememberCoroutineScope()
        var tick by remember { mutableIntStateOf(0) }
        /** Every card that was read, older ones too, so a to-do can still find its memo. */
        var cards by remember { mutableStateOf<List<InboxCard>?>(null) }
        var notes by remember { mutableStateOf<List<com.rohan.calmports.keep.KeepNote>>(emptyList()) }
        var reading by remember { mutableIntStateOf(0) }
        var notice by remember { mutableStateOf("") }
        var undo by remember { mutableStateOf<(() -> SaveResult)?>(null) }
        val jobs by JobStore.jobs.collectAsState()
        val screenAccess by CalmService.connected.collectAsState()
        val readiness = remember(refresh, screenAccess, jobs) { JobStore.readiness(this) }
        val report by JobStore.report.collectAsState()
        LaunchedEffect(report) { if (report.isNotEmpty()) { notice = report; undo = null; JobStore.report.value = "" } }
        // Sending takes over the screen, so it waits until you have finished sorting, and a few seconds more for Undo.
        var busy by remember { mutableStateOf(false) }
        val queued = jobs.filter { it.state == JobState.Queued }.map { it.id }
        val lifecycleState by lifecycle.currentStateFlow.collectAsState()
        val here = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && shownItem == null
        LaunchedEffect(queued, here, busy) {
            if (queued.isEmpty() || !here || busy) return@LaunchedEffect
            delay(5_000)
            if (JobSender.start(applicationContext, inbox = true)) { notice = ""; undo = null }
        }
        /** To-dos just deleted, until the lists are read again. */
        var gone by remember(data) { mutableStateOf(emptySet<String>()) }
        val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) { vault.remember(uri); refresh++ } }
        val titles = remember { com.rohan.calmports.read.LinkTitles(applicationContext, vault) }
        var silent by remember { mutableStateOf(emptySet<String>()) }
        var reader by remember { mutableStateOf<com.rohan.calmports.read.SavedLink?>(null) }
        // Links are read while this is open too, and each one shows as soon as it is known.
        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) { runCatching { titles.fill(vault.savedLinks(), TodoFormat.today()) { tick++ } } }
            tick++
        }
        LaunchedEffect(refresh, tick) {
            withContext(Dispatchers.IO) { runCatching { vault.inboxCards(days = 3650).let { l -> l to l.filter { !it.named && titles.gaveUp(it.url) }.mapTo(HashSet()) { it.rel } } }.getOrNull() }
                ?.let { (l, s) -> cards = l; silent = s }
            withContext(Dispatchers.IO) { runCatching { vault.keepNotes() }.getOrNull() }?.let { notes = it }
            // The same things To read lists: links from anywhere, then files and titles.
            withContext(Dispatchers.IO) { runCatching { vault.savedLinks().size + vault.readList().count { !it.done && it.url.isEmpty() } }.getOrNull() }?.let { reading = it }
        }
        fun run(done: String, back: (() -> SaveResult)?, work: () -> SaveResult) {
            scope.launch {
                val r = withContext(Dispatchers.IO) { runCatching(work).getOrElse { SaveResult.IoError(it.message.orEmpty()) } }
                notice = if (r == SaveResult.Saved) done else saveNotice(r, saved = "")
                undo = if (r == SaveResult.Saved) back else null
                tick++
                refresh++
            }
        }
        /** Gone from the screen at once; the files follow, and whatever could not be deleted comes back. */
        fun show(rels: Set<String>, to: String, into: String) { cards = cards?.map { if (it.rel in rels) it.copy(to = to, line = "", into = into) else it } }
        fun say(rel: String, words: String) { cards = cards?.map { if (it.rel == rel) it.copy(title = words.lines().first(), words = words, about = "") else it } }
        fun hide(rels: Set<String>) { cards = cards?.filter { it.rel !in rels } }
        fun moveTo(card: InboxCard, to: String, into: String = "", known: String = "", labels: List<String>? = null): SaveResult {
            val place = Place.notAgents.firstOrNull { it.label == to }
            val line = known.ifEmpty { if (place == null) "" else placeOf(place, card.words).second }
            return vault.moveCard(card, to, line, into) { rel -> sendOn(vault, to, line, card.words, rel, into, labels) }
        }
        /** The card as it is written now, for taking a move back. */
        fun now(rel: String) = vault.readText(rel)?.let { InboxCard.parse(rel, it) }
        fun putBack(card: InboxCard): SaveResult = now(card.rel)?.let { moveTo(it, card.to, card.into, card.line) } ?: SaveResult.Conflict
        fun nameOf(rel: String) = notes.firstOrNull { it.rel == rel }?.let { NoteName(it.rel, it.name, it.isList) }
        fun putRight(card: InboxCard, words: String): SaveResult {
            val today = TodoFormat.today()
            val was = MemoParser.todo(card.words, card.day.ifEmpty { today }).title
            var line = ""
            val r = vault.reword(
                card, words,
                task = { raw, done -> MemoParser.reworded(raw, card.words, words, card.day.ifEmpty { today }, today, done)?.also { line = it } },
                added = if (card.added.isEmpty()) "" else nameOf(card.into)?.let { MemoParser.toNote(words, listOf(it))?.second } ?: words,
            )
            if (r == SaveResult.Saved && line.isNotEmpty()) {
                val title = MemoParser.todo(words, today).title
                PlanStore.reworded(this, was, title, line)
                if (!words.equals(title, ignoreCase = true)) PlanStore.keepSaid(this, title, words)
            }
            return r
        }
        /** The card with its words put right first, if they were. Null when that could not be saved. */
        fun ready(card: InboxCard, words: String?): InboxCard? =
            if (words == null || words == card.words) card else if (putRight(card, words) == SaveResult.Saved) now(card.rel) else null
        val open = (data?.todos.orEmpty() + data?.undated.orEmpty()).filter { it.rawTaskText !in gone }
        val recent = LocalDate.now().minusDays(7).toString()
        val sources = remember(cards) { InboxCard.todoSources(cards.orEmpty()) }
        val inPlan = remember(refresh, tick) {
            listOf(LocalDate.now().plusDays(1) to "tomorrow", LocalDate.now() to "today").flatMap { (day, name) ->
                PlanStore.plan(this, day)?.steps.orEmpty().filter { it.raw.isNotEmpty() }.map { it.raw to "${it.label} in $name's plan" }
            }.toMap()
        }
        reader?.let { l ->
            com.rohan.calmports.read.ReaderScreen(
                vault, titles, l, onClose = { reader = null },
                onDone = { reader = null; run("Finished", null) { if (vault.markLink(l, com.rohan.calmports.read.Links.LET_GO)) SaveResult.Saved else SaveResult.Conflict } },
            )
            return
        }
        MemoInboxContent(
            MemoInboxUi(
                TodoFormat.today(), cards?.filter { it.to.isEmpty() || it.day >= recent }, open, notes.filter { !it.card.archived && !it.card.trashed }, todosKnown = data?.vaultConnected == true,
                events = data?.agenda.orEmpty().flatMap { it.items }.count { it.kind == com.rohan.calmports.home.Kind.Event },
                reading = reading, connected = data?.vaultConnected ?: true, notice = notice, canUndo = undo != null, silent = silent,
                finished = data?.finished.orEmpty().filter { it.rawTaskText !in gone }, sources = sources, inPlan = inPlan,
                names = remember(notes) { notes.associate { it.rel to it.name } },
                agents = readiness, chats = remember(jobs) { com.rohan.calmports.memo.recentChats(jobs, 4) },
            ),
            object : MemoInboxActions {
                override fun back() = pop()
                override fun move(cards: List<InboxCard>, to: String, words: String?, labels: List<String>?) {
                    val card = cards.singleOrNull() ?: return moveAll(cards, to, "", to, labels)
                    if (to == InboxCard.CALENDAR) {
                        val t = MemoParser.todo(words ?: card.words, TodoFormat.today())
                        val start = runCatching {
                            LocalDate.parse(t.due).atTime(LocalTime.parse(t.at.ifEmpty { "12:00" })).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        }.getOrDefault(0)
                        if (!CalendarApp.newEvent(this@MainActivity, t.title, startMs = start)) { notice = "No calendar app could open a new event."; return }
                    }
                    // Shown in its new place straight away, so the next one can come up.
                    show(setOf(card.rel), to, "")
                    run("Moved to $to", { putBack(card) }) { ready(card, words)?.let { moveTo(it, to, labels = labels) } ?: SaveResult.Conflict }
                }
                override fun addTo(cards: List<InboxCard>, note: com.rohan.calmports.keep.KeepNote, words: String?) {
                    val card = cards.singleOrNull() ?: return moveAll(cards, InboxCard.KEEP, note.rel, note.name)
                    show(setOf(card.rel), InboxCard.KEEP, note.rel)
                    run("Added to ${note.name}", { putBack(card) }) {
                        ready(card, words)?.let { moveTo(it, InboxCard.KEEP, note.rel, addedTo(NoteName(note.rel, note.name, note.isList), it.words)) } ?: SaveResult.Conflict
                    }
                }
                override fun busy(on: Boolean) { busy = on }
                override fun fix(agent: Agent) { if (!openFix(agent, readiness[agent])) notice = "Couldn't open that." }
                override fun handTo(cards: List<InboxCard>, to: Agent, chat: AgentJob?, ask: String, words: String?) {
                    // One that is already in a place stays there: asking about a to-do does not finish it.
                    fun stays(c: InboxCard) = c.to in InboxCard.PLACES
                    val file = cards.singleOrNull()?.takeIf { it.url.isEmpty() && it.file.isNotEmpty() }
                    if (file != null) return handFile(file, to, ask, words)
                    show(cards.filterNot(::stays).mapTo(HashSet()) { it.rel }, to.label, "")
                    scope.launch {
                        val went = withContext(Dispatchers.IO) {
                            runCatching {
                                (if (cards.size == 1) listOfNotNull(ready(cards[0], words)) else cards).filter { stays(it) || moveTo(it, to.label) == SaveResult.Saved }
                            }.getOrDefault(emptyList())
                        }
                        if (went.isEmpty()) {
                            notice = saveNotice(SaveResult.Conflict, saved = "")
                            undo = null
                        } else {
                            val before = chat?.let { JobStore.job(it.id) }
                            val id = before?.id ?: JobStore.newId()
                            val message = HandOver.message(went, ask)
                            JobStore.update { if (before != null) HandOver.carryOn(it, id, message) else HandOver.start(it, to, HandOver.title(went, ask), message, id) }
                            notice = if (went.size == cards.size) "To ${to.label} in a moment" else "To ${to.label}: ${went.size} of ${cards.size}"
                            undo = {
                                var back = false
                                JobStore.update { all -> HandOver.takeBack(all, id, before)?.also { back = true } ?: all }
                                if (!back) SaveResult.Conflict
                                else went.filterNot(::stays).asReversed().map { putBack(it) }.firstOrNull { it != SaveResult.Saved } ?: SaveResult.Saved
                            }
                        }
                        tick++
                        refresh++
                    }
                }
                /** The phone hands the file over, as Share does. calm ports can only type words into another app. */
                private fun handFile(card: InboxCard, to: Agent, ask: String, words: String?) {
                    lifecycleScope.launch {
                        val app = Agents.onPhone(this@MainActivity)[to]
                        val uri = withContext(Dispatchers.IO) { runCatching { vault.noteFile(card.file) }.getOrNull() }
                        val said = HandOver.beside(if (words == null) card else card.copy(words = words, wordless = false), ask)
                        val opened = app != null && uri != null && runCatching {
                            startActivity(
                                Intent(Intent.ACTION_SEND).setPackage(app.packageName).setType(contentResolver.getType(uri) ?: "application/octet-stream")
                                    .putExtra(Intent.EXTRA_STREAM, uri).apply { if (said.isNotEmpty()) putExtra(Intent.EXTRA_TEXT, said); clipData = android.content.ClipData.newRawUri(null, uri) }
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            )
                        }.isSuccess
                        if (!opened) {
                            undo = null
                            notice = if (uri == null) "Its file isn't in your Kula folder." else "${to.label} doesn't take this kind of file."
                        } else if (card.to in InboxCard.PLACES) { undo = null; notice = "Opened in ${to.label}" } else {
                            show(setOf(card.rel), to.label, "")
                            run("Opened in ${to.label}", { putBack(card) }) { ready(card, words)?.let { moveTo(it, to.label) } ?: SaveResult.Conflict }
                        }
                    }
                }
                private fun moveAll(cards: List<InboxCard>, to: String, into: String, name: String, labels: List<String>? = null) {
                    show(cards.mapTo(HashSet()) { it.rel }, to, into)
                    scope.launch {
                        val went = withContext(Dispatchers.IO) { cards.filter { c -> runCatching { moveTo(c, to, into, labels = labels) }.getOrNull() == SaveResult.Saved } }
                        notice = if (went.size == cards.size) "Moved ${went.size} to $name" else "Moved ${went.size}. ${cards.size - went.size} couldn't be moved."
                        undo = if (went.isEmpty()) null else ({
                            // The last one in is the first one out, so each is still where it was put.
                            went.asReversed().map { putBack(it) }.firstOrNull { it != SaveResult.Saved } ?: SaveResult.Saved
                        })
                        tick++
                        refresh++
                    }
                }
                override fun reword(card: InboxCard, words: String) {
                    // Shown at once.
                    say(card.rel, words.trim())
                    run("Changed", { now(card.rel)?.let { putRight(it, card.words) } ?: SaveResult.Conflict }) { putRight(card, words.trim()) }
                }
                override fun delete(cards: List<InboxCard>) {
                    val rels = cards.mapTo(HashSet()) { it.rel }
                    hide(rels)
                    scope.launch {
                        val all = withContext(Dispatchers.IO) { cards.map { c -> c to runCatching { vault.deleteCard(c) }.getOrElse { com.rohan.calmports.vault.Deleted(SaveResult.IoError(it.message.orEmpty())) } } }
                        val out = all.filter { it.second.result == SaveResult.Saved }
                        val one = out.singleOrNull()?.takeIf { all.size == 1 }
                        notice = when {
                            out.size < all.size -> if (all.size == 1) "Couldn't delete that." else "Deleted ${out.size}. ${all.size - out.size} couldn't be deleted."
                            one == null -> "Deleted ${out.size}"
                            one.second.taken -> "Deleted, and taken out of ${one.first.to}"
                            one.first.to == InboxCard.CALENDAR -> "Deleted here. The event is still in your calendar."
                            else -> "Deleted"
                        }
                        undo = if (out.isEmpty()) null else ({ out.asReversed().map { it.second.back() }.firstOrNull { it != SaveResult.Saved } ?: SaveResult.Saved })
                        tick++
                        refresh++
                    }
                }
                override fun deleteTodo(todo: AgendaItem) {
                    gone = gone + todo.rawTaskText
                    var out: com.rohan.calmports.vault.Deleted? = null
                    run("Deleted", { out?.back?.invoke() ?: SaveResult.Conflict }) {
                        vault.deleteTodo(todo.sourceRel, todo.rawTaskText, sources[TodoFormat.parseTaskText(todo.rawTaskText).title]).also { out = it }.result
                    }
                }
                override fun open(card: InboxCard) {
                    lifecycleScope.launch {
                        val file = if (card.url.isEmpty()) withContext(Dispatchers.IO) { runCatching { vault.noteFile(card.file) }.getOrNull() } else null
                        val intent = if (file == null) Intent(Intent.ACTION_VIEW, Uri.parse(card.url))
                        else Intent(Intent.ACTION_VIEW).setDataAndType(file, contentResolver.getType(file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        if (card.url.isEmpty() && file == null || runCatching { startActivity(intent) }.isFailure) {
                            undo = null
                            notice = if (card.url.isEmpty() && file == null) "Its file isn't in your Kula folder." else "No app can open this."
                        }
                    }
                }
                override fun read(card: InboxCard) {
                    scope.launch {
                        reader = withContext(Dispatchers.IO) { runCatching { vault.savedLinks().firstOrNull { card.rel in it.cards } }.getOrNull() }
                            ?: com.rohan.calmports.read.SavedLink(card.url, card.title, card.title, cards = listOf(card.rel))
                    }
                }
                override fun seen() { notice = ""; undo = null }
                override fun tick(todo: AgendaItem) =
                    run("Done", { vault.reopenTodo(todo.sourceRel, TodoFormat.tickedText(todo.rawTaskText), todo.rawTaskText) }) { vault.tickNow(todo.sourceRel, todo.rawTaskText) }
                override fun reopen(todo: AgendaItem) {
                    val raw = TodoFormat.untickedText(todo.rawTaskText)
                    run("Back on your list", { vault.tickAgain(todo.sourceRel, raw, todo.rawTaskText) }) { vault.reopenTodo(todo.sourceRel, todo.rawTaskText, raw) }
                }
                override fun details(todo: AgendaItem) { shownItem = todo }
                override fun keep() { keepStart = null; push(Page.Keep) }
                override fun openNote(rel: String) { keepStart = rel; push(Page.Keep) }
                override fun calendar() { pages.clear(); scope.launch { pager.scrollToPage(CALENDAR) } }
                override fun toRead() = push(Page.ToRead)
                override fun undo() { undo?.let { back -> run("Undone", null, back) } }
                override fun connect() = folder.launch(null)
            },
        )
    }

    @Composable
    private fun TemplatesPage(pop: () -> Unit) {
        var all by remember { mutableStateOf(PlanStore.templates(this)) }
        TemplatesContent(
            all,
            object : TemplatesActions {
                override fun back() = pop()
                override fun save(t: Template) { PlanStore.save(this@MainActivity, t); all = PlanStore.templates(this@MainActivity); refresh++ }
                override fun delete(t: Template) { PlanStore.delete(this@MainActivity, t.id); all = PlanStore.templates(this@MainActivity); refresh++ }
                override fun addEvent(t: Template): Boolean {
                    val tonight = LocalDate.now().atTime(21, 30).let { if (it.isBefore(LocalDateTime.now())) it.plusDays(1) else it }
                    val start = tonight.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    return CalendarApp.newEvent(this@MainActivity, t.name, startMs = start, endMs = start + 15 * 60_000L)
                }
            },
        )
    }

    @Composable
    private fun DaysPage(apps: List<PortedApp>, pop: () -> Unit) {
        val scope = rememberCoroutineScope()
        var tick by remember { mutableIntStateOf(0) }
        var on by remember { mutableStateOf(DayKeeper.on(this)) }
        var days by remember { mutableStateOf<List<Day>?>(null) }
        var from by remember { mutableStateOf<Sources?>(null) }
        val names = remember(apps) { apps.associate { it.packageName to it.label } }
        val label = { app: String -> if (app == DayLog.PRIVATE) "Private apps" else names[app] ?: app }
        LaunchedEffect(refresh, tick) {
            days = withContext(Dispatchers.IO) {
                runCatching { DayKeeper.save(applicationContext) }
                runCatching { DayKeeper.all(applicationContext) }.getOrDefault(emptyList())
            }
            from = withContext(Dispatchers.IO) { runCatching { DayKeeper.sources(applicationContext) }.getOrNull() }
            on = DayKeeper.on(this@MainActivity)
        }
        fun change(work: () -> Unit) { scope.launch { withContext(Dispatchers.IO) { runCatching(work) }; tick++ } }
        val calendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
        DaysContent(
            DaysUi(
                on, days, label = label, from = from,
                usageGranted = remember(refresh) { UsageReader.granted(this) },
                calendarGranted = remember(refresh) { CalendarReader.granted(this) },
            ),
            object : DaysActions {
                override fun back() = pop()
                override fun toggle() = change { if (DayKeeper.on(applicationContext)) DayKeeper.pause(applicationContext) else DayKeeper.start(applicationContext) }
                override fun allowUsage() { runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } }
                override fun allowCalendar() { runCatching { calendar.launch(android.Manifest.permission.READ_CALENDAR) } }
                override fun share() {
                    // The newest month, cut to what another app can be handed at once.
                    val text = DayLog.report(days.orEmpty().take(31), ZoneId.systemDefault(), label).takeLast(200_000)
                    runCatching {
                        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share your days"))
                    }
                }
                override fun delete() = change { DayKeeper.deleteAll(applicationContext) }
            },
        )
    }

    @Composable
    private fun CalendarSettingsPage(vault: Vault, pop: () -> Unit) {
        var tick by remember { mutableIntStateOf(0) }
        var hidden by remember { mutableStateOf(calendarPrefs.hidden) }
        var ui by remember { mutableStateOf(CalendarSettingsUi(granted = CalendarReader.granted(this), calendars = null)) }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
        val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) { vault.remember(uri); refresh++ }
        }
        LaunchedEffect(tick, refresh) {
            ui = withContext(Dispatchers.IO) {
                val list = CalendarList.read(applicationContext)
                val events = CalendarReader.events(applicationContext, LocalDate.now().minusDays(28), 84, ZoneId.systemDefault())
                CalendarSettingsUi(
                    granted = CalendarReader.granted(applicationContext), calendars = list ?: emptyList(), failed = list == null,
                    outlookInstalled = CalendarList.outlook(applicationContext) != null,
                    kulaConnected = vault.vaultStatus() == VaultStatus.Connected,
                    colors = events.groupBy { it.color }.toList().sortedByDescending { it.second.size }
                        .map { (color, of) -> ColorUse(color, of.map { it.title }.distinct().take(2).joinToString(", ")) },
                )
            }
        }
        CalendarSettingsContent(
            ui.copy(hidden = hidden),
            object : CalendarSettingsActions {
                override fun back() = pop()
                override fun allow() { runCatching { permission.launch(android.Manifest.permission.READ_CALENDAR) } }
                override fun connectKula() { runCatching { folder.launch(null) } }
                override fun toggle(calendar: PhoneCalendar) { calendarPrefs.show(calendar.id, !calendar.shown); tick++ }
                override fun openOutlook() { runCatching { startActivity(CalendarList.outlook(this@MainActivity)) } }
                override fun addAccount() {
                    runCatching { startActivity(Intent(Settings.ACTION_ADD_ACCOUNT).putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))) }
                }
                override fun hide(colors: Set<Int>) { calendarPrefs.hidden = colors; hidden = colors }
            },
        )
    }

    /** Inbox, Home and Calendar, side by side. */
    @Composable
    private fun Main(
        pager: PagerState,
        vault: Vault,
        now: LocalDateTime,
        data: HomeData?,
        apps: List<PortedApp>,
        calm: Set<String>,
        favorites: List<String>,
        byPackage: Map<String, PortedApp>,
        push: (Page) -> Unit,
        covered: Boolean,
    ) {
        val scope = rememberCoroutineScope()
        fun swipeTo(page: Int) { scope.launch { pager.animateScrollToPage(page) } }
        // Back goes to Home. On Home, a home app (or Calm ports over Pixel home) has nowhere further back to go.
        val isHomeApp = remember(refresh) { HomeMode.isDefault(this) || CalmService.pixelHomeActive(this) }
        BackHandler(enabled = !covered && (pager.currentPage != HOME || isHomeApp)) { if (pager.currentPage != HOME) swipeTo(HOME) }

        // Keep launchers and async state above HorizontalPager so pager recycling can never detach them.
        var weather by remember { mutableStateOf(com.rohan.calmports.home.WeatherReader.cached(this@MainActivity)) }
        var weatherGranted by remember { mutableStateOf(com.rohan.calmports.home.WeatherReader.hasPermission(this@MainActivity)) }
        var weatherForce by remember { mutableStateOf(false) }
        var weatherTick by remember { mutableIntStateOf(0) }
        var weatherLoading by remember { mutableStateOf(false) }
        val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            weatherGranted = granted
            // After it has been refused, Android stops asking, so go to where it can be switched on.
            val refusedBefore = homePrefs().getBoolean("weather_refused", false)
            if (!granted && refusedBefore && !shouldShowRequestPermissionRationale(android.Manifest.permission.ACCESS_COARSE_LOCATION)) {
                runCatching {
                    startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            }
            homePrefs().edit().putBoolean("weather_refused", !granted).apply()
            if (granted) {
                weatherForce = true
                weatherTick++
            }
        }
        LaunchedEffect(refresh) {
            weatherGranted = com.rohan.calmports.home.WeatherReader.hasPermission(this@MainActivity)
        }
        val weatherHere by lifecycle.currentStateFlow.collectAsState()
        // Looks every few minutes while Home is on screen, and lets go of a reading once it's old.
        LaunchedEffect(refresh, weatherGranted, weatherTick, weatherHere) {
            if (!weatherGranted) { weather = null; return@LaunchedEffect }
            if (!weatherHere.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
            while (true) {
            val forceNow = weatherForce
            if (forceNow) weatherForce = false
            weatherLoading = true
            val fresh = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        com.rohan.calmports.home.WeatherReader.fetchIfStale(applicationContext, force = forceNow)
                    }.getOrNull()
                }
            } finally {
                weatherLoading = false
            }
            weather = fresh
            delay(5 * 60_000L)
            }
        }

        // Memo: hold to record, tap to type, check the pieces, then Go.
        val memo = remember { MemoState() }
        /** The notes in Keep, so "add eggs to Groceries" knows which one is meant. Read again each time Memo opens. */
        var noteNames by remember { mutableStateOf<List<NoteName>?>(null) }
        suspend fun readNames() = withContext(Dispatchers.IO) {
            runCatching { vault.keepNotes().filter { !it.card.archived && !it.card.trashed && it.title.isNotEmpty() }.map { NoteName(it.rel, it.title, it.isList) } }.getOrDefault(emptyList())
        }
        LaunchedEffect(memo.open) { if (memo.open) noteNames = readNames() }
        val hold = remember { MemoHold(this@MainActivity) }
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { hold.cancel() } }
        val jobs by JobStore.jobs.collectAsState()
        val agentNotes by AgentWatch.notes.collectAsState()
        val screenAccess by CalmService.connected.collectAsState()
        val readiness = remember(refresh, screenAccess, memo.open) { JobStore.readiness(this@MainActivity) }
        val ready = readiness.filterValues { it == Readiness.Ready }.keys
        var memoStatus by remember { mutableStateOf<String?>(null) }
        /** Words just discarded, while Undo is showing. */
        var discarded by remember { mutableStateOf("") }
        /** What Undo takes back, while it is showing. */
        var undo by remember { mutableStateOf<(() -> Unit)?>(null) }
        fun say(words: String, takeBack: (() -> Unit)? = null) { memoStatus = words; discarded = ""; undo = takeBack }
        LaunchedEffect(memoStatus) {
            if (memoStatus != null) {
                delay(6_000)
                memoStatus = null
                discarded = ""
                undo = null
            }
        }
        LaunchedEffect(goHome) { hold.cancel(); memo.close() }
        // Leaving Search just as its keyboard is opening can let the keyboard arrive late and stay over Home.
        LaunchedEffect(Unit) {
            val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            val keyboard = androidx.core.view.WindowInsetsCompat.Type.ime()
            repeat(20) {
                val up = androidx.core.view.ViewCompat.getRootWindowInsets(window.decorView)?.isVisible(keyboard) == true
                // The drawer opens over Home, and its keyboard is meant to be there.
                if (up && pages.isEmpty() && pager.currentPage == HOME && !memo.open && shownItem == null) bars.hide(keyboard)
                delay(150)
            }
        }

        // Sending takes over the screen, so it only starts while you are here, a few seconds after you ask.
        val queued = jobs.filter { it.state == JobState.Queued }.map { it.id }
        val lifecycleState by lifecycle.currentStateFlow.collectAsState()
        val here = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
        LaunchedEffect(queued, here, memo.open) {
            if (queued.isEmpty() || !here || memo.open) return@LaunchedEffect
            delay(5_000)
            JobSender.start(applicationContext)
        }

        fun fixAgent(agent: Agent) { if (!openFix(agent, readiness[agent])) say("Couldn't open that.") }

        /** A memo always goes to the Inbox first, and from there to its place. One that isn't clear waits in the Inbox. */
        fun fileMemo(place: Place, text: String, unsure: Boolean, note: NoteName? = null): Filed = runCatching {
            if (note != null) {
                val line = addedTo(note, text)
                return@runCatching vault.throughInbox(text, InboxCard.KEEP, line, note.rel) { rel -> sendOn(vault, InboxCard.KEEP, line, text, rel, note.rel) }
            }
            val (to, line) = placeOf(place, text)
            // "#clinic" is a label for something kept; a to-do has its own use for it.
            if (place == Place.Kula) com.rohan.calmports.keep.LabelSense.tagged(text).let { (bare, tags) ->
                if (tags.isEmpty()) return@let
                val sense = com.rohan.calmports.keep.LabelSense(vault.keepNotes())
                return@runCatching vault.throughInbox(bare, if (unsure) "" else to, line, labels = tags.map(sense::spelled)) { rel -> sendOn(vault, to, line, bare, rel) }
            }
            if (unsure) vault.throughInbox(text, "") { SaveResult.Saved }
            else vault.throughInbox(text, to, line) { rel -> sendOn(vault, to, line, text, rel) }
        }.getOrElse { Filed(SaveResult.IoError(it.message.orEmpty()), "") }

        /** Once the words are in the Inbox they are safe, so asking to save them again would only make a second card. */
        fun saveTo(place: Place, text: String, unsure: Boolean): SaveResult =
            fileMemo(place, text, unsure).let { if (it.rel.isNotEmpty()) SaveResult.Saved else it.result }

        fun openEvent(text: String): Boolean {
            val t = MemoParser.todo(text, TodoFormat.today())
            val start = runCatching {
                LocalDate.parse(t.due).atTime(java.time.LocalTime.parse(t.at.ifEmpty { "12:00" })).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }.getOrDefault(0)
            return CalendarApp.newEvent(this, t.title, startMs = start)
        }

        /** Saves what can be saved here and queues the rest. Anything that fails is kept in the Inbox with its words. */
        fun sendOff(all: List<Part>) {
            var parts = all
            while (true) { val blank = parts.indexOfFirst { it.text.isBlank() }; if (blank < 0) break; parts = MemoParser.without(parts, blank) }
            hold.cancel()
            memo.close()
            val words = JobStore.draft(this).trim()
            JobStore.saveDraft(this, "")
            if (parts.isEmpty()) return
            LearnedWords.learn(this, *parts.map { it.text }.toTypedArray())
            val now = System.currentTimeMillis()
            val why = { a: Agent -> (readiness[a] ?: Readiness.Missing).words + "." }
            val made = JobLogic.fromParts(parts, ready, why, JobStore.newId(), now)
            val follow = parts.filter { it.chat != null }.associateBy { it.chat }
            JobStore.update { old ->
                made + old.map { j ->
                    val p = follow[j.id] ?: return@map j
                    j.copy(
                        message = MemoParser.message(p.text), follow = true,
                        state = if (j.place.agent in ready) JobState.Queued else JobState.Stuck,
                        info = if (j.place.agent in ready) "" else j.place.agent?.let(why).orEmpty(),
                    )
                }
            }
            // Sent to an agent or the calendar: the Inbox remembers that too.
            parts.filter { it.place.agent != null || it.place == Place.Calendar }.takeIf { it.isNotEmpty() }?.let { others ->
                lifecycleScope.launch(Dispatchers.IO) { others.forEach { p -> vault.throughInbox(p.text, p.place.label) { SaveResult.Saved } } }
            }
            val events = parts.filter { it.place == Place.Calendar }
            if (events.size == 1 && parts.size == 1 && openEvent(events[0].text)) return
            events.forEach { p ->
                val t = MemoParser.todo(p.text, TodoFormat.today())
                JobStore.update { listOf(AgentJob(JobStore.newId(), Place.Calendar, t.title, p.text, JobState.Yours, createdAt = now)) + it }
            }
            lifecycleScope.launch {
                var saved = 0
                var kept = 0
                val todos = ArrayList<com.rohan.calmports.home.QuickAction.Todo>()
                val cards = ArrayList<String>()
                parts.filter { it.place in setOf(Place.Todo, Place.Read, Place.Kula) }.forEach { p ->
                    val filed = withContext(Dispatchers.IO) { fileMemo(p.place, p.text, p.unsure, p.into) }
                    val r = filed.result
                    if (r == SaveResult.Saved) {
                        saved++
                        cards += filed.rel
                        if (p.place == Place.Todo) {
                            val t = MemoParser.todo(p.text, TodoFormat.today())
                            todos += t
                            if (words.isNotEmpty() && !words.equals(t.title, ignoreCase = true)) PlanStore.keepSaid(applicationContext, t.title, words)
                        }
                    } else {
                        kept++
                        // Still in the Inbox with its words. Only one that could not even get there is held here instead.
                        if (filed.rel.isEmpty()) JobStore.update { listOf(AgentJob(JobStore.newId(), p.place, MemoParser.title(p.text), p.text, JobState.Stuck, info = saveNotice(r, saved = ""), createdAt = now)) + it }
                    }
                }
                val sending = made.count { it.state == JobState.Queued } + follow.size
                val waiting = made.count { it.state == JobState.Stuck } + kept + events.size
                if (cards.size == parts.size && MemoParser.clear(parts)) {
                    val one = todos.singleOrNull()
                    val note = parts.mapNotNull { it.into }.distinct().singleOrNull()?.takeIf { todos.isEmpty() }
                    val day = one?.let { listOf(TodoFormat.dayLabel(it.due, TodoFormat.today()), it.at).filter { w -> w.isNotEmpty() }.joinToString(" ") }.orEmpty()
                    say(
                        when {
                            note != null -> "Added to ${note.name}" + if (parts.size == 1) ": " + addedTo(note, parts[0].text).let(InboxCard::spread).replace("\n", ", ").ifEmpty { parts[0].text } else ""
                            parts.size > 1 -> if (todos.size == parts.size) "${todos.size} to-dos saved" else "${parts.size} things saved"
                            else -> "To-do: ${one?.title}" + if (day.isEmpty()) "" else ", $day"
                        },
                    ) {
                        lifecycleScope.launch {
                            val back = withContext(Dispatchers.IO) { cards.map { rel -> runCatching { takeBack(vault, rel) }.getOrDefault(false) } }
                            refresh++
                            // The words are still here, so they can go somewhere else instead.
                            if (back.all { it }) memo.type(words.ifEmpty { parts.joinToString("\n") { it.text } }) else say("Couldn't take that back. It's still where it was put.")
                        }
                    }
                } else say(
                    listOfNotNull(
                        if (saved > 0) "In your Inbox: $saved" else null,
                        if (sending > 0) "sending $sending" else null,
                        if (waiting > 0) "$waiting waiting for you" else null,
                    ).joinToString(", ").replaceFirstChar { it.uppercase() },
                )
                refresh++
            }
        }

        fun review(text: String) {
            lifecycleScope.launch {
                // Said before the notes were read: wait for them, or a note you named would be missed.
                val names = noteNames ?: readNames().also { noteNames = it }
                val parts = MemoParser.parse(text, ready, TodoFormat.today(), jobs, names)
                if (parts.isEmpty()) memo.close() else if (MemoParser.clear(parts)) sendOff(parts) else memo.check(parts)
            }
        }

        // Templates: opened by an event with the same name, by saying the name, or from Memo.
        val templates = remember(refresh, goHome) { PlanStore.templates(this) }
        fun openTemplate(t: Template, spoken: String = "") {
            val at = LocalDateTime.now()
            val day = Templates.dayFor(at)
            val f = memo.kept?.takeIf { it.template == t && it.day == day } ?: run {
                val before = Templates.shown(if (t.keep == Keep.Home) PlanStore.plan(this, day)?.steps.orEmpty() else emptyList())
                val left = if (Templates.night(at)) emptyList() else PlanStore.plan(this, at.toLocalDate())?.left.orEmpty()
                Filling(
                    t, day, Templates.choices(left, data?.todos.orEmpty(), data?.undated.orEmpty(), day),
                    t.lines.map { Templates.shownFor(it, before)?.text.orEmpty() },
                    t.lines.withIndex().mapNotNull { (i, l) -> Templates.shownFor(l, before)?.let { i to Choice(it.text, it.rel, it.raw) } }.toMap(),
                )
            }
            if (spoken.isNotEmpty()) f.hear(spoken)
            memo.fill(f)
        }

        fun heard(text: String, problem: String) {
            if (text.isEmpty()) {
                memo.close()
                say(problem)
                return
            }
            val google = com.rohan.calmports.home.MemoRouter.route(text, TodoFormat.today()) as? com.rohan.calmports.home.MemoDest.Assistant
            if (google != null) {
                memo.close()
                say(if (AssistantHandoff.send(this, google.command)) google.confirmation() else "No Google app found to ask.")
                return
            }
            Templates.spoken(text, templates)?.let { (t, rest) -> return openTemplate(t, rest) }
            JobStore.saveDraft(this, text)
            review(text)
        }

        // Your day: one suggestion, one question in the evening.
        var dayCard by remember { mutableStateOf<DayCard?>(null) }
        var dayTick by remember { mutableIntStateOf(0) }
        /** The day being talked about while the phone's own listening screen is open. */
        var eveningAbout by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(data) {
            val d = data ?: return@LaunchedEffect
            withContext(Dispatchers.IO) { runCatching { DayKeeper.save(applicationContext, d.done) } }
            dayTick++
        }
        LaunchedEffect(data, templates, dayTick, now.toLocalDate(), now.hour, now.minute) {
            val d = data ?: return@LaunchedEffect
            dayCard = withContext(Dispatchers.IO) {
                runCatching {
                    val at = LocalDateTime.now()
                    val asks = d.agenda.firstOrNull { it.label == "Today" }?.items.orEmpty().any { Templates.forEvent(it, templates)?.keep == Keep.Home }
                    val plan = PlanStore.card(applicationContext, at, asks)
                    if (plan != null) plan.card else DayKeeper.card(applicationContext, d, at)
                }.getOrNull()
            }
        }
        // The plan may have been made or ticked on the laptop.
        LaunchedEffect(refresh) {
            if (withContext(Dispatchers.IO) { runCatching { PlanSync.run(applicationContext) }.getOrDefault(false) }) dayTick++
        }
        fun keepDay(work: () -> Unit) {
            lifecycleScope.launch {
                if (withContext(Dispatchers.IO) { runCatching(work) }.isFailure) say("Couldn't save that.")
                dayTick++
                if (withContext(Dispatchers.IO) { runCatching { PlanSync.run(applicationContext) }.getOrDefault(false) }) dayTick++
            }
        }

        val memoFallback = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            val day = eveningAbout
            eveningAbout = null
            if (text.isNullOrBlank()) return@rememberLauncherForActivityResult
            if (day != null) keepDay { DayKeeper.evening(applicationContext, day, text) } else heard(text, "")
        }
        val memoMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            eveningAbout = null
            say(if (granted) "Hold Memo and speak" else "Allow the microphone to record, or tap Memo to type.")
        }
        /** False if it can't listen right now, after asking for whatever is missing. */
        fun canListen(): Boolean {
            if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                runCatching { memoMic.launch(android.Manifest.permission.RECORD_AUDIO) }
                return false
            }
            if (runCatching { android.speech.SpeechRecognizer.isRecognitionAvailable(this) }.getOrDefault(false)) return true
            val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            if (runCatching { memoFallback.launch(ask) }.isFailure) say("This phone can't listen. Tap Memo to type.")
            return false
        }

        fun typedParts() = MemoParser.parse(memo.text, ready, TodoFormat.today(), jobs, noteNames.orEmpty())
        val memoActions = object : MemoActions {
            override fun typed(text: String) { if (memo.ask == null) JobStore.saveDraft(this@MainActivity, text) }
            override fun template(t: Template) = openTemplate(t)
            override fun save() {
                val f = memo.filling ?: return
                val steps = f.steps()
                LearnedWords.learn(this@MainActivity, *f.values.toTypedArray())
                hold.cancel()
                if (f.template.keep == Keep.Home) {
                    memo.close()
                    memo.kept = null
                    say(if (f.day == LocalDate.now()) "Today is set" else "Tomorrow is set")
                    keepDay {
                        val had = PlanStore.plan(applicationContext, f.day)?.steps.orEmpty()
                        PlanStore.save(applicationContext, DayPlan(f.day.toString(), Templates.refill(steps, f.template.lines, had)))
                    }
                    return
                }
                lifecycleScope.launch {
                    val results = if (f.template.keep == Keep.Note) {
                        listOf(withContext(Dispatchers.IO) { saveTo(Place.Kula, Templates.note(f.template, f.values), false) })
                    } else {
                        f.template.lines.indices.filter { f.values[it].isNotBlank() && f.source(it) == null }.map { i ->
                            val r = withContext(Dispatchers.IO) { saveTo(Place.Todo, f.values[i], false) }
                            // One that is saved is cleared, so trying again can't save it twice.
                            if (r == SaveResult.Saved) f.set(i, "")
                            r
                        }
                    }
                    val problem = results.firstOrNull { it != SaveResult.Saved }?.let { saveNotice(it, saved = "") }.orEmpty()
                    if (problem.isNotEmpty()) f.tip = problem else {
                        memo.close()
                        memo.kept = null
                        say(if (f.template.keep == Keep.Note) "Note saved" else if (steps.size == 1) "To-do saved" else "${steps.size} to-dos saved")
                    }
                    refresh++
                }
            }
            override fun discard() {
                hold.cancel()
                if (memo.stage == MemoStage.Fill) {
                    val f = memo.filling
                    memo.close()
                    memo.kept = null
                    if (f != null && !f.empty) say("Discarded") { memo.fill(f) }
                    return
                }
                val words = when {
                    memo.ask != null -> ""
                    memo.stage == MemoStage.Check -> memo.parts.map { it.text.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
                    else -> memo.text.trim()
                }
                if (memo.ask == null) JobStore.saveDraft(this@MainActivity, "")
                memo.close()
                if (words.isNotEmpty()) {
                    say("Discarded")
                    discarded = words
                }
            }
            override fun next() {
                val text = memo.text.trim()
                val ask = memo.ask
                val to = memo.to
                if (text.isEmpty()) return
                if (ask != null) {
                    memo.close()
                    ask.onSend(text)
                } else if (to != null) {
                    sendOff(listOf(Part(text, to, named = true)))
                } else {
                    Templates.spoken(text, templates)?.let { (t, rest) -> JobStore.saveDraft(this@MainActivity, ""); return openTemplate(t, rest) }
                    val parts = typedParts()
                    if (MemoParser.sure(parts, ready) || MemoParser.clear(parts)) sendOff(parts) else memo.check(parts)
                }
            }
            override fun go() = sendOff(memo.parts)
            override fun fix(agent: Agent) = fixAgent(agent)
            override fun holdStart() {
                if (!canListen()) return
                val f = memo.filling.takeIf { memo.stage == MemoStage.Fill }
                if (f != null) return hold.start { text, problem -> if (text.isEmpty()) f.tip = problem else f.hear(text) }
                hold.start { text, problem ->
                    val changed = MemoParser.switch(text, memo.parts, ready)
                    if (changed != null) memo.parts = changed
                    memo.tip = if (changed != null) "Changed." else problem.ifEmpty { "Try \u201Cgive the second one to Claude\u201D." }
                }
            }
            override fun holdEnd() = hold.release()
        }

        val dayActions = object : DayActions {
            override fun start() = keepDay {
                DayKeeper.start(applicationContext)
                DayKeeper.save(applicationContext, data?.done)
            }
            override fun noThanks() = keepDay { DayKeeper.hideOffer(applicationContext) }
            override fun open() = push(Page.Days)
            override fun answer(answer: Answer) {
                keepDay { DayKeeper.answer(applicationContext, answer) }
                if (answer == Answer.Else) memo.ask(
                    MemoAsk("What instead?", "A few words, or Discard to leave it", "Save") { text -> keepDay { DayKeeper.instead(applicationContext, text) } },
                )
            }
            override fun eveningType(date: String) = memo.ask(
                MemoAsk(if (date == LocalDate.now().toString()) "What did today go to?" else "What did yesterday go to?", "Anything counts, rest too", "Save") { text ->
                    keepDay { DayKeeper.evening(applicationContext, date, text) }
                },
            )
            override fun eveningSkip(date: String) = keepDay { DayKeeper.evening(applicationContext, date, "") }
            override fun eveningHoldStart(date: String) {
                eveningAbout = date
                if (!canListen()) return
                eveningAbout = null
                memo.stage = MemoStage.Recording
                hold.start { text, problem ->
                    memo.close()
                    if (text.isEmpty()) say(problem) else keepDay { DayKeeper.evening(applicationContext, date, text.replace('\n', ' ')) }
                }
            }
            override fun eveningHoldEnd() = hold.release()
            override fun stepSkip(step: DayCard.Now) {
                keepDay { PlanStore.mark(applicationContext, step.date, step.at, step.text, StepState.Skipped) }
                say("Skipped") { keepDay { PlanStore.mark(applicationContext, step.date, step.at, step.text, StepState.Open) } }
            }
            override fun stepDone(step: DayCard.Now) {
                lifecycleScope.launch {
                    val picked = PlanStore.plan(applicationContext, LocalDate.parse(step.date))?.steps?.firstOrNull { it.text == step.text }?.takeIf { it.rel.isNotEmpty() }
                    // A line from the laptop only has its words. It ticks a to-do when exactly one says the same.
                    val from = picked ?: (data?.todos.orEmpty() + data?.undated.orEmpty()).filter { it.title == step.text }.distinctBy { it.sourceRel to it.rawTaskText }.singleOrNull()
                        ?.let { com.rohan.calmports.plan.Step(step.label, step.text, rel = it.sourceRel, raw = it.rawTaskText) }
                    keepDay { PlanStore.mark(applicationContext, step.date, step.at, step.text, StepState.Done) }
                    if (from == null || from.rel.isEmpty()) return@launch say("Done") { keepDay { PlanStore.mark(applicationContext, step.date, step.at, step.text, StepState.Open) } }
                    val ticked = TodoFormat.tickedText(from.raw)
                    val r = withContext(Dispatchers.IO) { runCatching { vault.tickNow(from.rel, from.raw) }.getOrNull() }
                    refresh++
                    say(if (r == SaveResult.Saved) "Done, and ticked in To-do" else "Done. It wasn't found in To-do to tick") {
                        keepDay {
                            PlanStore.mark(applicationContext, step.date, step.at, step.text, StepState.Open)
                            if (r == SaveResult.Saved) check(vault.reopenTodo(from.rel, ticked, from.raw) == SaveResult.Saved)
                        }
                        refresh++
                    }
                }
            }
        }

        fun requeue(job: AgentJob, change: (AgentJob) -> AgentJob = { it }) =
            JobStore.edit(job.id) { change(it).copy(state = JobState.Queued, info = "") }
        val agentActions = object : AgentActions {
            override fun open(job: AgentJob) {
                if (AgentWatch.open(this@MainActivity, job.noteKey)) return
                val app = job.place.agent?.let { Agents.onPhone(this@MainActivity)[it] } ?: return
                packageManager.getLaunchIntentForPackage(app.packageName)?.let { runCatching { startActivity(it) } }
            }
            override fun reply(job: AgentJob) = memo.ask(
                MemoAsk("Reply to ${job.place.label}", "About ${job.title}") { text ->
                    // Some notifications can be answered without opening the app at all.
                    if (AgentWatch.canReply(job.noteKey) && AgentWatch.reply(job.noteKey, text)) {
                        JobStore.edit(job.id) { it.copy(state = JobState.Sent, message = text, anchor = text, sentAt = System.currentTimeMillis(), info = "") }
                    } else {
                        requeue(job) { it.copy(message = text, follow = true) }
                    }
                },
            )
            override fun done(job: AgentJob) = JobStore.update { JobLogic.finish(it, job.id) }
            override fun send(job: AgentJob) {
                when (job.place) {
                    Place.Calendar -> if (openEvent(job.message)) done(job) else say("No calendar app found.")
                    Place.Todo, Place.Read, Place.Kula -> lifecycleScope.launch {
                        val r = withContext(Dispatchers.IO) { saveTo(job.place, job.message, false) }
                        if (r == SaveResult.Saved) done(job) else JobStore.edit(job.id) { it.copy(info = saveNotice(r, saved = "")) }
                    }
                    // A chat that couldn't be found again starts over as a new one.
                    else -> requeue(job) { if (it.info.startsWith(Outcome.WrongChat.words)) it.copy(follow = false) else it }
                }
            }
            override fun move(job: AgentJob) {
                memo.pick = PlacePick(title = "Switch to", not = job.place.agent) { to, _ ->
                    val change = { it: AgentJob -> it.copy(place = to, follow = false, anchor = "", noteKey = "", info = "") }
                    // One that is still waiting for another job keeps waiting.
                    if (job.state == JobState.Waiting) JobStore.edit(job.id, change) else requeue(job, change)
                }
            }
            override fun passOn(job: AgentJob) {
                memo.pick = PlacePick(title = "Pass on to", not = job.place.agent) { to, _ ->
                    memo.ask(
                        MemoAsk("What should ${to.label} do?", "Say what to do, and paste ${job.place.label}'s answer here") { text ->
                            val id = JobStore.newId()
                            JobStore.update { listOf(AgentJob(id, to, MemoParser.title(text), text, JobState.Queued, createdAt = id)) + it }
                        },
                    )
                }
            }
            override fun wasSent(job: AgentJob) = JobStore.edit(job.id) { it.copy(state = JobState.Sent, info = "") }
            override fun drop(job: AgentJob) = JobStore.update { JobLogic.drop(it, job.id) }
            override fun stop() {
                AgentRunner.cancel()
                JobSender.hold("Stopped before it was sent.")
            }
            override fun fix(agent: Agent) = fixAgent(agent)
            override fun clearDone() = JobStore.update { all -> all.filter { it.state != JobState.Done } }
        }
        val listening = remember(refresh) { packageName in androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(this) }
        val agentsUi = AgentsUi(
            jobs = jobs,
            readiness = readiness,
            said = remember(jobs, agentNotes) { jobs.filter { it.noteKey.isNotEmpty() }.associate { it.id to AgentWatch.words(it.noteKey) } },
            notifications = listening,
        )

        HorizontalPager(state = pager) { page ->
            when (page) {
                INBOX -> InboxScreen(refresh, agentsUi, agentActions) { item -> openFromInbox(item, byPackage) }
                CALENDAR -> CalendarPage(vault, now, data)
                else -> {
                    val conversations by MessageInbox.list.collectAsState()
                    val inboxPrefs = remember { InboxPrefs(this@MainActivity) }
                    var toPlace by remember { mutableIntStateOf(0) }
                    LaunchedEffect(refresh, pages.size) {
                        toPlace = withContext(Dispatchers.IO) { runCatching { vault.inboxCards().count { it.to.isEmpty() } }.getOrDefault(0) }
                    }
                    val nowMs = now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    val (sorting, cleared) = remember(refresh, pager.settledPage) { inboxPrefs.sorting() to inboxPrefs.clearedCalls() }
                    val waiting = InboxLogic.waiting(
                        InboxLogic.merge(conversations, data?.calls.orEmpty(), clearedCalls = cleared), sorting, nowMs,
                    ).let { if (listening) it else 0 } + JobLogic.waitingForYou(jobs)
                    val coming = remember(data, templates, dayTick, now) {
                        val soon = Agenda.next(data?.agenda.orEmpty(), nowMs, Int.MAX_VALUE)
                        val ended = data?.agenda?.firstOrNull { it.label == "Today" }?.items.orEmpty()
                            .filter { Templates.forEvent(it, templates) != null }.map { "Today" to it }.filter { it !in soon }
                        Templates.onHome(ended + soon, templates, nowMs, PlanStore.planned(this@MainActivity, now))
                    }
                    val done = remember(refresh) { doneSteps(this@MainActivity) }
                    // The same ones the drawer shows: not those put away, or left out by the mode that is on.
                    val pinned = remember(refresh, favorites, byPackage, now.minute) {
                        val away = HiddenApps.list(this@MainActivity)
                        favorites.mapNotNull { byPackage[it] }.filter { it.packageName !in away && ModeEngine.isAppVisible(this@MainActivity, it.packageName) }
                            .take(com.rohan.calmports.home.HOME_PINS)
                    }
                    val weatherText = com.rohan.calmports.home.WeatherFormat.homeLabel(
                        weather, weatherGranted, weatherLoading, com.rohan.calmports.home.WeatherReader.problem,
                    )
                    HomeContent(
                        HomeUi(
                            now = now,
                            mode = remember(refresh, now.minute) { ModeEngine.currentMode(this@MainActivity)?.name },
                            dots = data?.dots,
                            next = coming.take(3),
                            leftToday = { shown -> coming.count { it.first == "Today" } - shown.count { it.first == "Today" } },
                            waiting = waiting,
                            toPlace = toPlace,
                            needsSetup = !done.containsAll(ESSENTIAL),
                            weather = weatherText,
                            memoStatus = if (queued.isNotEmpty()) (if (queued.size == 1) "Sending 1 job in a moment" else "Sending ${queued.size} jobs in a moment") else memoStatus,
                            memoAction = if (queued.isNotEmpty()) "Stop" else if (discarded.isNotEmpty() || undo != null) "Undo" else null,
                            day = dayCard,
                            pinned = pinned,
                        ),
                        object : HomeActions {
                            override fun clock() { runCatching { startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)) } }
                            override fun weather() {
                                if (!weatherGranted) {
                                    runCatching { locationPermission.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION) }
                                } else if (weather == null && com.rohan.calmports.home.WeatherReader.problem == com.rohan.calmports.home.WeatherProblem.LocationOff) {
                                    runCatching { startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                                    weatherForce = true
                                } else if (weather == null || !com.rohan.calmports.home.WeatherApp.open(this@MainActivity)) {
                                    weatherForce = true
                                    weatherTick++
                                }
                            }
                            override fun weatherRefresh() {
                                if (!weatherGranted) {
                                    runCatching { locationPermission.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION) }
                                } else {
                                    weatherForce = true
                                    weatherTick++
                                }
                            }
                            override fun notifications() {
                                val opened = CalmService.instance?.openNotifications() == true
                                if (!opened) swipeTo(INBOX)
                            }
                            override fun calendar() = swipeTo(CALENDAR)
                            override fun show(item: AgendaItem) { Templates.forEvent(item, templates)?.let { openTemplate(it) } ?: run { shownItem = item } }
                            override fun messagesPage() = swipeTo(INBOX)
                            override fun inbox() = push(Page.MemoInbox)
                            override fun apps() { drawerRises = true; push(Page.Apps) }
                            override fun open(app: PortedApp) = this@MainActivity.open(app)
                            override fun pinned() = push(Page.HomeApps)
                            override fun modes() = push(Page.Modes)
                            override fun setup() = push(Page.Setup)
                            override fun memo() = memo.type(JobStore.draft(this@MainActivity))
                            override fun memoAction() {
                                if (queued.isNotEmpty()) return agentActions.stop()
                                undo?.let { takeBack ->
                                    memoStatus = null
                                    undo = null
                                    return takeBack()
                                }
                                val words = discarded.ifEmpty { return }
                                memoStatus = null
                                discarded = ""
                                JobStore.saveDraft(this@MainActivity, words)
                                memo.type(words)
                            }
                            override fun memoHoldStart() {
                                eveningAbout = null
                                if (!canListen()) return
                                memo.stage = MemoStage.Recording
                                hold.start(::heard)
                            }
                            override fun memoHoldEnd() = hold.release()
                            override fun call() {
                                dial(this@MainActivity, "")
                            }
                            override fun messages() = openMessages(byPackage)
                            override fun camera() {
                                runCatching { startActivity(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }
                            }
                        },
                        dayActions,
                    )
                }
            }
        }
        MemoContent(
            memo, hold.words, hold.level, hold.active, readiness, jobs,
            nextLabel = memo.ask?.button ?: if (memo.stage != MemoStage.Typing || memo.ask != null || memo.to != null || MemoParser.sure(typedParts(), ready) || MemoParser.clear(typedParts())) "Send" else "Next",
            memoActions,
            templates = templates,
        )
    }

    @Composable
    private fun CalendarPage(vault: Vault, now: LocalDateTime, data: HomeData?) {
        val today = now.toLocalDate()
        val grid = calendarGrid
        val hour = now.hour + now.minute / 60f
        // Left alone for a while, or a new day: back to today.
        androidx.compose.runtime.DisposableEffect(Unit) {
            if (System.currentTimeMillis() - grid.leftAt > CalendarGridState.STALE_MS && grid.h > 0) grid.place(today.toEpochDay(), hour)
            onDispose {
                grid.leftAt = System.currentTimeMillis()
                saveGrid()
            }
        }
        val newDay = remember(today) { grid.shownToday != 0L && grid.shownToday != today.toEpochDay() }
        LaunchedEffect(today) { if (newDay && grid.h > 0) grid.place(today.toEpochDay(), hour) }
        val stretch by remember { androidx.compose.runtime.derivedStateOf { grid.stretch } }
        val listed = grid.mode == CalendarGridState.LIST
        LaunchedEffect(stretch, data, listed) {
            if (listed || data == null) return@LaunchedEffect
            val from = LocalDate.ofEpochDay(stretch * CalendarGridState.STRETCH - CalendarGridState.MARGIN)
            val read = withContext(Dispatchers.IO) {
                CalendarReader.read(applicationContext, from, CalendarGridState.STRETCH + 2 * CalendarGridState.MARGIN, ZoneId.systemDefault())
            }
            gridFailed = read == null
            if (read != null) gridEvents = read
        }
        var notice by remember { mutableStateOf("") }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
        val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) { vault.remember(uri); refresh++ }
        }
        CalendarContent(
            CalendarUi(
                today = today,
                groups = data?.agenda.orEmpty(),
                calendarGranted = data?.calendarGranted ?: true,
                vaultConnected = data?.vaultConnected ?: true,
                vaultLost = data?.vaultStatus == VaultStatus.PermissionLost,
                loading = data == null || !listed && gridEvents == null && !gridFailed,
                failed = if (listed) data?.calendarFailed == true else gridFailed,
                now = now,
                events = gridEvents.orEmpty(),
                todos = data?.todos.orEmpty(),
                undated = data?.undated.orEmpty(),
                hidden = remember(refresh) { calendarPrefs.hidden },
                notice = notice,
            ),
            object : CalendarActions {
                override fun open(event: AgendaItem) { shownItem = event }
                override fun newEvent(startMs: Long, endMs: Long) {
                    notice = if (CalendarApp.newEvent(this@MainActivity, startMs = startMs, endMs = endMs)) "" else "No calendar app found."
                }
                override fun openApp(day: LocalDate?) {
                    val at = day?.atTime(now.toLocalTime())?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: System.currentTimeMillis()
                    notice = if (CalendarApp.open(this@MainActivity, at)) "" else "No calendar app found."
                }
                override fun viewChanged() = saveGrid()
                override fun allowCalendar() { runCatching { permission.launch(android.Manifest.permission.READ_CALENDAR) } }
                override fun connectKula() { runCatching { folder.launch(null) } }
                override fun tick(todo: AgendaItem) = editTodo(data, todo, { vault.tickTodo(todo.sourceRel, it, todo.rawTaskText) }) { notice = it }
                override fun reschedule(todo: AgendaItem, newDue: String) =
                    editTodo(data, todo, { vault.rescheduleTodo(todo.sourceRel, it, todo.rawTaskText, newDue) }) { notice = it }
            },
            grid,
        )
    }

    private fun saveGrid() {
        calendarPrefs.mode = calendarGrid.mode
        if (calendarGrid.h > 0) calendarPrefs.hourDp = calendarGrid.h / resources.displayMetrics.density
    }

    private class TodoTarget(
        val rel: String,
        val rawTaskText: String,
        val snapshot: SafeEdit.Snapshot,
    )

    private class DiskSearchIndex(
        val entries: List<SearchEntry> = emptyList(),
        val eventsById: Map<String, AgendaItem> = emptyMap(),
        val todosById: Map<String, TodoTarget> = emptyMap(),
        val readById: Map<String, ReadEntry> = emptyMap(),
        val localDriveById: Map<String, com.rohan.calmports.home.LocalDriveFile> = emptyMap(),
        val ocrById: Map<String, com.rohan.calmports.vault.VaultOcrDoc> = emptyMap(),
        val expandedDetails: Map<String, String> = emptyMap(),
        val contactPhones: Map<String, String> = emptyMap(),
    )

    @Composable
    private fun Apps(
        pager: PagerState,
        vault: Vault,
        data: HomeData?,
        everyApp: List<PortedApp>,
        everyArchived: List<PortedApp>,
        byPackage: Map<String, PortedApp>,
        calm: Set<String>,
        favorites: List<String>,
        hidden: Set<String>,
        push: (Page) -> Unit,
        pop: () -> Unit,
    ) {
        // What the mode that is on hides is not here at all: not in the list, not on the shelf, and not found by typing its name.
        // Apps you hid yourself are only off the list, and are still found.
        val apps = remember(refresh, everyApp) { everyApp.filter { ModeEngine.isAppVisible(this, it.packageName) } }
        val archived = remember(refresh, everyArchived) { everyArchived.filter { ModeEngine.isAppVisible(this, it.packageName) } }
        val scope = rememberCoroutineScope()
        val rises = remember { drawerRises.also { drawerRises = false } }
        var query by remember { mutableStateOf("") }
        var notice by remember { mutableStateOf("") }
        var indexing by remember { mutableStateOf(true) }
        var diskIndex by remember { mutableStateOf(DiskSearchIndex()) }
        var driveResults by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
        var driveFilesById by remember { mutableStateOf<Map<String, DriveFile>>(emptyMap()) }
        var driveSearching by remember { mutableStateOf(false) }
        var driveNeedsReconnect by remember { mutableStateOf(false) }
        val driveAccounts = remember(refresh) { DriveStore.accounts(this) }
        val conversations by MessageInbox.list.collectAsState()
        val action = remember(query) { ActionParser.parse(query, TodoFormat.today()) }
        val visible = remember(apps, hidden) { apps.filter { it.packageName !in hidden } }

        fun openPagerTab(page: Int) {
            pop()
            scope.launch { pager.scrollToPage(page) }
        }

        // Expensive provider/disk reads run only when data may have changed — never on every notification tick.
        LaunchedEffect(refresh) {
            indexing = true
            val built = withContext(Dispatchers.IO) { runCatching {
                val entries = ArrayList<SearchEntry>()
                val eventsById = HashMap<String, AgendaItem>()
                val todosById = HashMap<String, TodoTarget>()
                val readById = HashMap<String, ReadEntry>()
                val localDriveById = HashMap<String, com.rohan.calmports.home.LocalDriveFile>()
                val ocrById = HashMap<String, com.rohan.calmports.vault.VaultOcrDoc>()
                val expandedDetails = HashMap<String, String>()
                val contactPhones = HashMap<String, String>()
                val today = LocalDate.now()
                val todayStr = TodoFormat.today(today)

                // Local synced Drive folders (default offline multi-drive search).
                val localFolders = runCatching { com.rohan.calmports.home.LocalDriveStore.folders(this@MainActivity) }.getOrDefault(emptyList())
                if (localFolders.isNotEmpty()) {
                    val localFiles = runCatching {
                        com.rohan.calmports.home.LocalDriveIndexer.indexAll(this@MainActivity, localFolders)
                    }.getOrDefault(emptyList())
                    for (f in localFiles) {
                        val entry = com.rohan.calmports.home.LocalDriveFormat.toSearchEntry(f, localFolders.size)
                        entries.add(entry)
                        localDriveById[entry.id] = f
                    }
                }

                // Device contacts (optional READ_CONTACTS).
                if (ContactsReader.hasPermission(this@MainActivity)) {
                    val contacts = runCatching { ContactsReader.read(this@MainActivity) }.getOrDefault(emptyList())
                    contacts.forEachIndexed { idx, c ->
                        val id = "contact:${c.id}:$idx"
                        entries.add(
                            SearchEntry(
                                id = id,
                                kind = SearchKind.Contact,
                                title = c.name,
                                detail = c.phone,
                                keywords = ContactFormat.digitsKey(c.phone),
                            ),
                        )
                        contactPhones[id] = c.phone
                    }
                }

                // Google Calendar events (past 30 days through next 180 days, read only).
                if (CalendarReader.granted(this@MainActivity)) {
                    val zone = ZoneId.systemDefault()
                    val events = runCatching {
                        CalendarReader.events(this@MainActivity, today.minusDays(30), 210, zone)
                    }.getOrDefault(emptyList())
                    events.forEachIndexed { idx, e ->
                        val start = java.time.Instant.ofEpochMilli(e.startMs).atZone(if (e.allDay) java.time.ZoneOffset.UTC else zone)
                        val day = start.toLocalDate().toString()
                        val time = if (e.allDay) "" else "%02d:%02d".format(start.hour, start.minute)
                        val dayLabel = Agenda.dayWords(day, todayStr)
                        val item = AgendaItem(
                            day = day,
                            time = time,
                            title = e.title,
                            kind = com.rohan.calmports.home.Kind.Event,
                            source = e.calendar,
                            location = e.location,
                            eventId = e.eventId,
                            startMs = e.startMs,
                            endMs = e.endMs,
                            color = e.color,
                            allDay = e.allDay,
                        )
                        val id = "cal:${e.eventId}:$idx"
                        val detail = listOf(time.ifEmpty { "All day" }, e.location, e.calendar)
                            .filter { it.isNotBlank() }.joinToString(" \u00B7 ")
                        entries.add(
                            SearchEntry(
                                id = id,
                                kind = SearchKind.Calendar,
                                title = e.title,
                                detail = detail,
                                trailing = dayLabel,
                                keywords = "${e.location} ${e.calendar} $day $dayLabel",
                            ),
                        )
                        eventsById[id] = item
                        val endTime = if (!e.allDay && e.endMs > e.startMs) {
                            val end = java.time.Instant.ofEpochMilli(e.endMs).atZone(zone)
                            "%02d:%02d".format(end.hour, end.minute)
                        } else ""
                        val timeRange = when {
                            e.allDay -> "All day"
                            endTime.isNotEmpty() && endTime != time -> "$time\u2013$endTime"
                            else -> time
                        }
                        val dateLine = if (dayLabel == day) day else "$dayLabel \u00B7 $day"
                        expandedDetails[id] = listOf(dateLine, timeRange, e.location, e.calendar)
                            .filter { it.isNotBlank() }.joinToString("\n")
                    }
                }

                // Kula vault: ALL open to-dos (including undated), captures/notes, and To read list.
                if (runCatching { vault.hasVault() }.getOrDefault(false)) {
                    val todoFiles = runCatching { vault.todoFiles() }.getOrDefault(emptyList())
                    for (file in todoFiles) {
                        val listName = file.rel.substringAfterLast('/').removeSuffix(".md")
                        TodoFormat.listTasks(file.text).filterNot { it.done }.forEachIndexed { idx, task ->
                            val parsed = TodoFormat.parseTaskText(task.text)
                            val title = Agenda.stripMeta(parsed.title)
                            if (title.isEmpty()) return@forEachIndexed
                            val atTime = Agenda.extractAtTime(task.text)
                            val id = "todo:${file.rel}:$idx"
                            val dueLabel = if (parsed.due.isNotEmpty()) Agenda.dayWords(parsed.due, todayStr) else ""
                            val detail = listOf(listName, atTime).filter { it.isNotBlank() }.joinToString(" \u00B7 ")
                            entries.add(
                                SearchEntry(
                                    id = id,
                                    kind = SearchKind.Todo,
                                    title = title,
                                    detail = detail,
                                    trailing = dueLabel,
                                    keywords = "${task.text} $dueLabel",
                                ),
                            )
                            todosById[id] = TodoTarget(file.rel, task.text, file.snapshot)
                            expandedDetails[id] = listOf(file.rel, dueLabel, atTime).filter { it.isNotBlank() }.joinToString(" \u00B7 ")
                        }
                    }

                    val captures = runCatching { vault.recentCaptures(limit = 100) }.getOrDefault(emptyList())
                    for (c in captures) {
                        val item = c.item
                        val id = "note:${c.rel}"
                        val date = com.rohan.calmports.vault.VaultLogic.localStamp(item.created).take(10)
                        val detail = listOf(item.kind, item.preview.take(70))
                            .filter { it.isNotBlank() }.joinToString(" \u00B7 ")
                        val full = listOf(
                            listOf(item.kind, item.source, com.rohan.calmports.vault.VaultLogic.localStamp(item.created)).filter { it.isNotBlank() }.joinToString(" \u00B7 "),
                            if (item.why.isNotBlank()) "Why: ${item.why}" else "",
                            item.preview,
                            item.labels.joinToString(", ") { "#$it" },
                        ).filter { it.isNotBlank() }.joinToString("\n")
                        val kw = listOf(item.why, item.preview, item.labels.joinToString(" "), c.rel, date).joinToString(" ")
                        entries.add(SearchEntry(id, SearchKind.Note, item.title.ifBlank { item.preview.take(60) }, detail, trailing = date, keywords = kw))
                        expandedDetails[id] = full
                    }

                    val reads = runCatching { vault.readList() }.getOrDefault(emptyList())
                    reads.forEachIndexed { idx, e ->
                        val id = "read:$idx:${e.raw.hashCode()}"
                        val host = if (e.url.isNotEmpty()) runCatching { Uri.parse(e.url).host?.removePrefix("www.") }.getOrNull().orEmpty() else ""
                        val detail = listOf(
                            if (e.file.isNotEmpty()) "File" else host,
                            e.added,
                        ).filter { it.isNotBlank() }.joinToString(" \u00B7 ")
                        entries.add(SearchEntry(id, SearchKind.ToRead, e.title, detail, trailing = if (e.done) "Done" else "", keywords = "${e.url} ${e.file}"))
                        readById[id] = e
                        if (e.url.isEmpty() && e.file.isEmpty()) {
                            val status = if (e.done) "Done" else "Unread"
                            val meta = listOf(
                                if (e.added.isNotBlank()) "Added ${e.added}" else "",
                                status,
                            ).filter { it.isNotBlank() }.joinToString(" \u00B7 ")
                            expandedDetails[id] = listOf(e.title, meta).filter { it.isNotBlank() }.joinToString("\n")
                        }
                    }
                    val ocrDocs = runCatching { vault.ocrDocuments(limit = 200) }.getOrDefault(emptyList())
                    for (doc in ocrDocs) {
                        val id = "ocr:${doc.rel}"
                        val folder = doc.rel.substringBeforeLast('/', "")
                        val detail = listOf(folder, doc.body.replace(Regex("\\s+"), " ").take(80))
                            .filter { it.isNotBlank() }.joinToString(" \u00B7 ")
                        entries.add(
                            SearchEntry(
                                id = id,
                                kind = SearchKind.VaultOcr,
                                title = doc.title,
                                detail = detail,
                                trailing = if (doc.sourceRel.isNotEmpty()) doc.sourceRel.substringAfterLast('.', "").uppercase() else "",
                                keywords = "${doc.rel} ${doc.body}",
                            ),
                        )
                        ocrById[id] = doc
                        expandedDetails[id] = listOf(doc.rel, doc.body.take(500)).filter { it.isNotBlank() }.joinToString("\n")
                    }
                }

                DiskSearchIndex(entries, eventsById, todosById, readById, localDriveById, ocrById, expandedDetails, contactPhones)
            }.getOrNull() }
            // If something odd got in the way, keep what search already knew.
            if (built != null) diskIndex = built
            indexing = false
        }

        // In-memory sources combine instantaneously with zero disk IO and zero flicker.
        val pagesById = remember(refresh) {
            linkedMapOf<String, () -> Unit>(
                "page:inbox" to { openPagerTab(INBOX) },
                "page:calendar" to { openPagerTab(CALENDAR) },
                "page:to-read" to { push(Page.ToRead) },
                "page:kula-inbox" to { push(Page.MemoInbox) },
                "page:keep" to { keepStart = null; push(Page.Keep) },
                "page:sync" to { push(Page.Sync) },
                "page:modes" to { push(Page.Modes) },
                "page:settings" to { push(Page.Settings) },
                "page:setup" to { push(Page.Setup) },
                "page:gestures" to { push(Page.Gestures) },
                "page:app-settings" to { push(Page.AppSettings) },
                "page:home-apps" to { push(Page.HomeApps) },
                "page:connections" to { push(Page.Connections) },
                "page:calendar-settings" to { push(Page.CalendarSettings) },
                "page:drive-accounts" to { push(Page.DriveAccounts) },
                "do:lens" to { WebSearch.lens(this@MainActivity) },
                "do:timer" to { runCatching { startActivity(Intent(AlarmClock.ACTION_SHOW_TIMERS)) } },
                "do:event" to { CalendarApp.newEvent(this@MainActivity) },
            )
        }
        val shortcutEntries = remember {
            listOf(
                SearchEntry("page:inbox", SearchKind.Shortcut, "Messages", "Texts, emails, missed calls"),
                SearchEntry("page:calendar", SearchKind.Shortcut, "Calendar", "Events and Kula to-dos"),
                SearchEntry("page:calendar-settings", SearchKind.Shortcut, "Calendar settings", "Google, Outlook and Kula, and what shows"),
                SearchEntry("page:to-read", SearchKind.Shortcut, "To read", "Saved links, notes, and files"),
                SearchEntry("page:kula-inbox", SearchKind.Shortcut, "Inbox", "Everything Memo took in, and where it went"),
                SearchEntry("page:keep", SearchKind.Shortcut, "Keep", "Your notes and lists"),
                SearchEntry("page:sync", SearchKind.Shortcut, "Sync with laptop", "Inbox, To-do, Keep, To read"),
                SearchEntry("page:modes", SearchKind.Shortcut, "Modes", "Study, Wind-down, blocked apps, pauses, gray screen"),
                SearchEntry("page:settings", SearchKind.Shortcut, "Settings", "Setup, search, calm apps"),
                SearchEntry("page:setup", SearchKind.Shortcut, "Setup", "Permissions and home screen"),
                SearchEntry("page:gestures", SearchKind.Shortcut, "Swipes and search", "Pixel gestures, swipe up, Google search"),
                SearchEntry("page:app-settings", SearchKind.Shortcut, "App settings", "Calm apps, hidden apps, Inbox apps, pinned apps"),
                SearchEntry("page:home-apps", SearchKind.Shortcut, "Pinned apps", "Top of app drawer"),
                SearchEntry("page:connections", SearchKind.Shortcut, "Connections", "Kula, Google Drive, AI apps"),
                SearchEntry("page:drive-accounts", SearchKind.Shortcut, "Google Drives", "Local sync folders and optional OAuth"),
                SearchEntry("do:lens", SearchKind.Shortcut, "Google Lens", "Search with the camera"),
                SearchEntry("do:timer", SearchKind.Shortcut, "Timer", "Opens your clock app"),
                SearchEntry("do:event", SearchKind.Shortcut, "New event", "Add to your calendar"),
            )
        }
        val systemEntries = remember { SystemSettingsSearch.entries() }
        val appEntries = remember(apps, archived) {
            (apps + archived).map { SearchEntry("app:${it.packageName}", SearchKind.App, it.label, keywords = it.packageName) }
        }
        val inboxData = remember(conversations, data?.calls, refresh) {
            val inboxPrefs = InboxPrefs(this@MainActivity)
            val merged = InboxLogic.merge(conversations, data?.calls.orEmpty(), clearedCalls = inboxPrefs.clearedCalls())
                // Tapping one opens its app, so it goes with the app.
                .filter { ModeEngine.isAppVisible(this@MainActivity, it.packageName) }
            val map = HashMap<String, InboxItem>(merged.size)
            val entries = merged.map { item ->
                val id = "inbox:${item.key}"
                val appLabel = byPackage[item.packageName]?.label.orEmpty()
                val snippet = item.lines.lastOrNull().orEmpty().take(90)
                val detail = listOf(appLabel, snippet).filter { it.isNotBlank() }.joinToString(" \u00B7 ")
                val trailing = if (item.count > 1) "${item.count}" else ""
                val kw = (item.lines + item.links + item.number).joinToString(" ")
                map[id] = item
                SearchEntry(id, SearchKind.Inbox, item.who, detail, trailing = trailing, keywords = kw)
            }
            entries to map
        }

        val allEntries = remember(appEntries, diskIndex.entries, inboxData.first, shortcutEntries, systemEntries) {
            appEntries + diskIndex.entries + inboxData.first + shortcutEntries + systemEntries
        }
        // What you pick often, lately or at this hour comes first, and so does what is on now or today.
        var memory by remember { mutableStateOf(SearchMemoryStore.load(this)) }
        fun learn(key: String, label: String) {
            memory = SearchMemory.record(memory, key, label, query, System.currentTimeMillis(), LocalTime.now().hour)
            SearchMemoryStore.save(this@MainActivity, memory)
        }
        val rawLocalResults = remember(query, allEntries, memory) {
            val nowMs = System.currentTimeMillis()
            val hour = LocalTime.now().hour
            val picked = memory.associateBy { it.key }
            UniversalSearch.search(query, allEntries, boost = { e ->
                val learned = picked[SearchMemory.keyOf(e)]?.let { SearchMemory.boost(it, query, nowMs, hour) } ?: 0
                learned + Suggest.nowBoost(e, diskIndex.eventsById[e.id]?.takeIf { !it.allDay }, nowMs)
            })
        }
        val personQuery = remember(query) { Suggest.person(query) }
        val people = remember(personQuery, diskIndex.entries, memory) {
            if (personQuery == null) emptyList()
            else {
                val picked = memory.associateBy { it.key }
                UniversalSearch.search(
                    personQuery.name, diskIndex.entries.filter { it.kind == SearchKind.Contact }, maxPerKind = 3,
                    boost = { e -> picked[SearchMemory.keyOf(e)]?.let { SearchMemory.boost(it, "", System.currentTimeMillis(), LocalTime.now().hour) } ?: 0 },
                ).filter { it.score >= Suggest.STRONG }
            }
        }
        val localResults = remember(query, rawLocalResults, diskIndex.ocrById) {
            if (query.isBlank()) rawLocalResults
            else rawLocalResults.map { hit ->
                val doc = if (hit.entry.kind == SearchKind.VaultOcr) diskIndex.ocrById[hit.entry.id] else null
                if (doc != null) {
                    val snip = com.rohan.calmports.home.VaultOcr.snippet(doc.body, query)
                    if (snip.isNotBlank()) hit.copy(entry = hit.entry.copy(detail = snip)) else hit
                } else hit
            }
        }
        val expandedDetails = remember(query, rawLocalResults, diskIndex.ocrById, diskIndex.expandedDetails) {
            if (rawLocalResults.none { it.entry.kind == SearchKind.VaultOcr }) {
                diskIndex.expandedDetails
            } else {
                val copy = HashMap(diskIndex.expandedDetails)
                rawLocalResults.forEach { hit ->
                    if (hit.entry.kind == SearchKind.VaultOcr) {
                        val doc = diskIndex.ocrById[hit.entry.id] ?: return@forEach
                        val snip = com.rohan.calmports.home.VaultOcr.snippet(doc.body, query, radius = 160)
                        copy[hit.entry.id] = listOf(doc.rel, snip).filter { it.isNotBlank() }.joinToString("\n")
                    }
                }
                copy
            }
        }
        val calcResult = remember(query, action) { if (action == null) QuickCalc.evaluate(query) else null }
        val openUrl = remember(query, action) { if (action == null) SmartQuery.openUrl(query) else null }
        val phoneNumber = remember(query, action) { if (action == null) SmartQuery.phoneNumber(query) else null }

        // Optional multi-account Google Drive OAuth search (debounced 350ms in the background).
        LaunchedEffect(query, driveAccounts, action, calcResult) {
            val trimmed = query.trim()
            if (driveAccounts.isEmpty() || trimmed.length < 2 || action != null || calcResult != null) {
                driveResults = emptyList()
                driveFilesById = emptyMap()
                driveSearching = false
                driveNeedsReconnect = false
                return@LaunchedEffect
            }
            driveSearching = true
            delay(350)
            val batch = withContext(Dispatchers.IO) {
                DriveClient.searchAll(applicationContext, driveAccounts, trimmed)
            }
            val fileMap = HashMap<String, DriveFile>(batch.files.size)
            driveResults = batch.files.map { file ->
                val entry = DriveFormat.toSearchEntry(file, driveAccounts.size)
                fileMap[entry.id] = file
                SearchResult(entry, 50)
            }
            driveFilesById = fileMap
            driveNeedsReconnect = batch.reconnectEmails.isNotEmpty()
            driveSearching = false
        }

        // Google's suggestions. The last ones that still fit stay up until new ones come, so nothing flickers.
        val googleOn = remember(refresh) { SearchMemoryStore.googleOn(this) }
        val askGoogle = googleOn && action == null && calcResult == null && openUrl == null && phoneNumber == null &&
            people.isEmpty() && Suggest.mayAskGoogle(query)
        var google by remember { mutableStateOf<List<String>>(emptyList()) }
        val googleSeen = remember { HashMap<String, List<String>>() }
        LaunchedEffect(query.trim(), askGoogle) {
            val q = query.trim()
            if (!askGoogle) { google = emptyList(); return@LaunchedEffect }
            googleSeen[q]?.let { google = it; return@LaunchedEffect }
            google = google.filter { it.startsWith(q, ignoreCase = true) }
            delay(150)
            val got = withContext(Dispatchers.IO) { GoogleSuggest.fetch(q) } ?: return@LaunchedEffect
            googleSeen[q] = got
            google = got
        }
        val past = remember(query, memory) {
            if (action != null) emptyList()
            else SearchMemory.webMatches(memory, query, System.currentTimeMillis(), LocalTime.now().hour)
        }
        val suggestions = remember(query, past, google, localResults) {
            val yours = localResults.any { it.entry.kind != SearchKind.App && it.score >= Suggest.STRONG }
            Suggest.rows(
                query, past, google,
                skip = localResults.filter { it.entry.kind == SearchKind.App }.mapTo(HashSet()) { it.entry.title },
                max = if (yours) Suggest.FEW_ROWS else Suggest.MAX_ROWS,
            )
        }
        val finish = LocalFinish.current
        val ghost = remember(query, localResults, past, google, driveResults, people, finish) {
            Suggest.ghost(
                query,
                localResults.filter { it.entry.kind == SearchKind.App }.map { it.entry.title } +
                    past.map { it.label } +
                    localResults.filter { it.entry.kind != SearchKind.App }.map { it.entry.title } +
                    driveResults.map { it.entry.title },
                people.map { it.entry.title },
            // Then how you usually put it, and Google's guess last.
            ).ifEmpty { if (people.isEmpty()) finish(Suggest.body(query)) else "" }.ifEmpty { Suggest.ghost(query, google) }
        }

        // Plain words that read like a to-do, a note or a link. Someone to call or text by that name comes first.
        val guess = remember(query, people) { if (people.isEmpty()) ActionParser.guess(query, TodoFormat.today()) else null }
        val offer = when (guess) {
            is QuickAction.Todo -> guess.describe(TodoFormat.today())
            is QuickAction.Note -> guess.describe()
            is QuickAction.Read -> guess.describe()
            else -> null
        }

        fun carryOut(a: QuickAction) {
            when (a) {
                is QuickAction.Todo -> LearnedWords.learn(this, a.title)
                is QuickAction.Note -> LearnedWords.learn(this, a.text)
                is QuickAction.Assistant -> LearnedWords.learn(this, a.command)
                is QuickAction.Read -> Unit
            }
            if (a is QuickAction.Assistant) {
                notice = if (AssistantHandoff.send(this@MainActivity, a.command)) "" else "No Google app found to ask."
                query = ""
                return
            }
            lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        when (a) {
                            is QuickAction.Todo -> vault.addTodoLineResult(a.line())
                            is QuickAction.Note -> vault.addCaptureResult(a.text)
                            is QuickAction.Read -> vault.addToReadResult(a.text)
                            is QuickAction.Assistant -> SaveResult.IoError()
                        }
                    }.getOrElse { SaveResult.IoError(it.message.orEmpty()) }
                }
                if (result == SaveResult.Saved) query = ""
                notice = saveNotice(result, saved = "Saved to Kula")
                refresh++
            }
        }

        val command = when (action) {
            is QuickAction.Todo -> action.describe(TodoFormat.today())
            is QuickAction.Note -> action.describe()
            is QuickAction.Read -> action.describe()
            is QuickAction.Assistant -> action.describe()
            null -> null
        }
        AppsContent(
            AppsUi(
                apps = visible,
                searchable = apps + archived,
                archived = archived,
                restoring = restoring,
                offer = offer,
                calm = calm,
                favorites = favorites,
                hidden = hidden,
                query = query,
                command = command,
                notice = notice.ifEmpty { archiveNotice },
                localResults = localResults,
                indexing = indexing,
                calcResult = calcResult,
                openUrl = openUrl,
                phoneNumber = phoneNumber,
                expandedDetails = expandedDetails,
                contactPhones = diskIndex.contactPhones,
                driveResults = driveResults,
                driveSearching = driveSearching,
                driveNeedsReconnect = driveNeedsReconnect,
                ghost = ghost,
                suggestions = suggestions,
                people = people,
                personVerb = personQuery?.verb,
            ),
            object : AppsActions {
                override fun back() = pop()
                override fun query(text: String) { query = text; notice = ""; archiveNotice = "" }
                override fun open(app: PortedApp) {
                    if (query.isNotBlank()) learn("app:${app.packageName}", app.label)
                    if (archived.any { it.packageName == app.packageName }) restore(app) else this@MainActivity.open(app)
                }
                override fun removal(app: PortedApp) = AppArchive.removal(this@MainActivity, app.packageName)
                override fun remove(app: PortedApp, how: Removal) {
                    archiveNotice = when {
                        AppArchive.remove(this@MainActivity, app, how) -> ""
                        how == Removal.Archive -> "${app.label} could not be archived. Hold it and choose Delete."
                        else -> "${app.label} cannot be removed."
                    }
                }
                override fun forgetApp(app: PortedApp) {
                    AppArchive.forget(this@MainActivity, app)
                    refresh++
                }
                override fun searchFor(text: String) {
                    learn(SearchMemory.webKey(text), text)
                    if (!WebSearch.openInGoogleApp(this@MainActivity, text)) notice = "No Google app or browser found."
                }
                override fun forget(text: String) {
                    memory = SearchMemory.forget(memory, SearchMemory.webKey(text))
                    SearchMemoryStore.save(this@MainActivity, memory)
                }
                override fun person(result: SearchResult) {
                    learn(SearchMemory.keyOf(result.entry), result.entry.title)
                    val phone = diskIndex.contactPhones[result.entry.id] ?: result.entry.detail
                    if (personQuery?.verb == PersonQuery.Verb.Message) messageNumber(phone) else callNumber(phone)
                }
                override fun settings() = push(Page.Settings)
                override fun driveAccounts() = push(Page.DriveAccounts)
                override fun copyCalc(value: String) {
                    val cm = getSystemService(android.content.ClipboardManager::class.java)
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Calculation", value))
                    notice = "Copied $value"
                }
                override fun openUrl(url: String) {
                    if (runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.isFailure) {
                        notice = "No app could open that link."
                    }
                }
                override fun callNumber(number: String) {
                    dial(this@MainActivity, number)
                }
                override fun messageNumber(number: String) {
                    if (runCatching {
                            startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")))
                        }.isFailure
                    ) {
                        notice = "No messaging app found."
                    }
                }
                override fun web() {
                    // Always search through the Google app (not Chrome).
                    if (query.isNotBlank()) searchFor(query.trim())
                }
                override fun drive() {
                    if (!WebSearch.openGoogleDrive(this@MainActivity, query.trim())) {
                        notice = "Google Drive was not found."
                    }
                }
                override fun tickTodo(result: SearchResult) {
                    val target = diskIndex.todosById[result.entry.id] ?: return
                    lifecycleScope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching { vault.tickTodo(target.rel, target.snapshot, target.rawTaskText) }
                                .getOrElse { SaveResult.IoError(it.message.orEmpty()) }
                        }
                        notice = saveNotice(res, saved = "Marked done")
                        refresh++
                    }
                }
                override fun openResult(result: SearchResult) {
                    val entry = result.entry
                    learn(SearchMemory.keyOf(entry), entry.title)
                    when (entry.kind) {
                        SearchKind.Contact -> {
                            val phone = diskIndex.contactPhones[entry.id] ?: entry.detail
                            if (phone.isNotBlank()) dial(this@MainActivity, phone)
                        }
                        SearchKind.Calendar -> {
                            val event = diskIndex.eventsById[entry.id] ?: return
                            shownItem = event
                        }
                        SearchKind.Todo -> openPagerTab(CALENDAR)
                        SearchKind.Note -> push(Page.MemoInbox)
                        SearchKind.VaultOcr -> {
                            val doc = diskIndex.ocrById[entry.id] ?: return
                            val targetRel = doc.sourceRel.ifEmpty { doc.rel }
                            lifecycleScope.launch {
                                val uri = withContext(Dispatchers.IO) { runCatching { vault.fileUri(targetRel) }.getOrNull() }
                                if (uri != null) {
                                    val mime = runCatching { contentResolver.getType(uri) }.getOrNull() ?: "text/plain"
                                    val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    if (runCatching { startActivity(view) }.isFailure) {
                                        notice = "No app could open that file."
                                    }
                                } else {
                                    notice = "Could not locate that file in Kula."
                                }
                            }
                        }
                        SearchKind.Drive -> {
                            val oauthFile = driveFilesById[entry.id]
                            val localFile = diskIndex.localDriveById[entry.id]
                            val opened = when {
                                oauthFile != null -> DriveClient.openFile(this@MainActivity, oauthFile)
                                localFile != null -> com.rohan.calmports.home.LocalDriveIndexer.openFile(this@MainActivity, localFile)
                                else -> false
                            }
                            if (!opened) notice = "Could not open that file."
                        }
                        SearchKind.ToRead -> {
                            val r = diskIndex.readById[entry.id]
                            if (r != null && r.url.isNotEmpty()) {
                                if (runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.url))) }.isFailure) push(Page.ToRead)
                            } else if (r != null && r.file.isNotEmpty()) {
                                lifecycleScope.launch {
                                    val uri = withContext(Dispatchers.IO) { runCatching { vault.fileUri(r.file) }.getOrNull() }
                                    if (uri != null) {
                                        val mime = runCatching { contentResolver.getType(uri) }.getOrNull()
                                        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        if (runCatching { startActivity(view) }.isFailure) push(Page.ToRead)
                                    } else {
                                        push(Page.ToRead)
                                    }
                                }
                            } else {
                                push(Page.ToRead)
                            }
                        }
                        SearchKind.Inbox -> inboxData.second[entry.id]?.let { openFromInbox(it, byPackage) }
                        SearchKind.Shortcut -> pagesById[entry.id]?.invoke()
                        SearchKind.SystemSetting -> {
                            if (!SystemSettingsSearch.open(this@MainActivity, entry.id)) notice = "Could not open that setting."
                        }
                        SearchKind.App -> Unit
                    }
                }
                override fun toggleHome(app: PortedApp) {
                    Favorites.save(this@MainActivity, Favorites.toggle(favorites, app.packageName))
                    refresh++
                }
                override fun toggleHidden(app: PortedApp) {
                    HiddenApps.save(this@MainActivity, HiddenApps.toggle(hidden, app.packageName))
                    refresh++
                }
                override fun runCommand() { action?.let { carryOut(it) } }
                override fun takeOffer() { guess?.let { carryOut(it) } }
            },
            rises = rises,
        )
    }

    private fun saveNotice(result: SaveResult, saved: String): String = when (result) {
        SaveResult.Saved -> saved
        SaveResult.NoVault -> "Choose your Kula folder in Setup."
        SaveResult.PermissionLost -> "Kula folder permission was lost. Choose it again in Setup."
        SaveResult.Conflict -> "That note changed in Kula. Reloaded; try again."
        is SaveResult.IoError -> "Could not save to Kula." + if (result.message.isNotBlank()) " (${result.message})" else ""
    }

    private fun openFromInbox(item: InboxItem, byPackage: Map<String, PortedApp>) {
        if (item.kind == SourceKind.Call) {
            dial(this, item.number)
            return
        }
        val app = byPackage[item.packageName] ?: return
        open(app, openAt = item.sbnKeys.takeIf { it.isNotEmpty() }?.let { keys -> { MessageListener.open(keys) } })
    }

    /** Opens the default messages app, or whichever one the phone offers. */

    /** Opens an app, after the current mode has had its say. */
    private fun open(app: PortedApp, openAt: (() -> Boolean)? = null) {
        if (!showStop(app, openAt)) launch(app, openAt)
    }

    /** Shows the pause screen if the current mode blocks or delays [app]. False if it may just open. */
    private fun showStop(app: PortedApp, openAt: (() -> Boolean)?): Boolean {
        gate = when (val d = ModeEngine.decide(this, app.packageName)) {
            is OpenDecision.Open -> return false
            is OpenDecision.Wait -> Gate(app, d.seconds, d.note, true, openAt)
            is OpenDecision.Block -> Gate(app, 0, d.note, false, openAt)
        }
        return true
    }

    private fun appLabel(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    /** Apps marked calm open calmly (once Accessibility is on); everything else opens normally. */
    private fun launch(app: PortedApp, openAt: (() -> Boolean)?) {
        val service = CalmService.instance
        val calm = app.packageName in PortedApps.chosenPackages(this) && !Safety.blocked(app.packageName)
        when {
            !calm -> openNormally(app, openAt)
            service != null -> service.startSession(app, openAt)
            else -> calmOff = CalmOff(app, openAt)
        }
    }

    private fun openMessages(byPackage: Map<String, PortedApp>) {
        val app = runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(this) }.getOrNull()?.let { byPackage[it] }
        if (app != null) return open(app)
        runCatching { startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING)) }
            .onFailure { android.widget.Toast.makeText(this, "No messages app found.", android.widget.Toast.LENGTH_SHORT).show() }
    }

    private fun openNormally(app: PortedApp, openAt: (() -> Boolean)?) {
        if (runCatching { openAt?.invoke() }.getOrDefault(false) != true) {
            runCatching {
                packageManager.getLaunchIntentForPackage(app.packageName)?.let { startActivity(it) }
            }
        }
    }
}
