package com.rohan.calmports.modes

import android.content.Context
import com.rohan.calmports.ports.Safety
import java.time.LocalTime

/** What the rest of the app calls. Never hides calls, messages, Settings or safety-critical apps. */
object ModeEngine {
    private const val OWN = "com.rohan.calmports"

    private val ALWAYS_VISIBLE = setOf(
        OWN,
        "com.android.settings",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.emergency",
        "com.google.android.apps.safetyhub",
        "com.android.mms",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
    )

    fun exempt(pkg: String): Boolean = pkg in ALWAYS_VISIBLE || Safety.blocked(pkg)

    fun currentMode(ctx: Context): Mode? {
        val store = ModeStore(ctx)
        return Modes.activeMode(
            Modes.minuteOfDay(LocalTime.now()), store.modes(), store.schedule(), store.override(),
        )
    }

    fun isAppVisible(ctx: Context, pkg: String): Boolean {
        if (exempt(pkg)) return true
        val mode = currentMode(ctx) ?: return true
        return mode.packages.isEmpty() || pkg in mode.packages
    }

    /** Seconds of pause before opening [pkg] (0 = none), already lengthened for repeat opens. */
    fun delayFor(ctx: Context, pkg: String): Int {
        if (exempt(pkg)) return 0
        val mode = currentMode(ctx) ?: return 0
        if (mode.delaySeconds <= 0 || pkg !in mode.delayPackages) return 0
        val repeats = ModeStore(ctx).openLog().countInLastHour(pkg, System.currentTimeMillis())
        return Friction.effectiveSeconds(mode.delaySeconds, repeats)
    }

    /** Call when the user gets through the pause screen and opens the app. */
    fun recordOpen(ctx: Context, pkg: String) {
        val store = ModeStore(ctx)
        val log = store.openLog()
        log.record(pkg, System.currentTimeMillis())
        store.saveOpenLog(log)
    }

    /** Daily cap in minutes for the current mode, 0 = none. Counting usage is the caller's job. */
    fun capMinutes(ctx: Context): Int = currentMode(ctx)?.capMinutes ?: 0

    /** Sets system grayscale to match the current mode. Returns false if it could not be written. */
    fun applyGrayscale(ctx: Context): Boolean =
        GrayscaleController.set(ctx, currentMode(ctx)?.grayscale == true)
}
