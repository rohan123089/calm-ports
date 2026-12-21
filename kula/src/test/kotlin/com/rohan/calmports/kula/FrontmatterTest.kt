package com.rohan.calmports.kula

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrontmatterTest {

    @Test
    fun splitParsesPresentAbsentQuotedAndComments() {
        val text = "---\n" +
            "type: capture # note kind\n" +
            "title: \"Hello \\\"World\\\" \\\\ test # kept\"\n" +
            "single: 'It''s fine # kept'\n" +
            "empty-line\n" +
            "---\n" +
            "Body line 1\nBody line 2"
        val (fm, body) = Frontmatter.split(text)
        assertEquals("capture", fm["type"])
        assertEquals("Hello \"World\" \\ test # kept", fm["title"])
        assertEquals("It's fine # kept", fm["single"])
        assertEquals(3, fm.size)
        assertEquals("Body line 1\nBody line 2", body)

        val plain = "No frontmatter here"
        val (emptyFm, plainBody) = Frontmatter.split(plain)
        assertTrue(emptyFm.isEmpty())
        assertEquals(plain, plainBody)
    }

    @Test
    fun splitSupportsCrlf() {
        val text = "---\r\nkey: value\r\n---\r\nBody"
        val (fm, body) = Frontmatter.split(text)
        assertEquals(mapOf("key" to "value"), fm)
        assertEquals("Body", body)
    }

    @Test
    fun unquoteHandlesQuotesEscapesAndComments() {
        assertEquals("plain", Frontmatter.unquote("  plain  "))
        assertEquals("value", Frontmatter.unquote("value # trailing comment"))
        assertEquals("a \"b\" \\ c", Frontmatter.unquote("\"a \\\"b\\\" \\\\ c\""))
        assertEquals("don't", Frontmatter.unquote("'don''t'"))
    }

    @Test
    fun parseListHandlesBracketListScalarAndEmpty() {
        assertEquals(emptyList<String>(), Frontmatter.parseList(null))
        assertEquals(emptyList<String>(), Frontmatter.parseList(""))
        assertEquals(emptyList<String>(), Frontmatter.parseList("[]"))
        assertEquals(listOf("a", "b", "c"), Frontmatter.parseList("[a, \"b\", 'c']"))
        assertEquals(listOf("single"), Frontmatter.parseList("single # comment"))
    }

    @Test
    fun setFieldsCreatesUpdatesAndAddsKeys() {
        val created = Frontmatter.setFields("Body text", mapOf("type" to "note", "status" to "new"))
        assertEquals("---\ntype: note\nstatus: new\n---\n\nBody text", created)

        val existing = "---\ntype: capture\nstatus: new\n---\n\nHello"
        val updated = Frontmatter.setFields(existing, mapOf("status" to "kept", "kind" to "note"))
        assertEquals("---\ntype: capture\nstatus: kept\nkind: note\n---\n\nHello", updated)
    }

    @Test
    fun appendRoutedHandlesMissingKeyExistingBlockAndNoFrontmatter() {
        val noFm = "Just text"
        assertEquals(noFm, Frontmatter.appendRouted(noFm, "  - todo"))

        val withoutRouted = "---\ntype: capture\nstatus: new\n---\nBody"
        val added = Frontmatter.appendRouted(withoutRouted, "  - todo:1")
        assertEquals("---\ntype: capture\nstatus: new\nrouted:\n  - todo:1\n---\nBody", added)

        val withRouted = "---\ntype: capture\nrouted:\n  - todo:1\nprivacy: open\n---\nBody"
        val appended = Frontmatter.appendRouted(withRouted, "  - reading:2")
        assertEquals(
            "---\ntype: capture\nrouted:\n  - todo:1\n  - reading:2\nprivacy: open\n---\nBody",
            appended,
        )

        val inlineRouted = "---\nrouted: old\n---\nBody"
        val normalized = Frontmatter.appendRouted(inlineRouted, "  - new")
        assertEquals("---\nrouted:\n  - new\n---\nBody", normalized)
    }
}
