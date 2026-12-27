package com.rohan.calmports.home

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import java.time.LocalDate
import java.time.ZoneId

/** Which apps were in front today, from Android's Usage access. Stays on the phone. */
object UsageReader {
    fun granted(ctx: Context): Boolean = runCatching {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return@runCatching false
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** Whether the phone still has anything from the day before [from]. It forgets after a few days, a bit at a time. */
    fun remembers(ctx: Context, from: Long): Boolean {
        if (!granted(ctx)) return false
        val mgr = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return false
        return runCatching { mgr.queryEvents(from - 24 * 3_600_000L, from)?.hasNextEvent() == true }.getOrDefault(false)
    }

    fun spans(ctx: Context, date: LocalDate, zone: ZoneId, nowMs: Long = System.currentTimeMillis()): List<Span> {
        if (!granted(ctx)) return emptyList()
        val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val mgr = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyList()
        val events = runCatching { mgr.queryEvents(from, nowMs) }.getOrNull() ?: return emptyList()
        val seen = ArrayList<UseEvent>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val pkg = e.packageName ?: ""
            val what = when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> UseEvent.What.Shown
                UsageEvents.Event.ACTIVITY_PAUSED -> UseEvent.What.Hidden
                UsageEvents.Event.ACTIVITY_STOPPED -> UseEvent.What.Closed
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN, UsageEvents.Event.DEVICE_STARTUP -> UseEvent.What.PhoneOff
                else -> continue
            }
            seen.add(UseEvent(what, pkg, e.className.orEmpty(), e.timeStamp))
        }
        // Not counted: this app, and launchers (they are just where you were before an app).
        return Usage.spans(seen, from, nowMs)
            .filter { it.packageName != ctx.packageName && !it.packageName.contains("launcher") && it.packageName != "com.android.systemui" }
    }
}

data class UseEvent(val what: What, val packageName: String, val screen: String, val at: Long) {
    enum class What { Shown, Hidden, Closed, PhoneOff }
}

object Usage {
    /**
     * When each app was in front. An app has many screens, and an old one closes just after the next one
     * opens, so each screen is followed by itself. Turning the phone off ends everything.
     */
    fun spans(events: List<UseEvent>, from: Long, now: Long): List<Span> {
        val open = HashMap<Pair<String, String>, Long>()
        val known = HashSet<Pair<String, String>>()
        val out = ArrayList<Span>()
        var phoneWasOff = false
        for (e in events) {
            val key = e.packageName to e.screen
            when (e.what) {
                UseEvent.What.Shown -> { open.putIfAbsent(key, e.at); known.add(key) }
                UseEvent.What.Hidden -> {
                    // Already open when the day began, so its start isn't in today's events.
                    val start = open.remove(key) ?: from.takeIf { key !in known && !phoneWasOff }
                    known.add(key)
                    if (start != null) out += Span(e.packageName, start, e.at)
                }
                UseEvent.What.Closed -> { known.add(key); open.remove(key)?.let { out += Span(e.packageName, it, e.at) } }
                UseEvent.What.PhoneOff -> {
                    open.forEach { (k, start) -> out += Span(k.first, start, e.at) }
                    open.clear()
                    phoneWasOff = true
                }
            }
        }
        open.forEach { (k, start) -> out += Span(k.first, start, now) }
        return joined(out)
    }

    /** Two screens of one app at once are still one stretch of time. */
    private fun joined(spans: List<Span>): List<Span> = spans.filter { it.endMs > it.startMs }.groupBy { it.packageName }.flatMap { (pkg, list) ->
        val merged = ArrayList<Span>()
        for (s in list.sortedBy { it.startMs }) {
            val last = merged.lastOrNull()
            if (last != null && s.startMs <= last.endMs) merged[merged.lastIndex] = last.copy(endMs = maxOf(last.endMs, s.endMs))
            else merged.add(Span(pkg, s.startMs, s.endMs))
        }
        merged
    }
}
