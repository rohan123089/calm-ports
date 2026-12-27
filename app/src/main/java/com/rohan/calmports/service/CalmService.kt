package com.rohan.calmports.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.rohan.calmports.HomeMode
import com.rohan.calmports.MainActivity
import com.rohan.calmports.agents.AgentRunner
import com.rohan.calmports.home.QuickAction
import com.rohan.calmports.home.SearchWidgetHost
import com.rohan.calmports.modes.ModeEngine
import com.rohan.calmports.modes.OpenDecision
import com.rohan.calmports.ports.PortedApp
import com.rohan.calmports.vault.SaveResult
import com.rohan.calmports.vault.Vault
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Idle (no calm app open) it asks for no events at all, unless a mode blocks, delays or caps apps. Then
 * it is told which app came to the front (the package name only) and stops it with the pause screen,
 * wherever it was opened from. [startSession] turns events on for as long
 * as a calm app is in front; [Session] turns them off again when it ends.
 */
class CalmService : AccessibilityService() {
    private var session: Session? = null
    private var handingOff = false
    private var agentRun = false

    override fun onServiceConnected() {
        instance = this
        _connected.value = true
        listen(false)
        main.post(modeTick)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun disconnect() {
        main.removeCallbacks(modeTick)
        cancelPendingHome()
        AgentRunner.cancel()
        session?.end()
        session = null
        if (instance === this) instance = null
        _connected.value = false
    }

    fun startSession(
        app: PortedApp,
        openAt: (() -> Boolean)? = null,
        alreadyLaunched: Boolean = false,
        searchMode: Boolean = false,
        allowHomeAsTarget: Boolean = false,
        initialQuery: String = "",
    ) {
        cancelPendingHome()
        AgentRunner.cancel()
        val previous = session
        handingOff = previous != null
        previous?.end()
        handingOff = false
        val s = Session(
            service = this,
            app = app,
            openAt = openAt,
            alreadyLaunched = alreadyLaunched,
            searchMode = searchMode,
            allowHomeAsTarget = allowHomeAsTarget,
            initialQuery = initialQuery,
            onHandoff = ::handoffTo,
            onRunLocalCommand = ::runLocalCommand,
            onEnded = { ended ->
                if (session === ended) {
                    session = null
                    _session.value = null
                    if (ended.searchMode && !handingOff) {
                        val now = System.currentTimeMillis()
                        searchQuietUntil = now + SEARCH_QUIET_MS
                        homeQuietUntil = maxOf(homeQuietUntil, now + HOME_QUIET_MS)
                    }
                    listen(false)
                    // If leaving a calm app landed on Pixel Launcher home, the event that brought it up
                    // was consumed by the session; schedule a re-check so Calm ports comes back over it.
                    if (!handingOff && pixelHomeActive(this)) scheduleHomeRedirect()
                }
            },
        )
        session = s
        _session.value = app.packageName
        listen(true)
        s.start()
    }

    /** Launch Calm ports' black-and-white overlay backed by the real Google Search widget engine. */
    fun startSearchSession(query: String = "") {
        val searchApp = PortedApp(
            id = SessionPolicy.GOOGLE_SEARCH_PACKAGE,
            label = "Google Search",
            packageName = SessionPolicy.GOOGLE_SEARCH_PACKAGE,
        )
        startSession(
            app = searchApp,
            openAt = { SearchWidgetHost.triggerSearch(this, query) },
            searchMode = true,
            initialQuery = query,
        )
    }

    /** Overlay Calm ports' search UI directly on the already-open Pixel Launcher swipe-up drawer. */
    fun startPixelDrawerSession() {
        val drawerApp = PortedApp(
            id = LAUNCHER,
            label = "Pixel Search",
            packageName = LAUNCHER,
        )
        startSession(
            app = drawerApp,
            alreadyLaunched = true,
            searchMode = true,
            allowHomeAsTarget = true,
        )
    }

    private fun handoffTo(targetPackage: String) {
        if (targetPackage == SessionPolicy.GOOGLE_SEARCH_PACKAGE) {
            val carriedQuery = session?.searchQuery?.value.orEmpty()
            val searchApp = PortedApp(targetPackage, "Google Search", targetPackage)
            startSession(
                app = searchApp,
                alreadyLaunched = true,
                searchMode = true,
                initialQuery = carriedQuery,
            )
            return
        }
        val label = runCatching {
            val info = packageManager.getApplicationInfo(targetPackage, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(targetPackage)
        startSession(
            app = PortedApp(targetPackage, label, targetPackage),
            alreadyLaunched = true,
        )
    }

    private fun runLocalCommand(action: QuickAction): String {
        val vault = Vault(applicationContext)
        val result = runCatching {
            when (action) {
                is QuickAction.Todo -> vault.addTodoLineResult(action.line())
                is QuickAction.Note -> vault.addCaptureResult(action.text)
                is QuickAction.Read -> vault.addToReadResult(action.text)
                is QuickAction.Assistant -> SaveResult.IoError()
            }
        }.getOrElse { SaveResult.IoError(it.message.orEmpty()) }
        return when (result) {
            SaveResult.Saved -> "Saved to Kula"
            SaveResult.NoVault -> "Choose your Kula folder in Setup."
            SaveResult.PermissionLost -> "Kula folder permission was lost."
            SaveResult.Conflict -> "That note changed in Kula. Try again."
            is SaveResult.IoError -> "Could not save to Kula."
        }
    }

    fun openSettings() {
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_SETTINGS, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
    }

    fun endSession() {
        session?.end()
    }

    /** Pulls down Android's system notification shade (e.g. swipe down on Home). */
    fun openNotifications(): Boolean =
        runCatching { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) }.getOrDefault(false)

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val s = session
        if (s != null) {
            front = null
            s.onEvent(event)
        } else if (agentRun) {
            Unit   // events are only on so the screen we read stays current
        } else {
            if (stopIfNotAllowed(event)) return
            if (swipeEnabled(this) || pixelHomeActive(this)) detectPixelLauncher(event)
        }
    }

    // ---- Modes: stop an app however it was opened (another launcher, a notification, Recents) ----

    private var front: String? = null
    private val keyboards by lazy {
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.enabledInputMethodList.orEmpty().map { it.packageName }.toSet()
    }

    private var gray: Boolean? = null

    /** A mode can start or end while you are in another app, so the gray screen is checked each minute the phone is awake. */
    private val modeTick = object : Runnable {
        override fun run() {
            main.removeCallbacks(this)
            val now = ModeEngine.currentMode(this@CalmService)?.grayscale == true
            if (now != gray) {
                gray = now
                ModeEngine.applyGrayscale(this@CalmService)
            }
            main.postDelayed(this, MODE_TICK_MS)
        }
    }

    /** True if the app that just came to the front was stopped. */
    private fun stopIfNotAllowed(event: AccessibilityEvent): Boolean {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return false
        val pkg = event.packageName?.toString() ?: return false
        // The shade, keyboards and system sheets sit on top of an app; you have not left it.
        if (SessionPolicy.isTransientSystemPackage(pkg) || pkg in keyboards) return false
        if (pkg == front) return false
        front = pkg
        if (!ModeEngine.stopsApps(this)) return false
        if (ModeEngine.pass.cameToFront(pkg, System.currentTimeMillis())) return false
        if (pkg == packageName || ModeEngine.decide(this, pkg) is OpenDecision.Open) return false
        cancelPendingHome()
        homeQuietUntil = System.currentTimeMillis() + HOME_QUIET_MS
        return runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_STOPPED, pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION),
            )
        }.onFailure { performGlobalAction(GLOBAL_ACTION_HOME) }.let { true }
    }

    /** Re-applies what to listen for, after a Pixel Launcher switch or a session changes. */
    fun refresh() {
        if (!pixelHomeActive(this)) cancelPendingHome()
        listen(session != null || agentRun)
    }

    /** Lets [AgentRunner] read the app it opens. False if a calm app is using the screen. */
    fun beginAgentRun(): Boolean {
        if (session != null || agentRun) return false
        cancelPendingHome()
        agentRun = true
        listen(true)
        return true
    }

    fun endAgentRun() {
        if (!agentRun) return
        agentRun = false
        listen(session != null)
    }

    // ---- Pixel Launcher hooks: swipe-up search, and optional home redirect (keeps native PiP) ----

    private var searchQuietUntil = 0L
    private var homeQuietUntil = 0L
    private var pendingHomeRedirect = false
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val homeRedirectTask = Runnable {
        pendingHomeRedirect = false
        if (session != null || !pixelHomeActive(this)) return@Runnable
        val now = System.currentTimeMillis()
        if (now < homeQuietUntil) return@Runnable
        val visibleIds = visiblePixelIds() ?: return@Runnable
        when (
            SessionPolicy.pixelLauncherAction(
                visibleIds = visibleIds,
                isWindowStateChanged = false,
                eventClassName = null,
                swipeOpensSearch = swipeEnabled(this),
                redirectHome = true,
            )
        ) {
            SessionPolicy.PixelLauncherAction.OpenHome -> {
                homeQuietUntil = now + HOME_QUIET_MS
                openCalmHome()
            }
            SessionPolicy.PixelLauncherAction.OpenSearch -> openSearchFromDrawer(now)
            SessionPolicy.PixelLauncherAction.None -> Unit
        }
    }

    private fun detectPixelLauncher(event: AccessibilityEvent) {
        if (HomeMode.isDefault(this)) {
            cancelPendingHome()
            return
        }
        if (event.packageName?.toString() != LAUNCHER) return
        val swipe = swipeEnabled(this)
        val redirectHome = pixelHomeActive(this)
        if (!swipe && !redirectHome) {
            cancelPendingHome()
            return
        }
        val visibleIds = visiblePixelIds() ?: run {
            cancelPendingHome()
            return
        }
        val action = SessionPolicy.pixelLauncherAction(
            visibleIds = visibleIds,
            isWindowStateChanged = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            eventClassName = event.className?.toString(),
            swipeOpensSearch = swipe,
            redirectHome = redirectHome,
        )
        val now = System.currentTimeMillis()
        when (action) {
            SessionPolicy.PixelLauncherAction.OpenSearch -> {
                cancelPendingHome()
                openSearchFromDrawer(now)
            }
            SessionPolicy.PixelLauncherAction.OpenHome -> {
                if (now >= homeQuietUntil) scheduleHomeRedirect()
            }
            SessionPolicy.PixelLauncherAction.None -> cancelPendingHome()
        }
    }

    private fun visiblePixelIds(): Set<String>? {
        val root = rootInActiveWindow ?: return null
        return try {
            if (root.packageName?.toString() != LAUNCHER) return null
            val visibleIds = mutableSetOf<String>()
            val ids = SessionPolicy.OVERVIEW_IDS + SessionPolicy.DRAWER_IDS + SessionPolicy.HOME_IDS
            for (id in ids) {
                val hits = root.findAccessibilityNodeInfosByViewId("$LAUNCHER:id/$id") ?: continue
                try {
                    if (hits.any { it.isVisibleToUser }) visibleIds.add(id)
                } finally {
                    hits.forEach { it.recycle() }
                }
            }
            visibleIds
        } finally {
            root.recycle()
        }
    }

    private fun scheduleHomeRedirect() {
        if (pendingHomeRedirect) return
        pendingHomeRedirect = true
        main.postDelayed(homeRedirectTask, HOME_SETTLE_DELAY_MS)
    }

    private fun cancelPendingHome() {
        if (!pendingHomeRedirect) return
        pendingHomeRedirect = false
        main.removeCallbacks(homeRedirectTask)
    }

    private fun openSearchFromDrawer(now: Long) {
        if (now < searchQuietUntil) return
        searchQuietUntil = now + SEARCH_QUIET_MS   // never loop
        if (overlaySearchEnabled(this)) {
            startPixelDrawerSession()
            return
        }
        performGlobalAction(GLOBAL_ACTION_HOME)   // closes the Pixel drawer, so Back from here lands on home
        main.postDelayed({
            runCatching {
                startActivity(
                    android.content.Intent(this, com.rohan.calmports.MainActivity::class.java)
                        .putExtra(com.rohan.calmports.MainActivity.EXTRA_SEARCH, true)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            }
        }, 120)
    }

    private fun openCalmHome() {
        runCatching {
            startActivity(
                android.content.Intent(this, com.rohan.calmports.MainActivity::class.java)
                    .addFlags(
                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                            android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION,
                    ),
            )
        }
    }

    override fun onInterrupt() = Unit

    private fun listen(on: Boolean) {
        val info = serviceInfo ?: return
        val watchPixel = swipeEnabled(this) || pixelHomeActive(this)
        val watchApps = ModeEngine.stopsApps(this)
        info.eventTypes = when {
            on -> AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
            // Idle with a Pixel Launcher switch on: watch only the Pixel launcher.
            watchPixel -> AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            watchApps -> AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            else -> 0
        }
        info.packageNames = if (!on && watchPixel && !watchApps) arrayOf(LAUNCHER) else null
        info.notificationTimeout = 80L
        info.flags = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        serviceInfo = info
    }

    companion object {
        private const val LAUNCHER = SessionPolicy.PIXEL_LAUNCHER_PACKAGE
        private const val PREFS = "calm_service"
        private const val HOME_SETTLE_DELAY_MS = 220L
        private const val HOME_QUIET_MS = 700L
        private const val MODE_TICK_MS = 60_000L
        private const val SEARCH_QUIET_MS = 600L

        fun swipeEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("swipe", false)

        fun setSwipe(context: Context, on: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("swipe", on).apply()
            instance?.refresh()
        }

        fun overlaySearchEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("overlay_search", false)

        fun setOverlaySearch(context: Context, on: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("overlay_search", on).apply()
            instance?.refresh()
        }

        fun pixelHomeEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("pixel_home", false)

        /** True when the user asked Calm ports to open over Pixel Launcher's Home screen and Pixel owns Home. */
        fun pixelHomeActive(context: Context): Boolean =
            pixelHomeEnabled(context) && !HomeMode.isDefault(context)

        fun setPixelHome(context: Context, on: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("pixel_home", on).apply()
            instance?.refresh()
        }

        /** Call after modes change, so the service starts or stops watching for blocked apps. */
        fun refreshModes() {
            instance?.let {
                it.refresh()
                it.main.post(it.modeTick)
            }
        }

        @Volatile var instance: CalmService? = null
            private set

        private val _connected = MutableStateFlow(false)

        /** Whether the service is switched on in Settings > Accessibility. */
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        private val _session = MutableStateFlow<String?>(null)

        /** Package of the calm app being shown, if any. */
        val session: StateFlow<String?> = _session.asStateFlow()

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val me = ComponentName(context, CalmService::class.java)
            return enabled.split(':').mapNotNull(ComponentName::unflattenFromString).any { it == me }
        }
    }
}
