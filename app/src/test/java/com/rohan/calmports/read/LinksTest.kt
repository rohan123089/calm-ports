package com.rohan.calmports.read

import com.rohan.calmports.vault.VaultLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinksTest {
    private val reel = "https://www.instagram.com/reel/AbC_12-x/?igsh=one=="
    private val today = "2026-12-21"

    @Test fun aBareInstagramLinkGetsAPlainName() {
        val e = ReadList.parse(ReadList.lineFor(reel, today = today)).single()
        assertTrue(Links.isBare(e.title, e.url))
        assertEquals("Instagram reel", Links.merge(listOf(e), emptyList()).single().name)
        assertEquals("Instagram post", Links.plainName("https://instagram.com/some.one/p/AbC/"))
        assertEquals("Page on example.com", Links.plainName("https://www.example.com/a"))
        val long = "https://example.com/" + "a".repeat(90)
        assertTrue(Links.isBare(ReadList.shortUrl(long), long))
        assertTrue(Links.isBare(long, long))
        assertFalse(Links.isBare("Heart failure", long))
    }

    @Test fun yourOwnWordsAroundALinkAreNotAShare() {
        assertEquals("", Links.shared("ask Sam about https://example.com/dal"))
        assertEquals("", Links.shared("https://share.google/a and https://share.google/b"))
        assertEquals("", Links.shared("https://share.google/a is the one for mum"))
        assertEquals("https://example.com/dal", Links.shared("https://example.com/dal"))
        assertEquals("https://youtu.be/abcdefghijk?si=x", Links.shared("Dal https://youtu.be/abcdefghijk?si=x"))
    }

    @Test fun pagesSayWhatTheyAre() {
        assertEquals("A slow dal & rice.", Links.aboutIn("<meta name=\"description\" content=\"A slow dal &amp; rice.\">"))
        assertEquals("best dal in town", Links.aboutIn("<meta property=\"og:description\" content=\"1,204 likes, 33 comments - asha.cooks on December 1, 2026: &quot;best dal in town&quot;\">"))
        assertEquals("", Links.titleIn("<title>Login \u2022 Instagram</title>"))
        assertEquals("", Links.titleIn("<title>Google Search</title>"))
        assertEquals(Links.Face("best dal", "Asha"), Links.face("Asha on Instagram: \u201Cbest dal\u201D"))
        assertEquals("Notes for Monday", Links.face("Notes for Monday").title)
    }

    @Test fun wordsPickAGroupOnlyWhenTheyAgree() {
        assertEquals(LinkGroup.Recipe, Links.guess("chana masala recipe"))
        assertEquals(LinkGroup.Place, Links.guess("Best cafes in Chicago"))
        assertEquals(LinkGroup.Study, Links.guess("Anki tips for COMLEX"))
        assertNull(Links.guess("restaurant style curry recipe from this restaurant"))
        assertNull(Links.guess(""))
        assertNull(Links.guess("this made me laugh"))
    }

    @Test fun theSamePostSavedTwiceIsOneLink() {
        val e = ReadList.parse(ReadList.lineFor(reel, today = today)).single()
        val card = SavedLink("https://instagram.com/reel/AbC_12-x/?igsh=two", "dal recipe", "dal recipe", added = today, cards = listOf("Inbox/a.md"))
        val one = Links.merge(listOf(e), listOf(card, card.copy(cards = listOf("Inbox/b.md")))).single()
        assertEquals("dal recipe", one.name)
        assertEquals(LinkGroup.Recipe, one.group)
        assertEquals(listOf("Inbox/a.md", "Inbox/b.md"), one.cards)
        assertEquals(emptyList<SavedLink>(), Links.merge(listOf(e.copy(done = true)), listOf(card)))
        assertEquals(emptyList<SavedLink>(), Links.merge(emptyList(), listOf(card.copy(mark = Links.LET_GO))))
    }

    @Test fun sortingChangesOnlyThatLineAndCanBeUndone() {
        val note = "# Mine\r\n- [ ] [reel](https://www.instagram.com/reel/AbC_12-x/) ➕ 2026-12-21\r\n- [ ] Robbins #study chapter\r\n"
        val sorted = ReadList.mark(note, reel, "recipe")!!
        assertEquals("# Mine\r\n- [ ] [reel](https://www.instagram.com/reel/AbC_12-x/) #recipe ➕ 2026-12-21\r\n- [ ] Robbins #study chapter\r\n", sorted)
        assertEquals(listOf("recipe", ""), ReadList.parse(sorted).map { it.mark })
        assertTrue(ReadList.mark(sorted, reel, "place")!!.contains(") #place ➕"))
        assertEquals(note, ReadList.mark(sorted, reel, null))
        val gone = ReadList.mark(sorted, reel, Links.LET_GO)!!
        assertTrue(ReadList.parse(gone).first().done)
        assertEquals(note, ReadList.mark(gone, reel, null))
        assertNull(ReadList.mark(note, "https://example.com", "recipe"))
        assertNull(ReadList.mark("- [x] [read](https://example.com)", "https://example.com", null))
    }

    @Test fun handWrittenLinesKeepTheirWords() {
        val out = ReadList.mark("* [ ] the paper https://x.org/p ➕ 2026-12-01", "https://x.org/p", "study")!!
        assertEquals("- [ ] [the paper](https://x.org/p) #study ➕ 2026-12-01", out)
        val kept = ReadList.mark("- [ ] [Dal](https://x.org/p) from mum ➕ 2026-12-01", "https://x.org/p", "recipe", "Dal [best]")!!
        assertEquals("- [ ] [Dal (best)](https://x.org/p) #recipe from mum ➕ 2026-12-01", kept)
        val bare = ReadList.mark("- [ ] https://x.org/p", "https://x.org/p", "idea")!!
        assertEquals("- [ ] [x.org/p](https://x.org/p) #idea", bare)
        assertTrue(Links.isBare(ReadList.parse(bare).single().title, "https://x.org/p"))
    }

    @Test fun embedsHoldOnlyThePostsOwnCode() {
        val html = Links.embed("$reel\"><script>bad()</script>")!!
        assertTrue(html.contains("https://www.instagram.com/reel/AbC_12-x/\""))
        assertFalse(html.contains("bad()"))
        assertFalse(html.contains("igsh"))
        assertTrue(Links.embed("https://www.youtube.com/watch?app=x&v=abcdefghijk")!!.contains("/embed/abcdefghijk"))
        assertNull(Links.embed("https://example.com/reel/abc"))
        assertNull(Links.embed("https://evil.com/?u=https://www.instagram.com/reel/abc"))
        assertTrue(Links.closed(reel))
        assertFalse(Links.closed("https://notinstagram.com/p/a"))
    }

    @Test fun pageTitles() {
        assertEquals("Tom's dal & rice", Links.titleIn("<title>x</title><meta content=\"Tom&#39;s dal &amp; rice\" property=\"og:title\">"))
        assertEquals("Plain page", Links.titleIn("<TITLE>\n Plain  page </TITLE>"))
        assertEquals("", Links.titleIn("<title>Just a moment...</title>"))
        assertEquals("", Links.titleIn(""))
    }

    @Test fun inboxCardsGetALabelAndLoseNothing() {
        val card = "---\ntype: capture\nkind: link\nurl: \"$reel\"\nlabels: [instagram, place]\nmine: x\n---\n\n$reel\n\nfor sunday\n"
        val out = VaultLogic.sortCard(card, Links.marks, "recipe", "Dal: easy")
        assertEquals(card.replace("[instagram, place]", "[instagram, recipe]").replace("mine: x\n", "mine: x\ntitle: \"Dal: easy\"\n"), out)
        assertEquals(card, VaultLogic.sortCard(card, Links.marks, "place", null))
        val block = card.replace("labels: [instagram, place]\n", "labels:\n  - instagram\n  - place\n")
        assertEquals(card.replace("[instagram, place]", "[instagram, study]"), VaultLogic.sortCard(block, Links.marks, "study", ""))
    }

    @Test fun newspaperLinksAreNamedAndGroupedWithoutAsking() {
        val nyt = "https://www.nytimes.com/2026/12/27/health/flu-season-is-early.html?smid=nytcore-android-share"
        val e = ReadList.parse(ReadList.lineFor(nyt, today = today)).single()
        val link = Links.merge(listOf(e), emptyList()).single()
        assertEquals("Flu season is early", link.name)
        assertFalse(link.named)
        assertEquals(LinkGroup.Article, link.group)
        fun group(url: String, words: String = "") = Links.guess(words, url)
        assertEquals(LinkGroup.Article, group("https://someone.substack.com/p/on-walking"))
        assertEquals(LinkGroup.Article, group("https://smallpaper.org/why-the-river-turned-green-1234567"))
        assertEquals(LinkGroup.Recipe, group("https://cooking.nytimes.com/recipes/1015819-chocolate-chip-cookies"))
        assertEquals(LinkGroup.Study, group("https://pubmed.ncbi.nlm.nih.gov/12345678/"))
        assertEquals(LinkGroup.Place, group("https://maps.app.goo.gl/abcDEF"))
        assertNull(group("https://www.reddit.com/r/medicalschool/comments/abc/what_i_wish_i_knew/"))
        assertNull(group("https://example.com/"))
        assertNull(group(reel))
        assertEquals("Why the river turned green", Links.slugName("https://smallpaper.org/why-the-river-turned-green-1234567"))
        assertEquals("", Links.slugName("https://example.com/a-b"))
    }

    @Test fun wrappedTypedAndTrackedLinks() {
        assertEquals("https://example.com/a?b=1", Links.unwrap("https://www.google.com/url?sa=t&url=https%3A%2F%2Fexample.com%2Fa%3Fb%3D1&ved=x"))
        assertEquals("https://example.com/", Links.unwrap("https://l.instagram.com/?u=https%3A%2F%2Fexample.com%2F&e=x"))
        assertEquals("https://example.com/a", Links.unwrap("https://www.google.com/amp/s/example.com/a"))
        assertEquals("https://www.google.com/url?q=javascript:x", Links.unwrap("https://www.google.com/url?q=javascript:x"))
        assertEquals(Links.key("https://example.com/a?id=2"), Links.key("http://www.example.com/a/?utm_source=x&id=2&fbclid=y".replace("a/?", "a?")))
        assertEquals("https://nytimes.com/2026/a", ReadList.parse(ReadList.lineFor("nytimes.com/2026/a", today = today)).single().url)
        assertEquals("https://www.example.com", ReadList.linkIn("see www.example.com."))
        for (words in listOf("mail me@example.com/x", "and/or", "Robbins ch. 12", "v1.2/3")) assertEquals("", ReadList.linkIn(words))
    }

    @Test fun severalLinksInOneMessageAreAllKept() {
        fun read(text: String) = ReadList.linesFor(text, today = today).map { ReadList.parse(it).single() }.map { it.title to it.url }
        assertEquals(
            listOf("Flu piece" to "https://a.com/1", "Dal" to "https://b.com/2"),
            read("Flu piece: https://a.com/1\n- Dal https://b.com/2"),
        )
        assertEquals(listOf("One" to "https://a.com/1", "Two" to "https://b.com/2"), read("https://a.com/1 One\nhttps://b.com/2 Two"))
        assertEquals(1, read("https://a.com/1 https://a.com/1").size)
        val note = ReadList.add(null, ReadList.lineFor("https://a.com/1?utm_source=x", today = today)!!)
        assertEquals(note, ReadList.add(note, ReadList.lineFor("https://a.com/1", today = today)!!))
    }

    @Test fun satchelsPlacesLabelIsTheSameGroup() {
        assertEquals(LinkGroup.Place, SavedLink(reel, "", "", mark = "places").group)
        assertEquals("---\nlabels: [recipe]\n---\nx", VaultLogic.sortCard("---\nlabels: [places]\n---\nx", Links.marks, "recipe", null))
    }
}
