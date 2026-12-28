package com.rohan.calmports.ui

/** A web address inside some words: where it sits, and the full address to open. */
data class FoundLink(val start: Int, val end: Int, val url: String)

/** Finds the web addresses in a piece of text. Pure text work, unit-tested directly. */
object LinkFinder {
    private const val REST = """[^\s<>"\[\]\u201C\u201D\u00AB\u00BB]"""
    /** Endings that are almost never a missing space after a full stop. */
    private val SURE = setOf("com", "org", "net", "edu", "gov", "io", "ai", "app", "dev", "uk")
    /** Endings that are also words or short codes, so they only count with something after them: youtu.be/abc. */
    private val WITH_PATH = setOf("co", "me", "us", "ca", "au", "de", "fr", "info", "xyz", "ly", "gl", "gg", "be", "tv", "to", "fm")

    private val LINK = Regex(
        """(?<![\w@])(?:(?:https?://|www\.)$REST+)""" +
            """|(?<![\w@./:\-])(?:[a-z0-9](?:[a-z0-9\-]{0,61}[a-z0-9])?\.)+(${(SURE + WITH_PATH).joinToString("|")})(?![\w@\-]|\.\w)([/?#]$REST*)?""",
        RegexOption.IGNORE_CASE,
    )
    private val SCHEME = Regex("^https?://", RegexOption.IGNORE_CASE)

    /** [bare] also finds addresses written without https:// or www, such as partiful.com/e/abc. */
    fun find(text: String, bare: Boolean = true): List<FoundLink> {
        if ('.' !in text) return emptyList()
        return LINK.findAll(text).mapNotNull { m ->
            val ending = m.groupValues[1].lowercase()
            if (ending.isNotEmpty() && (!bare || (ending in WITH_PATH && m.groupValues[2].length < 2))) return@mapNotNull null
            // The app cut this one short, so it would open the wrong page.
            if ('\u2026' in m.value) return@mapNotNull null
            val shown = trim(m.value)
            val address = shown.replace(SCHEME, "")
            val host = address.substringBefore('/').substringBefore('?').substringBefore('#')
            if ('.' !in host.trim('.') || host.equals("www", ignoreCase = true)) return@mapNotNull null
            // Android only knows the scheme in small letters, and keyboards like to write Https.
            val scheme = SCHEME.find(shown)?.value?.lowercase() ?: "https://"
            FoundLink(m.range.first, m.range.first + shown.length, scheme + address)
        }.toList()
    }

    /** Drops the punctuation of the sentence around it. A closing bracket stays if the address opened it. */
    private fun trim(raw: String): String {
        var s = raw
        while (s.isNotEmpty()) {
            val last = s.last()
            val drop = last in ".,;:!?'*\u2019" || (last == ')' && s.count { it == ')' } > s.count { it == '(' })
            if (!drop) break
            s = s.dropLast(1)
        }
        return s
    }
}
