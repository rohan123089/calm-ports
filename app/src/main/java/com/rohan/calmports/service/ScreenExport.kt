package com.rohan.calmports.service

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import com.rohan.calmports.reader.model.UiNode
import com.rohan.calmports.reader.service.TreeJson
import java.io.File

/**
 * Saves the current real screen as JSON so a recipe can be written from it. The file goes to the
 * app's own folder and the same text goes on the clipboard, ready to paste.
 *
 * Hidden-text mode keeps everything a recipe needs (view ids, classes, flags, positions) and
 * replaces the words with same-shaped filler, so a chat can be shared without its contents.
 */
object ScreenExport {
    private const val CLIPBOARD_CLEAR_MS = 120_000L

    fun save(context: Context, tree: UiNode, packageName: String, screen: String?, hideText: Boolean): String = try {
        val clean = scrub(tree)
        val shaped = if (hideText) mask(clean) else clean
        val json = TreeJson.write(shaped, packageName, screen).put("textHidden", hideText).toString()
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "dumps").apply { mkdirs() }
        val file = File(dir, "$packageName-${System.currentTimeMillis()}${if (hideText) "-hidden" else ""}.json")
        file.writeText(json)
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newPlainText("Calm ports screen", json)
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        clipboard.setPrimaryClip(clip)
        // Message text on the clipboard is readable by other apps, so it clears itself.
        Handler(Looper.getMainLooper()).postDelayed({ runCatching { clipboard.clearPrimaryClip() } }, CLIPBOARD_CLEAR_MS)
        "Copied (${json.length / 1024} KB, clears in 2 min) and saved ${file.name}" + if (hideText) ", text hidden" else ", full text"
    } catch (e: Exception) {
        "Could not save: ${e.localizedMessage}"
    }

    /** Letters become x, digits 9, everything else (spaces, punctuation, emoji) is kept in place. */
    fun mask(text: String): String = buildString(text.length) {
        for (ch in text) append(
            when {
                ch.isUpperCase() -> 'X'
                ch.isLetter() -> 'x'
                ch.isDigit() -> '9'
                else -> ch
            },
        )
    }

    /** Password fields are never exported, in either mode. */
    private fun scrub(node: UiNode): UiNode = node.copy(
        text = if (node.password) "(password hidden)" else node.text,
        children = node.children.map(::scrub),
    )

    private fun mask(node: UiNode): UiNode = node.copy(
        text = node.text?.let(::mask),
        description = node.description?.let(::mask),
        hint = node.hint?.let(::mask),
        children = node.children.map(::mask),
    )
}
