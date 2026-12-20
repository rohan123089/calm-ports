package com.rohan.calmports.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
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

    fun startSession(app: PortedApp) {
        session?.end()
        val s = Session(this, app) { ended ->
            if (session === ended) {
                session = null
                _session.value = null
                listen(false)
            }
        }
        session = s
        _session.value = app.packageName
        listen(true)
        s.start()
    }

    fun endSession() {
        session?.end()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        session?.onEvent(event)
    }

    override fun onInterrupt() = Unit

    private fun listen(on: Boolean) {
        val info = serviceInfo ?: return
        info.eventTypes = if (on) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                AccessibilityEvent.TYPE_VIEW_SCROLLED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
        } else {
            0
        }
        info.notificationTimeout = 80L
        info.flags = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        serviceInfo = info
    }

    companion object {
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
