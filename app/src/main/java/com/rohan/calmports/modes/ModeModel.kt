package com.rohan.calmports.modes

import java.time.LocalDateTime
import java.time.LocalTime

/** What a mode does with one app. */
enum class AppRule(val word: String) {
    Open("Open"), Wait("Wait"), Hide("Hide"), Block("Block");

    fun next(): AppRule = values()[(ordinal + 1) % values().size]
}

/**
 * One mode, e.g. Study or Wind-down.
 *
 * [hidePackages] are left out of the app list; typing the name still finds them. [packages] is how older versions hid apps: when it is not
 * empty, only those are shown; [withRule] turns it into [hidePackages]. [capMinutes] 0 means no daily
 * screen-time cap. [blockPackages] cannot be opened at all while the mode is on.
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
    val hidePackages: Set<String> = emptySet(),
) {
    /** Whether this mode ever stops an app from opening. */
    val stopsApps: Boolean
        get() = blockPackages.isNotEmpty() || capMinutes > 0 || (delaySeconds > 0 && delayPackages.isNotEmpty())

    fun shows(pkg: String): Boolean = pkg !in hidePackages && (packages.isEmpty() || pkg in packages)

    /** The one thing this mode does with [pkg]; the strictest wins if older settings overlap. */
    fun rule(pkg: String): AppRule = when {
        pkg in blockPackages -> AppRule.Block
        !shows(pkg) -> AppRule.Hide
        delaySeconds > 0 && pkg in delayPackages -> AppRule.Wait
        else -> AppRule.Open
    }

    /** Gives [pkg] one rule and takes it off every other list. [all] are the apps on the phone that can have a rule. */
    fun withRule(pkg: String, rule: AppRule, all: Collection<String>): Mode {
        val hidden = if (packages.isEmpty()) hidePackages else hidePackages + (all - packages)
        // A wait of 0 seconds means nothing waits yet, so apps left on that list must not start waiting now.
        val waiting = if (delaySeconds > 0) delayPackages else emptySet()
        return copy(
            packages = emptySet(),
            hidePackages = if (rule == AppRule.Hide) hidden + pkg else hidden - pkg,
            blockPackages = if (rule == AppRule.Block) blockPackages + pkg else blockPackages - pkg,
            delayPackages = if (rule == AppRule.Wait) waiting + pkg else waiting - pkg,
            delaySeconds = if (rule == AppRule.Wait && delaySeconds <= 0) DEFAULT_WAIT else delaySeconds,
        )
    }

    companion object {
        const val DEFAULT_WAIT = 10
    }
}

/**
 * A window in minutes since midnight, on [days] (1 = Monday to 7 = Sunday). It may cross midnight
 * (start later than end); the part after midnight belongs to the day it started on.
 */
data class TimeWindow(val startMinute: Int, val endMinute: Int, val modeId: Int, val days: Set<Int> = Modes.EVERY_DAY) {
    /** A window whose start equals its end is empty. */
    fun contains(day: Int, minuteOfDay: Int): Boolean {
        val dayBefore = if (day == 1) 7 else day - 1
        return when {
            startMinute == endMinute -> false
            startMinute < endMinute -> day in days && minuteOfDay >= startMinute && minuteOfDay < endMinute
            else -> (day in days && minuteOfDay >= startMinute) || (dayBefore in days && minuteOfDay < endMinute)
        }
    }

    /** When the run of this window that [at] is inside of ends. */
    fun endAfter(at: LocalDateTime): LocalDateTime {
        val endsTomorrow = startMinute > endMinute && Modes.minuteOfDay(at.toLocalTime()) >= startMinute
        return at.toLocalDate().plusDays(if (endsTomorrow) 1 else 0).atTime(endMinute / 60, endMinute % 60)
    }
}

/** When modes start by themselves. Earlier windows win when they overlap. */
data class Schedule(val windows: List<TimeWindow> = emptyList()) {
    fun of(modeId: Int): List<TimeWindow> = windows.filter { it.modeId == modeId }

    companion object {
        const val MAX_WINDOWS = 24
    }
}

/**
 * A mode turned on by hand. Null [untilMs] lasts until it is stopped. [modeId] [Modes.NONE] is "no mode" during a
 * window; that one must have an end, or it would quietly switch the schedule off for good.
 */
data class Pick(val modeId: Int, val untilMs: Long?) {
    fun live(nowMs: Long): Boolean = if (untilMs == null) modeId != Modes.NONE else nowMs < untilMs
}

object Modes {
    const val MAX_MODES = 8
    const val NONE = 0
    val EVERY_DAY = (1..7).toSet()
    val WEEKDAYS = (1..5).toSet()
    private val DAY_NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    private val PULLS = setOf(
        "com.instagram.android", "com.google.android.youtube", "com.zhiliaoapp.musically", "com.reddit.frontpage",
        "com.twitter.android", "com.facebook.katana", "com.snapchat.android", "com.netflix.mediaclient",
    )

    /** For a phone where modes were never set up. */
    fun defaults(): List<Mode> = listOf(
        Mode(1, "Study", delayPackages = PULLS, delaySeconds = Mode.DEFAULT_WAIT),
        Mode(2, "Wind-down", grayscale = true, delayPackages = PULLS, delaySeconds = Mode.DEFAULT_WAIT),
    )

    /** What earlier versions started with. Kept for phones whose schedule already points at these. */
    fun firstDefaults(): List<Mode> = listOf(Mode(1, "Work"), Mode(2, "Personal"), Mode(3, "Wind-down", grayscale = true))

    fun minuteOfDay(t: LocalTime): Int = t.hour * 60 + t.minute

    /** "HH:MM" for a minute of day. */
    fun format(minute: Int): String {
        val m = ((minute % 1440) + 1440) % 1440
        return "%02d:%02d".format(java.util.Locale.ROOT, m / 60, m % 60)
    }

    fun days(days: Set<Int>): String = when (days) {
        EVERY_DAY -> "Every day"
        WEEKDAYS -> "Weekdays"
        setOf(6, 7) -> "Weekends"
        emptySet<Int>() -> "No days"
        else -> days.sorted().joinToString { DAY_NAMES[it - 1] }
    }

    /** "Weekdays, 09:00 to 12:00", or that it never starts by itself. */
    fun whenText(windows: List<TimeWindow>): String =
        if (windows.isEmpty()) "Only when you turn it on"
        else windows.joinToString("\n") { "${days(it.days)}, ${format(it.startMinute)} to ${format(it.endMinute)}" }

    /** What a mode does, in words. [names] are the apps on this phone; others are left out. */
    fun whatText(m: Mode, names: Map<String, String>): String {
        fun say(rule: AppRule, one: String, many: String): String? {
            val apps = names.filterKeys { m.rule(it) == rule }.values.sorted()
            return when (apps.size) {
                0 -> null
                1 -> "${apps[0]} $one"
                2 -> "${apps[0]} and ${apps[1]} $many"
                else -> "${apps.size} apps $many"
            }
        }
        return listOfNotNull(
            say(AppRule.Block, "is blocked", "are blocked"),
            say(AppRule.Hide, "is hidden", "are hidden"),
            say(AppRule.Wait, "waits ${m.delaySeconds}s", "wait ${m.delaySeconds}s"),
            if (m.capMinutes > 0) "${length(m.capMinutes)} a day" else null,
            if (m.grayscale) "Gray screen" else null,
        ).joinToString(". ").ifEmpty { "Changes nothing yet" }
    }

    /** "1 blocked, 2 waiting", for the apps on this phone. */
    fun rulesText(m: Mode, packages: Collection<String>): String {
        val by = packages.groupingBy { m.rule(it) }.eachCount()
        return listOf(AppRule.Block to "blocked", AppRule.Hide to "hidden", AppRule.Wait to "waiting")
            .mapNotNull { (rule, word) -> by[rule]?.let { "$it $word" } }.joinToString().ifEmpty { "All open" }
    }

    /** "45 min", "2 hours", "1 h 30 min". */
    fun length(minutes: Int): String = when {
        minutes < 60 -> "$minutes min"
        minutes == 60 -> "1 hour"
        minutes % 60 == 0 -> "${minutes / 60} hours"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }

    /** The window running at [at], if its mode still exists. */
    fun windowAt(at: LocalDateTime, modes: List<Mode>, schedule: Schedule): TimeWindow? {
        val minute = minuteOfDay(at.toLocalTime())
        return schedule.windows.firstOrNull { w -> w.contains(at.dayOfWeek.value, minute) && modes.any { it.id == w.modeId } }
    }

    /**
     * The mode in force at [at]. One turned on by hand beats the schedule, and [NONE] by hand means no
     * mode. Null means everything is normal. A pick naming a mode that no longer exists is ignored.
     */
    fun activeMode(at: LocalDateTime, modes: List<Mode>, schedule: Schedule, pickedId: Int?): Mode? {
        if (pickedId == NONE) return null
        if (pickedId != null) modes.firstOrNull { it.id == pickedId }?.let { return it }
        val w = windowAt(at, modes, schedule) ?: return null
        return modes.firstOrNull { it.id == w.modeId }
    }
}
