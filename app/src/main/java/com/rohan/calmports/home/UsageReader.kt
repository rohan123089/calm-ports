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

    fun spans(ctx: Context, date: LocalDate, zone: ZoneId, nowMs: Long = System.currentTimeMillis()): List<Span> {
        if (!granted(ctx)) return emptyList()
        val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val mgr = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyList()
        val events = runCatching { mgr.queryEvents(from, nowMs) }.getOrNull() ?: return emptyList()
        val open = HashMap<String, Long>()
        val out = mutableListOf<Span>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val pkg = e.packageName ?: continue
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> open[pkg] = e.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    open.remove(pkg)?.let { out += Span(pkg, it, e.timeStamp) }
                }
            }
        }
        open.forEach { (pkg, start) -> out += Span(pkg, start, nowMs) }
        // Not counted: this app, and launchers (they are just where you were before an app).
        return out.filter { it.packageName != ctx.packageName && !it.packageName.contains("launcher") && it.packageName != "com.android.systemui" }
    }
}
