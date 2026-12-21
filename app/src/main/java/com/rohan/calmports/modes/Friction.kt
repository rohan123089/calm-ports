package com.rohan.calmports.modes

/**
 * Pure logic for the open-delay pause screen. Deliberately boring: a number counts down, you can
 * cancel, and opening the same app again within an hour makes the wait longer.
 */
object Friction {
    const val WINDOW_MS = 60 * 60 * 1000L
    const val MAX_SECONDS = 120

    /** Base seconds, plus the base again for each earlier open in the last hour, capped. */
    fun effectiveSeconds(baseSeconds: Int, opensInLastHour: Int): Int {
        if (baseSeconds <= 0) return 0
        val total = baseSeconds.toLong() * (1 + opensInLastHour.coerceAtLeast(0))
        return minOf(total, maxOf(MAX_SECONDS, baseSeconds).toLong()).toInt()
    }

    /** Whole seconds left, never negative. */
    fun secondsRemaining(totalSeconds: Int, startedMs: Long, nowMs: Long): Int {
        val elapsed = (nowMs - startedMs).coerceAtLeast(0)
        val left = totalSeconds * 1000L - elapsed
        return if (left <= 0) 0 else ((left + 999) / 1000).toInt()
    }

    fun canOpen(totalSeconds: Int, startedMs: Long, nowMs: Long): Boolean =
        secondsRemaining(totalSeconds, startedMs, nowMs) == 0
}

/** Times an app was opened through the pause screen, so repeat opens can be spotted. */
class OpenLog(entries: Map<String, List<Long>> = emptyMap()) {
    private val map = entries.mapValues { it.value.toMutableList() }.toMutableMap()

    fun countInLastHour(pkg: String, nowMs: Long): Int =
        map[pkg].orEmpty().count { nowMs - it in 0 until Friction.WINDOW_MS }

    fun record(pkg: String, nowMs: Long) {
        val list = map.getOrPut(pkg) { mutableListOf() }
        list.add(nowMs)
        list.removeAll { nowMs - it >= Friction.WINDOW_MS }
    }

    /** One line per entry: "timestamp package". */
    fun encode(): String = buildString {
        for ((pkg, times) in map) for (t in times) append(t).append(' ').append(pkg).append('\n')
    }

    companion object {
        fun decode(text: String): OpenLog {
            val out = mutableMapOf<String, MutableList<Long>>()
            for (line in text.lines()) {
                val i = line.indexOf(' ')
                if (i <= 0) continue
                val t = line.substring(0, i).toLongOrNull() ?: continue
                out.getOrPut(line.substring(i + 1)) { mutableListOf() }.add(t)
            }
            return OpenLog(out)
        }
    }
}
