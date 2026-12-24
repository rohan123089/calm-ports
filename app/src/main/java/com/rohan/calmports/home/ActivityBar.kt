package com.rohan.calmports.home

import java.time.LocalDate
import java.time.ZoneId

/** One stretch of time an app was in front. */
data class Span(val packageName: String, val startMs: Long, val endMs: Long)

enum class Dot { Quiet, Used, Distracted }

/**
 * The 24-dot day. Each dot is one hour: dim when the phone was barely used,
 * white when it was used, red when apps you called distracting took five minutes or more.
 */
object ActivityBar {
    const val DISTRACTED_MINUTES = 5
    const val USED_MINUTES = 1

    /** Apps that count as distracting on top of whatever you picked as calm-but-watched. */
    val DISTRACTING = setOf(
        "com.google.android.youtube", "com.instagram.android", "com.zhiliaoapp.musically",
        "com.twitter.android", "com.reddit.frontpage", "com.facebook.katana", "com.snapchat.android",
        "com.netflix.mediaclient", "com.pinterest",
    )

    fun hours(spans: List<Span>, distracting: Set<String>, date: LocalDate, zone: ZoneId): List<Dot> {
        return (0 until 24).map { h ->
            // By the clock, so the dots still line up on the days the clocks change.
            val from = date.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
            val to = (if (h == 23) date.plusDays(1).atStartOfDay() else date.atTime(h + 1, 0)).atZone(zone).toInstant().toEpochMilli()
            var used = 0L
            var bad = 0L
            for (s in spans) {
                val overlap = minOf(s.endMs, to) - maxOf(s.startMs, from)
                if (overlap <= 0) continue
                used += overlap
                if (s.packageName in distracting) bad += overlap
            }
            when {
                bad >= DISTRACTED_MINUTES * 60_000L -> Dot.Distracted
                used >= USED_MINUTES * 60_000L -> Dot.Used
                else -> Dot.Quiet
            }
        }
    }
}
