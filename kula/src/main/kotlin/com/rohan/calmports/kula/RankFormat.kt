// Copied from Kula Satchel (rohan123089/chrome_like_offline_pdf_editor_with_ocr, satchel/format/.../vault/RankFormat.kt) so Calm ports reads and writes the vault exactly as Kula does.
// Only the package name changed. Keep in step with the original; do not fork the format.
package com.rohan.calmports.kula

/**
 * Fractional-index ranks for the Keep wall (desktop `js/keep/rank.js`).
 * Moving a card rewrites only that card's `rank:`.
 */
object RankFormat {
    private const val DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private val LOW = DIGITS[0]
    private val BASE = DIGITS.length

    fun compare(a: String, b: String): Int = a.compareTo(b)

    fun rankBetween(a: String?, b: String?): String {
        val lo = a.orEmpty()
        val hi = b
        if (hi != null && hi.isNotEmpty() && lo >= hi) {
            // clash — step past lo
            return lo + DIGITS[BASE / 2]
        }
        val out = StringBuilder()
        var i = 0
        var bounded = hi != null && hi.isNotEmpty()
        while (true) {
            val x = at(lo, i)
            val y = if (bounded) at(hi!!, i) else BASE
            if (y - x > 1) {
                out.append(DIGITS[(x + y) / 2])
                return out.toString()
            }
            out.append(DIGITS[x])
            if (y > x) bounded = false
            i++
            if (i > lo.length + 64) return lo + DIGITS[BASE / 2]
        }
    }

    /** N ranks between a and b (inclusive stretch). */
    fun ranksBetween(a: String?, b: String?, count: Int): List<String> {
        val out = mutableListOf<String>()
        var prev = a
        repeat(count) {
            val r = rankBetween(prev, b)
            out += r
            prev = r
        }
        return out
    }

    fun nextAfter(existing: Collection<String>): String {
        val last = existing.filter { it.isNotEmpty() }.maxWithOrNull(Comparator(RankFormat::compare))
        return rankBetween(last, null)
    }

    private fun at(s: String, i: Int): Int {
        if (i >= s.length) return 0
        val idx = DIGITS.indexOf(s[i])
        return if (idx >= 0) idx else 0
    }
}
