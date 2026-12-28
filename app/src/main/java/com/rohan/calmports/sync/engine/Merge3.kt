// Copied from Kula Satchel (rohan123089/chrome_like_offline_pdf_editor_with_ocr, satchel/format/.../cloud/Merge3.kt) so Calm ports syncs exactly as Kula does.
// Only the package name changed. Keep in step with the original; do not fork it.
package com.rohan.calmports.sync.engine

/** Three-way line merge. Must give the same answer as electron/cloudVault/merge3.cjs (shared fixture: contracts/live-sync.json). */
object Merge3 {
    private const val MAX_CELLS = 4_000_000L

    private fun matches(base: List<String>, other: List<String>): Map<Int, Int>? {
        var s = 0
        while (s < base.size && s < other.size && base[s] == other[s]) s++
        var e = 0
        while (e < base.size - s && e < other.size - s && base[base.size - 1 - e] == other[other.size - 1 - e]) e++
        val n = base.size - s - e
        val m = other.size - s - e
        if ((n + 1L) * (m + 1L) > MAX_CELLS) return null
        val w = m + 1
        val t = IntArray((n + 1) * w)
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            t[i * w + j] = if (base[s + i] == other[s + j]) t[(i + 1) * w + j + 1] + 1 else maxOf(t[(i + 1) * w + j], t[i * w + j + 1])
        }
        val out = HashMap<Int, Int>()
        for (i in 0 until s) out[i] = i
        var i = 0
        var j = 0
        while (i < n && j < m) {
            if (base[s + i] == other[s + j]) { out[s + i] = s + j; i++; j++ }
            else if (t[(i + 1) * w + j] >= t[i * w + j + 1]) i++
            else j++
        }
        for (k in e downTo 1) out[base.size - k] = other.size - k
        return out
    }

    /** The combined text, or null when both changed the same lines in different ways. */
    fun merge(base: String, a: String, b: String): String? {
        if (a == b) return a
        if (a == base) return b
        if (b == base) return a
        val o = base.split("\n")
        val al = a.split("\n")
        val bl = b.split("\n")
        val inA = matches(o, al) ?: return null
        val inB = matches(o, bl) ?: return null
        val out = ArrayList<String>()
        var oi = 0
        var i = 0
        var j = 0
        for (k in 0..o.size) {
            val end = k == o.size
            if (!end && !(k in inA && k in inB)) continue
            val ia = if (end) al.size else inA.getValue(k)
            val jb = if (end) bl.size else inB.getValue(k)
            val co = o.subList(oi, k)
            val ca = al.subList(i, ia)
            val cb = bl.subList(j, jb)
            when {
                ca == cb -> out += ca
                ca == co -> out += cb
                cb == co -> out += ca
                co.isEmpty() -> { out += ca; out += cb }
                else -> return null
            }
            if (!end) out += o[k]
            oi = k + 1; i = ia + 1; j = jb + 1
        }
        return out.joinToString("\n")
    }
}
