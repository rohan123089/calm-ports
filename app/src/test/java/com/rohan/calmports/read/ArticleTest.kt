package com.rohan.calmports.read

import com.rohan.calmports.vault.VaultLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleTest {
    private val url = "https://www.smallpaper.org/2026/03/14/why-the-river-turned-green"
    private val long = "The river was green again on Saturday, and nobody on the bridge seemed surprised by it at all. ".repeat(8).trim()
    private fun page(inside: String, head: String = "") = """
        <html><head><title>Small Paper</title><meta property="og:title" content="Why the river turned green"><meta name="author" content="By A. Writer">$head
        <script>var p = "<p>not this one, it is only code</p>";</script></head><body>
        <nav><ul><li><a href="/">Home</a></li></ul></nav><header><p><a href="/x">Subscribe to the paper today and save</a></p></header>
        <article><ul><li><a href="#">Share</a></li></ul>$inside</article><footer><p>All rights reserved by the paper.</p></footer></body></html>"""

    @Test fun keepsTheWritingAndNothingElse() {
        val a = ArticleText.read(page(
            "<p>$long</p><aside><p>Sign up for our newsletter, it is good.</p></aside><h2>The dye</h2><p>It&rsquo;s <b>orange</b> at first &amp; then turns.</p>" +
                "<article class=\"card\"><p><a href=\"/other\">Another story you might like to read next</a></p></article><ul><li>One thing</li><li>Two things</li></ul><p>Advertisement</p><p>$long</p><p>That was the end of it.</p><h2>More from us</h2>",
        ), url)
        assertEquals("Why the river turned green", a.title)
        assertEquals("A. Writer", a.byline)
        assertEquals("smallpaper.org", a.site)
        assertEquals("$long\n\n## The dye\n\nIt’s orange at first & then turns.\n\n- One thing\n- Two things\n\nThat was the end of it.", a.markdown)
        assertTrue(a.readable)
        assertFalse(a.locked)
    }

    @Test fun aSubscribersPageKeepsOnlyItsOpening() {
        val paras = (1..9).joinToString("") { "<p>This is paragraph number $it of a story for subscribers.</p>" }
        val a = ArticleText.read(page(paras, "<script type=\"application/ld+json\">{\"isAccessibleForFree\": false}</script>"), url)
        assertTrue(a.locked)
        assertTrue(a.markdown.contains("number 3"))
        assertFalse(a.markdown.contains("number 4"))
        assertTrue(VaultLogic.reading(VaultLogic.savedPageNote(url, a).second).detail.contains("subscribers"))
    }

    @Test fun pagesWithNothingToReadSaySo() {
        assertFalse(ArticleText.read("", url).readable)
        assertFalse(ArticleText.read("<html><body><div id=root></div><script>x</script></body></html>", url).readable)
        assertFalse(Links.page("https://www.instagram.com/reel/abc/"))
        assertTrue(Links.page(url))
        ArticleText.read("<p>".repeat(20_000) + "<article>".repeat(5_000), url)
    }

    @Test fun aSavedPageReadsBackFromEitherApp() {
        val (rel, note) = VaultLogic.savedPageNote(url, Article("Green: a river", "smallpaper.org", "A. Writer", long, false))
        assertTrue(rel.startsWith("Saved/") && rel.endsWith("-calm-ports-green-a-river.md"))
        val back = VaultLogic.reading(note)
        assertEquals("Green: a river", back.title)
        assertEquals(long, back.body)
        assertEquals("A. Writer, smallpaper.org, 1 min", back.detail)
        val satchel = "---\ntype: saved-page\nurl: $url\ntitle: River\nsite: www.smallpaper.org\n---\n\nRiver\n\n# River\n\nIt was green.\n"
        assertEquals(Reading("River", "smallpaper.org, 1 min", "It was green."), VaultLogic.reading(satchel))
    }
}
