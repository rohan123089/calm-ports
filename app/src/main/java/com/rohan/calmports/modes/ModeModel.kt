package com.rohan.calmports.modes

import java.time.LocalTime

/**
 * One mode, e.g. Work, Personal or Wind-down.
 *
 * [packages] empty means every app is visible. [capMinutes] 0 means no daily screen-time cap.
 * [blockPackages] cannot be opened at all while the mode is on.
 * [delayPackages] are the apps that get the pause screen for [delaySeconds] (0 or empty = none).
 */
data class Mode(
    val id: Int,
    val name: String,
    val packages: Set<String> = emptySet(),
    val capMinutes: Int = 0,
    val grayscale: Boolean = false,
    val delayPackages: Set<String> = emptySet(),
    val delaySeconds: Int = 0,
    val blockPackages: Set<String> = emptySet(),
) {
    /** Whether this mode ever stops an app from opening. */
    val stopsApps: Boolean
        get() = blockPackages.isNotEmpty() || capMinutes > 0 || (delaySeconds > 0 && delayPackages.isNotEmpty())
}

/** A daily window in minutes since midnight. It may cross midnight (start later than end). */
data class TimeWindow(val startMinute: Int, val endMinute: Int, val modeId: Int) {
    /** A window whose start equals its end is empty. */
    fun contains(minuteOfDay: Int): Boolean = when {
        startMinute == endMinute -> false
        startMinute < endMinute -> minuteOfDay >= startMinute && minuteOfDay < endMinute
        else -> minuteOfDay >= startMinute || minuteOfDay < endMinute
    }
}

/** At most [MAX_WINDOWS] daily windows. Earlier windows win when they overlap. */
data class Schedule(val windows: List<TimeWindow> = emptyList()) {
    companion object {
        const val MAX_WINDOWS = 2
    }
}

object Modes {
    const val MAX_MODES = 3

    fun defaults(): List<Mode> = listOf(
        Mode(1, "Work"),
        Mode(2, "Personal"),
        Mode(3, "Wind-down", grayscale = true),
    )

    fun minuteOfDay(t: LocalTime): Int = t.hour * 60 + t.minute

    /** "HH:MM" for a minute of day. */
    fun format(minute: Int): String {
        val m = ((minute % 1440) + 1440) % 1440
        return "%02d:%02d".format(m / 60, m % 60)
    }

    /** Parses "HH:MM" or "H:MM"; null if it is not a valid time. */
    fun parse(text: String): Int? {
        val parts = text.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    /**
     * The mode in force right now. A manual override (a mode id) beats the schedule. Returns null
     * when nothing applies (no override, no window now), meaning "no mode: everything normal".
     * An override or window naming a mode that no longer exists is ignored.
     */
    fun activeMode(
        minuteOfDay: Int,
        modes: List<Mode>,
        schedule: Schedule,
        manualOverrideId: Int?,
    ): Mode? {
        if (manualOverrideId != null) {
            modes.firstOrNull { it.id == manualOverrideId }?.let { return it }
        }
        for (w in schedule.windows.take(Schedule.MAX_WINDOWS)) {
            if (w.contains(minuteOfDay)) {
                modes.firstOrNull { it.id == w.modeId }?.let { return it }
            }
        }
        return null
    }
}
