package com.rohan.calmports.apps

/** The arithmetic of the shelf you pull down: how far it is open and where it comes to rest. */
object PullShelf {
    /** A flick faster than this (pixels a second) goes one stop further, however short it was. */
    const val FLICK = 900f

    /** Closed, then after each group. Groups with no height yet are left out. */
    fun stops(groups: List<Int>): List<Float> =
        groups.filter { it > 0 }.runningFold(0f) { sum, h -> sum + h }

    /** How far [open] may move for a drag of [dy]: down opens to the last stop, up closes to nothing. */
    fun drag(open: Float, dy: Float, stops: List<Float>): Float = (open + dy).coerceIn(0f, stops.lastOrNull() ?: 0f)

    /** The stop to rest on. A flick picks the next one its way, otherwise the nearest. */
    fun settle(open: Float, velocity: Float, stops: List<Float>): Int {
        if (stops.size < 2) return 0
        if (velocity > FLICK) return stops.indexOfFirst { it > open }.takeIf { it >= 0 } ?: stops.lastIndex
        if (velocity < -FLICK) return stops.indexOfLast { it < open }.coerceAtLeast(0)
        return stops.indices.minBy { kotlin.math.abs(stops[it] - open) }
    }
}
