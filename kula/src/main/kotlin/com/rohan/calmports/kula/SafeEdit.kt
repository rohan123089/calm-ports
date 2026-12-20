// Copied from Kula Satchel (rohan123089/chrome_like_offline_pdf_editor_with_ocr, satchel/format/.../vault/SafeEdit.kt) so Calm ports reads and writes the vault exactly as Kula does.
// Only the package name changed. Keep in step with the original; do not fork the format.
package com.rohan.calmports.kula

/**
 * Single-file edits with the "changed on another device" check.
 *
 * 1. Caller supplies the bytes (or fingerprint) it read earlier.
 * 2. Before write, re-read. If unchanged, apply [transform] and write.
 * 3. If changed, re-apply [transform] against the fresh text by matching line content.
 * 4. If that fails, return ChangedOnOtherDevice and do nothing.
 */
object SafeEdit {
    data class Snapshot(val text: String, val fingerprint: String = fingerprintOf(text))

    sealed class Result {
        data class Written(val text: String) : Result()
        data object ChangedOnOtherDevice : Result()
        data object TransformMissed : Result()
    }

    fun fingerprintOf(text: String): String {
        // Stable enough for same-device sync races without a crypto dep.
        var h = 1125899906842597L
        for (ch in text) {
            h = 31 * h + ch.code
        }
        return "${text.length}:$h"
    }

    /**
     * @param expected snapshot from the last successful read
     * @param currentText what is on disk now
     * @param transform pure edit against a note body; null = could not apply
     */
    fun apply(
        expected: Snapshot,
        currentText: String,
        transform: (String) -> String?,
    ): Result {
        val currentFp = fingerprintOf(currentText)
        if (currentFp == expected.fingerprint) {
            val next = transform(currentText) ?: return Result.TransformMissed
            return Result.Written(next)
        }
        // File changed: try the same transform on the fresh text (match by line content).
        val next = transform(currentText) ?: return Result.ChangedOnOtherDevice
        if (next == currentText) return Result.ChangedOnOtherDevice
        return Result.Written(next)
    }
}
