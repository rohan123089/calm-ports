package com.rohan.calmports.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LinkFinderTest {
    private fun urls(text: String, bare: Boolean = true) = LinkFinder.find(text, bare).map { it.url }

    @Test fun fullAddresses() {
        assertEquals(listOf("https://a.org/x?y=1&z=2#top"), urls("see https://a.org/x?y=1&z=2#top."))
        assertEquals(listOf("https://a.org", "http://b.org/c"), urls("(https://a.org), http://b.org/c!"))
        assertEquals(listOf("https://en.wikipedia.org/wiki/Gait_(human)"), urls("(https://en.wikipedia.org/wiki/Gait_(human))"))
        assertEquals(listOf("https://youtu.be/ab_c_"), urls("https://youtu.be/ab_c_"))
        assertEquals(listOf("https://www.a.org/b"), urls("www.a.org/b"))
        assertEquals(listOf("https://A.org/B"), urls("Https://A.org/B"))
    }

    @Test fun theWordsAroundItStayWords() {
        val text = "Menu: https://a.org/m, ok?"
        val link = LinkFinder.find(text).single()
        assertEquals("https://a.org/m", text.substring(link.start, link.end))
        assertEquals(listOf("https://a.org/m"), urls("[menu](https://a.org/m) then"))
        assertEquals(listOf("https://a.org", "https://a.org"), urls("[https://a.org](https://a.org)"))
    }

    @Test fun addressesWithoutHttps() {
        assertEquals(listOf("https://partiful.com/e/abc"), urls("rsvp partiful.com/e/abc!"))
        assertEquals(listOf("https://example.com"), urls("it's on example.com."))
        assertEquals(listOf("https://youtu.be/abc"), urls("youtu.be/abc"))
        assertEquals(listOf("https://bbc.co.uk/news"), urls("bbc.co.uk/news"))
        assertEquals(emptyList<String>(), urls("example.com and partiful.com/e/abc", bare = false))
        assertEquals(listOf("https://a.org"), urls("example.com https://a.org", bare = false))
    }

    @Test fun notLinks() {
        listOf(
            "rohan@example.com", "first.last@school.edu", "thanks.me too", "e.g. this", "3.5 mg", "notes.md", "10.30", "https://", "www.", "Wait...what",
            "https://example.com/clinic/vol\u2026", "example.com/clinic/vol\u2026", "", "example.company",
        ).forEach { assertEquals(it, emptyList<String>(), urls(it)) }
    }
}
