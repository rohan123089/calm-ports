// Copied from Kula Satchel (rohan123089/chrome_like_offline_pdf_editor_with_ocr, satchel/format/.../vault/Frontmatter.kt) so Calm ports reads and writes the vault exactly as Kula does.
// Only the package name changed. Keep in step with the original; do not fork the format.
package com.rohan.calmports.kula

/** Small YAML frontmatter helpers shared by capture / Keep / SafeEdit. */
object Frontmatter {
    private val FM = Regex("^---\\r?\\n([\\s\\S]*?)\\r?\\n---[ \\t]*(?:\\r?\\n|$)")

    fun split(text: String): Pair<Map<String, String>, String> {
        val m = FM.find(text) ?: return emptyMap<String, String>() to text
        val props = mutableMapOf<String, String>()
        for (line in m.groupValues[1].lines()) {
            val i = line.indexOf(':')
            if (i <= 0) continue
            val key = line.substring(0, i).trim()
            if (!key.matches(Regex("^[A-Za-z_][\\w-]*$"))) continue
            props[key] = unquote(line.substring(i + 1).trim())
        }
        return props to text.substring(m.range.last + 1)
    }

    fun unquote(raw: String): String {
        val v = raw.trim()
        if (v.length >= 2 && ((v.startsWith('"') && v.endsWith('"')) || (v.startsWith('\'') && v.endsWith('\'')))) {
            return if (v.first() == '"') v.substring(1, v.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
            else v.substring(1, v.length - 1).replace("''", "'")
        }
        return v.replace(Regex("\\s+#.*$"), "")
    }

    fun parseList(raw: String?): List<String> {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty()) return emptyList()
        if (v.startsWith('[') && v.endsWith(']')) {
            val inner = v.substring(1, v.length - 1).trim()
            if (inner.isEmpty()) return emptyList()
            return inner.split(',').map { unquote(it) }.filter { it.isNotEmpty() }
        }
        return listOf(unquote(v))
    }

    fun setFields(text: String, fields: Map<String, String>): String {
        val m = FM.find(text)
        if (m == null) {
            val block = fields.entries.joinToString("\n") { "${it.key}: ${it.value}" }
            return "---\n$block\n---\n\n${text.trimStart()}"
        }
        val lines = m.groupValues[1].lines().toMutableList()
        for ((k, v) in fields) {
            val idx = lines.indexOfFirst { it.startsWith("$k:") }
            val line = "$k: $v"
            if (idx >= 0) lines[idx] = line else lines += line
        }
        val body = text.substring(m.range.last + 1)
        return "---\n${lines.joinToString("\n")}\n---\n$body"
    }

    fun appendRouted(text: String, entry: String): String {
        val m = FM.find(text) ?: return text
        val lines = m.groupValues[1].lines().toMutableList()
        val idx = lines.indexOfFirst { it.trimStart().startsWith("routed:") }
        if (idx < 0) {
            lines += "routed:"
            lines += entry
        } else {
            if (lines[idx].trim() != "routed:") lines[idx] = "routed:"
            var insertAt = idx + 1
            while (insertAt < lines.size && (lines[insertAt].startsWith("  ") || lines[insertAt].startsWith("- ") || lines[insertAt].startsWith("  -"))) {
                insertAt++
            }
            lines.add(insertAt, entry)
        }
        val body = text.substring(m.range.last + 1)
        return "---\n${lines.joinToString("\n")}\n---\n$body"
    }
}
