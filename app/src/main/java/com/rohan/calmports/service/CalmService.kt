package com.rohan.calmports.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.rohan.calmports.HomeMode
import com.rohan.calmports.ports.PortedApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Idle (no calm app open) it asks for no events at all. [startSession] turns events on for as long
 * as a calm app is in front; [Session] turns them off again when it ends.
 */
class CalmService : AccessibilityService() {
    private var session: Session? = null

    override fun onServiceConnected() {
        instance = this
        _connected.value = true
        listen(false)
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
        session?.end()
        session = null
        if (instance === this) instance = null
        _connected.value = false
    }

    fun startSession(app: PortedApp, openAt: (() -> Boolean)? = null) {
        session?.end()
        val s = Session(this, app, openAt = openAt, onEnded = { ended ->
            if (session === ended) {
                session = null
                _session.value = null
                listen(false)
            }
        })
        session = s
        _session.value = app.packageName
        listen(true)
        s.start()
    }

    fun endSession() {
        session?.end()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val s = session
        if (s != null) s.onEvent(event) else if (swipeEnabled(this)) detectDrawer(event)
    }

    /** Re-applies what to listen for, after the swipe switch or a session changes. */
    fun refresh() = listen(session != null)

    // ---- Swipe up on the Pixel home screen opens Calm ports search instead of the Pixel drawer ----

    private var quietUntil = 0L
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    private fun detectDrawer(event: AccessibilityEvent) {
        if (HomeMode.isOn(this)) return
        if (event.packageName?.toString() != LAUNCHER) return
        val now = System.currentTimeMillis()
        if (now < quietUntil) return
        val root = rootInActiveWindow ?: return
        val visibleIds = mutableSetOf<String>()
        try {
            for (id in SessionPolicy.OVERVIEW_IDS + SessionPolicy.DRAWER_IDS) {
                val hits = root.findAccessibilityNodeInfosByViewId("$LAUNCHER:id/$id") ?: continue
                try {
                    if (hits.any { it.isVisibleToUser }) visibleIds.add(id)
                } finally {
                    hits.forEach { it.recycle() }
                }
            }
        } finally {
            root.recycle()
        }
        if (!SessionPolicy.shouldInterceptPixelDrawer(visibleIds)) return
        quietUntil = now + 2500   // never loop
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

    override fun onInterrupt() = Unit

    private fun listen(on: Boolean) {
        val info = serviceInfo ?: return
        val swipe = swipeEnabled(this)
        info.eventTypes = when {
            on -> AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
            // Idle with the swipe switch on: watch only the Pixel launcher, only for its drawer opening.
            swipe -> AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            else -> 0
        }
        info.packageNames = if (!on && swipe) arrayOf(LAUNCHER) else null
        info.notificationTimeout = 80L
        info.flags = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        serviceInfo = info
    }

    companion object {
        private const val LAUNCHER = SessionPolicy.PIXEL_LAUNCHER_PACKAGE

        private const val PREFS = "calm_service"

        fun swipeEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("swipe", false)

        fun setSwipe(context: Context, on: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("swipe", on).apply()
            instance?.refresh()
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
