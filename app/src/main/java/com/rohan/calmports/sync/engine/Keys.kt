// Copied from Kula Satchel (rohan123089/chrome_like_offline_pdf_editor_with_ocr, satchel/format/.../cloud/Keys.kt) so Calm ports syncs exactly as Kula does.
// Only the package name changed. Keep in step with the original; do not fork it.
package com.rohan.calmports.sync.engine

import java.security.MessageDigest
import java.security.SecureRandom

/** Matches electron/cloudVault/keys.cjs recovery key + HKDF subkeys. */
object Keys {
    private val SALT = "kula-cloud-vault/v1".toByteArray(Charsets.UTF_8)
    private const val A32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    data class Bundle(val content: ByteArray, val search: ByteArray, val files: ByteArray)

    fun newMaster(): ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }

    fun deriveAll(master: ByteArray): Bundle = Bundle(
        content = subkey(master, "readable/content/v1"),
        search = subkey(master, "readable/search/v1"),
        files = subkey(master, "files/v1"),
    )

    private fun subkey(master: ByteArray, label: String): ByteArray =
        Seal.hkdfSha256(master, SALT, label.toByteArray(Charsets.UTF_8), 32)

    fun toRecovery(master: ByteArray): String {
        val check = MessageDigest.getInstance("SHA-256").digest(master).copyOfRange(0, 2)
        val b32 = b32(master + check)
        return "KULA-" + b32.chunked(4).joinToString("-")
    }

    fun fromRecovery(text: String): ByteArray {
        val raw = unb32(
            text.uppercase()
                .removePrefix("KULA-")
                .replace(Regex("[^A-Z2-7]"), ""),
        )
        require(raw.size >= 34) { "That recovery key doesn't check out. Look for a typo." }
        val master = raw.copyOfRange(0, 32)
        val check = raw.copyOfRange(32, 34)
        val want = MessageDigest.getInstance("SHA-256").digest(master).copyOfRange(0, 2)
        require(check.contentEquals(want)) { "That recovery key doesn't check out. Look for a typo." }
        return master
    }

    private fun b32(buf: ByteArray): String {
        var bits = 0
        var value = 0
        val out = StringBuilder()
        for (b in buf) {
            value = (value shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                out.append(A32[(value ushr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) out.append(A32[(value shl (5 - bits)) and 31])
        return out.toString()
    }

    private fun unb32(s: String): ByteArray {
        var bits = 0
        var value = 0
        val out = ArrayList<Int>()
        for (ch in s) {
            val i = A32.indexOf(ch)
            require(i >= 0) { "Not a valid recovery key." }
            value = (value shl 5) or i
            bits += 5
            if (bits >= 8) {
                out.add((value ushr (bits - 8)) and 255)
                bits -= 8
            }
        }
        return out.map { it.toByte() }.toByteArray()
    }
}
