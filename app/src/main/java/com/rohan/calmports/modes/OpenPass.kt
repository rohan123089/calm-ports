package com.rohan.calmports.modes

/**
 * Remembers the app you waited for, so it is not stopped again while you use it. Pure, so it can be
 * tested. The pass ends once you have been in another app or on the home screen for [GRACE_MS].
 */
class OpenPass {
    private var pkg: String? = null
    private var leftAt: Long? = null

    /** You got through the pause screen for [packageName]. */
    fun allow(packageName: String) {
        pkg = packageName
        leftAt = null
    }

    /** [front] just came to the front. True if it holds a pass and may stay. */
    fun cameToFront(front: String, nowMs: Long): Boolean {
        val held = pkg ?: return false
        val left = leftAt
        if (left != null && nowMs - left > GRACE_MS) {
            pkg = null
            leftAt = null
            return false
        }
        if (front == held) {
            leftAt = null
            return true
        }
        if (left == null) leftAt = nowMs
        return false
    }

    companion object {
        /** Long enough to answer a text and come back. */
        const val GRACE_MS = 60_000L
    }
}
