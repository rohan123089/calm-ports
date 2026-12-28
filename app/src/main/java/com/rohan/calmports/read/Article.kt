package com.rohan.calmports.read

/**
 * A web page with everything but the writing taken away, as Markdown.
 * [locked] pages are ones the site says are for its subscribers: only their opening is kept.
 */
data class Article(val title: String, val site: String, val byline: String, val markdown: String, val locked: Boolean) {
    val words: Int get() = markdown.split(Regex("\\s+")).count { it.isNotEmpty() }
    /** False for a video page, an index or a page drawn by script: nothing to read here. */
    val readable: Boolean get() = locked || words >= 120
}

/** Pure text work on a page's HTML, unit-tested directly. */
object ArticleText {
    private val I = RegexOption.IGNORE_CASE
    private val NOISE = listOf("script", "style", "noscript", "template", "svg", "nav", "footer", "aside", "form", "button", "figure", "iframe", "select", "dialog")
    private val OPENS = NOISE.associateWith { Regex("<$it(?=[\\s>/])", I) }
    private val BLOCK = Regex("<(p|h2|h3|h4|li|blockquote|pre)(?=[\\s>])([^>]*)>", I)
    private val LINK = Regex("<a\\b[^>]*>([\\s\\S]*?)</a>", I)
    private val TAG = Regex("<[^>]+>")
    private val LOCKED = Regex("\"isAccessibleForFree\"\\s*:\\s*\"?false", I)
    private val JUNK = Regex("^(advertisement|sign up|subscribe|read more|related|share this|follow us|continue reading|skip advertisement|listen to this article|supported by|see also|most popular|newsletter|copyright|©|all rights reserved)\\b", I)
    private val HIDDEN = Regex("class\\s*=\\s*[\"'][^\"']*\\b(caption|credit|promo|newsletter|related|share|byline|comment|cookie|breadcrumb|toc)", I)
    private val AUTHOR = Regex("<meta\\b[^>]*\\b(?:name|property)\\s*=\\s*[\"'](?:author|byl)[\"'][^>]*>", I)
    private val CONTENT = Regex("\\bcontent\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", I)

    fun read(html: String, url: String): Article {
        val locked = LOCKED.containsMatchIn(html)
        val title = Links.titleIn(html)
        val by = AUTHOR.find(html)?.value?.let { CONTENT.find(it) }?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }.orEmpty()
        var page = without(html, Regex("<!--"), "-->")
        for (n in NOISE) page = without(page, OPENS.getValue(n), "</$n")
        val all = blocks(inside(page, "article") ?: inside(page, "main") ?: page).ifEmpty { blocks(page) }
        // Lists before the first paragraph are menus, headings after the last one are "more from us".
        val first = all.indexOfFirst { it.first == "p" }
        val last = all.indexOfLast { it.first == "p" || it.first == "li" }
        val body = if (first < 0) emptyList() else all.subList(first, last + 1)
        val kept = if (locked) body.filter { it.first == "p" }.take(3) else body
        return Article(
            title, Links.host(url), if (by.startsWith("http")) "" else plain(by).removePrefix("By ").take(80),
            kept.joinToString("\n\n") { (tag, text) ->
                when (tag) { "h2", "h3", "h4" -> "## $text"; "li" -> "- $text"; "blockquote" -> "> $text"; else -> text }
            }.replace(Regex("(?m)^(- .*)\\n\\n(?=- )"), "$1\n"),
            locked,
        )
    }

    /** Cuts each [open]…[close] out. One pass: a page is never read twice, however broken its tags are. */
    private fun without(page: String, open: Regex, close: String): String {
        val out = StringBuilder(page.length)
        var from = 0
        while (true) {
            val a = open.find(page, from)?.range?.first ?: break
            val b = page.indexOf(close, a, ignoreCase = true)
            if (b < 0) break
            out.append(page, from, a).append(' ')
            from = if (close.endsWith(">")) b + close.length else page.indexOf('>', b).let { if (it < 0) page.length else it + 1 }
        }
        return out.append(page, from, page.length).toString()
    }

    /** From the first opening tag to the last closing one, so an article inside an article is not cut short. */
    private fun inside(page: String, tag: String): String? {
        val a = Regex("<$tag\\b[^>]*>", I).find(page)?.range?.last ?: return null
        val b = page.lastIndexOf("</$tag", ignoreCase = true)
        return if (b > a && b - a > 400) page.substring(a + 1, b) else null
    }

    private fun blocks(part: String): List<Pair<String, String>> {
        val seen = HashSet<String>()
        val unclosed = HashSet<String>()
        var from = 0
        return generateSequence { BLOCK.find(part, from)?.also { from = it.range.last + 1 } }.mapNotNull { m ->
            val tag = m.groupValues[1].lowercase()
            if (tag in unclosed) return@mapNotNull null
            val end = part.indexOf("</$tag", from, ignoreCase = true)
            if (end < 0) { unclosed += tag; return@mapNotNull null }
            val inner = part.substring(from, end)
            from = end
            val text = plain(inner)
            val linked = LINK.findAll(inner).sumOf { plain(it.groupValues[1]).length }
            when {
                text.isEmpty() || JUNK.containsMatchIn(text) && text.length < 160 || HIDDEN.containsMatchIn(m.groupValues[2]) -> null
                // Mostly links means a menu or a list of other stories.
                linked * 10 > text.length * 7 -> null
                tag == "p" && text.length < 25 && text.last() !in ".!?”\":" -> null
                !seen.add(text) -> null
                else -> tag to text
            }
        }.toList()
    }

    private fun plain(s: String) = Links.unescape(TAG.replace(s.replace(Regex("<br\\s*/?>", I), " "), "")).replace(Regex("\\s+"), " ").trim()
}
