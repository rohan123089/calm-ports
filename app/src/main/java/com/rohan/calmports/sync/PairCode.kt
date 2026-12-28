package com.rohan.calmports.sync

import com.rohan.calmports.sync.engine.Keys

/** What a Kula pairing code says: where the online copy is, and the key only your devices have. */
class PairCode(val url: String, val token: String, val filesKey: ByteArray) {
    companion object {
        /** Reads the code from Kula's "Pair a device", alone or among its other parts. Throws with words a person can act on. */
        fun parse(text: String): PairCode {
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val at = lines.indexOfFirst { it.equals("kula-cloud-v1", ignoreCase = true) }
            require(at >= 0) {
                if (lines.any { it.startsWith("kula-", ignoreCase = true) }) "This code has no online copy in it. In Kula, set up Online copy first, then show the code again."
                else "That isn't a Kula code. Copy all of it, from the first line to the last."
            }
            val part = lines.drop(at + 1).takeWhile { it != "~~~" }
            require(part.size >= 3) { "Part of the code is missing. Copy all of it." }
            require(part[1].startsWith("https://", ignoreCase = true)) { "The address in this code isn't secure, so it won't be used." }
            val master = runCatching { Keys.fromRecovery(part[0]) }.getOrNull()
            requireNotNull(master) { "The key in this code doesn't read right. Copy it again." }
            return PairCode(part[1].trimEnd('/'), part[2], Keys.deriveAll(master).files)
        }
    }
}
