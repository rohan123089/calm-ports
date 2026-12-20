package com.rohan.calmports.service

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
    fun save(context: Context, tree: UiNode, packageName: String, screen: String?, hideText: Boolean): String = try {
        val shaped = if (hideText) mask(tree) else tree
        val json = TreeJson.write(shaped, packageName, screen).put("textHidden", hideText).toString()
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "dumps").apply { mkdirs() }
        val file = File(dir, "$packageName-${System.currentTimeMillis()}${if (hideText) "-hidden" else ""}.json")
        file.writeText(json)
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("Calm ports screen", json))
        "Copied (${json.length / 1024} KB) and saved ${file.name}" + if (hideText) ", text hidden" else ", full text"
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

    private fun mask(node: UiNode): UiNode = node.copy(
        text = node.text?.let(::mask),
        description = node.description?.let(::mask),
        hint = node.hint?.let(::mask),
        children = node.children.map(::mask),
    )
}
