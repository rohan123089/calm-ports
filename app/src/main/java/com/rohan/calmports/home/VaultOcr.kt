package com.rohan.calmports.home

import java.util.Locale

/**
 * Pure Kotlin helpers for indexing and previewing OCR / text files inside the Kula vault.
 */
object VaultOcr {
    private val SUPPORTED_EXT = setOf("md", "txt", "ocr", "json")
    private val SKIP_DIRS = setOf("todo", "inbox", ".obsidian", ".trash", ".git", ".sync")
    private val SIDECAR_SUFFIXES = listOf(".ocr.txt", ".ocr.md", ".ocr.json", ".ocr")
    private val MULTI_SPACE = Regex("\\s+")
    private val JSON_TEXT_FIELD = Regex(""""(?:text|ocr|content|body|transcript)"\s*:\s*"((?:\\.|[^"\\])*)"""")
    private val FRONTMATTER = Regex("""\A---\r?\n.*?\r?\n---\r?\n?""", RegexOption.DOT_MATCHES_ALL)

    const val MAX_INDEX_TEXT_CHARS = 16_000
    const val MAX_FILE_BYTES = 64 * 1024

    fun shouldSkipDir(name: String): Boolean =
        name.startsWith('.') || name.lowercase(Locale.ROOT) in SKIP_DIRS

    fun isCandidateFile(name: String): Boolean {
        if (name.startsWith('.') || name.startsWith('_')) return false
        val lower = name.lowercase(Locale.ROOT)
        if (lower.endsWith(".ocr.json")) return true
        val ext = lower.substringAfterLast('.', "")
        if (ext == "json") return "ocr" in lower
        return ext in SUPPORTED_EXT
    }

    /** Strips optional `.ocr.*` suffix to guess a paired PDF/image base name. */
    fun pairedBaseName(name: String): String? {
        val lower = name.lowercase(Locale.ROOT)
        for (suffix in SIDECAR_SUFFIXES) {
            if (lower.endsWith(suffix)) {
                return name.dropLast(suffix.length).takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    /** Extracts clean plain text from `.md`, `.txt`, `.ocr`, or `.ocr.json` files. */
    fun extractText(fileName: String, raw: String): String {
        val lower = fileName.lowercase(Locale.ROOT)
        val cleaned = when {
            lower.endsWith(".json") -> {
                val matches = JSON_TEXT_FIELD.findAll(raw).map { unescapeJson(it.groupValues[1]) }.toList()
                if (matches.isNotEmpty()) matches.joinToString("\n") else ""
            }
            lower.endsWith(".md") -> raw.replace(FRONTMATTER, "")
            else -> raw
        }
        return cleaned.trim().take(MAX_INDEX_TEXT_CHARS)
    }

    /** Clean title from filename, stripping OCR/text extensions. */
    fun displayTitle(fileName: String): String {
        val base = pairedBaseName(fileName) ?: fileName.substringBeforeLast('.', fileName)
        return base.replace('_', ' ').trim().ifEmpty { fileName }
    }

    /** Returns a compact single-line snippet centered around the first match of [query]. */
    fun snippet(text: String, query: String, radius: Int = 55): String {
        val flat = text.replace(MULTI_SPACE, " ").trim()
        if (flat.isEmpty()) return ""
        val terms = query.trim().lowercase(Locale.ROOT).split(MULTI_SPACE).filter { it.isNotEmpty() }
        val lower = flat.lowercase(Locale.ROOT)
        val matchIdx = terms.firstNotNullOfOrNull { t -> lower.indexOf(t).takeIf { it >= 0 } }
            ?: return flat.take(radius * 2)
        val start = (matchIdx - radius).coerceAtLeast(0)
        val end = (matchIdx + radius).coerceAtMost(flat.length)
        val prefix = if (start > 0) "\u2026" else ""
        val suffix = if (end < flat.length) "\u2026" else ""
        return prefix + flat.substring(start, end).trim() + suffix
    }

    private fun unescapeJson(s: String): String {
        if ('\\' !in s) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i++]
            if (c == '\\' && i < s.length) {
                when (val esc = s[i++]) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (i + 4 <= s.length) {
                            s.substring(i, i + 4).toIntOrNull(16)?.let { sb.append(it.toChar()) }
                            i += 4
                        }
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(c)
            }
        }
        return sb.toString()
    }
}
