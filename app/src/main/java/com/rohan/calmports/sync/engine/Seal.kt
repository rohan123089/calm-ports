// Copied from Kula Satchel (rohan123089/chrome_like_offline_pdf_editor_with_ocr, satchel/format/.../cloud/Seal.kt) so Calm ports syncs exactly as Kula does.
// Only the package name changed. Keep in step with the original; do not fork it.
package com.rohan.calmports.sync.engine

import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import java.security.MessageDigest
import java.security.SecureRandom

/** AES-256-GCM: iv(12) | ciphertext | tag(16). Matches electron/cloudVault/seal.cjs. */
object Seal {
    fun seal(key: ByteArray, data: ByteArray, aad: String = ""): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        if (aad.isNotEmpty()) cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val out = cipher.doFinal(data)
        // Android GCM appends tag to ciphertext
        return iv + out
    }

    fun open(key: ByteArray, sealed: ByteArray, aad: String = ""): ByteArray {
        require(sealed.size > 28) { "sealed blob too short" }
        val iv = sealed.copyOfRange(0, 12)
        val ctAndTag = sealed.copyOfRange(12, sealed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        if (aad.isNotEmpty()) cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(ctAndTag)
    }

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    fun sha256Hex(data: ByteArray): String = sha256(data).joinToString("") { "%02x".format(it) }

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    /** HKDF-SHA256 extract+expand, same shape as Node crypto.hkdfSync. */
    fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = hmacSha256(if (salt.isEmpty()) ByteArray(32) else salt, ikm)
        var t = ByteArray(0)
        val out = ArrayList<Byte>()
        var i = 1
        while (out.size < length) {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(t)
            mac.update(info)
            mac.update(byteArrayOf(i.toByte()))
            t = mac.doFinal()
            for (b in t) {
                if (out.size >= length) break
                out.add(b)
            }
            i++
        }
        return out.toByteArray()
    }
}
