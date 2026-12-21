package com.rohan.calmports.vault

import com.rohan.calmports.kula.CaptureFormat
import com.rohan.calmports.kula.Frontmatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime
import java.time.ZoneOffset

class VaultLogicTest {
    private val fixedNow = OffsetDateTime.of(2026, 4, 15, 10, 30, 0, 0, ZoneOffset.UTC)

    @Test
    fun captureNoteWithBody_linkWithWhy_putsWhyInBodyOnly() {
        val (kind, note) = VaultLogic.captureNoteWithBody(
            body = "  https://example.com/article  ",
            why = "Worth reading later",
            source = "calm-ports",
            now = fixedNow,
        )
        assertEquals("link", kind)
        val (fm, body) = Frontmatter.split(note)
        assertEquals("link", fm["kind"])
        assertEquals("https://example.com/article", fm["url"])
        assertFalse("link captures must not write why: frontmatter", fm.containsKey("why"))
        assertTrue(body.contains("https://example.com/article\n\nWorth reading later"))

        val parsed = CaptureFormat.parseCaptureItem(note)
        assertEquals("Worth reading later", parsed.why)
    }

    @Test
    fun captureNoteWithBody_noteWithWhy_putsWhyInFrontmatter() {
        val (kind, note) = VaultLogic.captureNoteWithBody(
            body = "Call dentist about cleaning",
            why = "Follow up from last week",
            source = "calm-ports",
            now = fixedNow,
        )
        assertEquals("note", kind)
        val (fm, body) = Frontmatter.split(note)
        assertEquals("note", fm["kind"])
        assertEquals("Follow up from last week", fm["why"])
        assertEquals("Call dentist about cleaning", body.trim())
    }

    @Test
    fun captureNoteWithBody_withLabels_writesLabelsFrontmatter() {
        val (_, note) = VaultLogic.captureNoteWithBody(
            body = "Idea for weekend trip",
            why = "",
            source = "calm-ports",
            labels = listOf("travel", "ideas"),
            now = fixedNow,
        )
        assertTrue(note.contains("labels: [travel, ideas]"))
        val (fm, _) = Frontmatter.split(note)
        assertEquals(listOf("travel", "ideas"), Frontmatter.parseList(fm["labels"]))
    }

    @Test
    fun uniqueRelPath_handlesNoAndMultipleCollisions() {
        val base = "Inbox/2026-04-15-1030-calm-ports-hello.md"
        assertEquals(base, VaultLogic.uniqueRelPath(base) { false })

        val oneTaken = setOf(base)
        assertEquals(
            "Inbox/2026-04-15-1030-calm-ports-hello-2.md",
            VaultLogic.uniqueRelPath(base) { it in oneTaken },
        )

        val threeTaken = setOf(
            base,
            "Inbox/2026-04-15-1030-calm-ports-hello-2.md",
            "Inbox/2026-04-15-1030-calm-ports-hello-3.md",
        )
        assertEquals(
            "Inbox/2026-04-15-1030-calm-ports-hello-4.md",
            VaultLogic.uniqueRelPath(base) { it in threeTaken },
        )
    }

    @Test
    fun appendLineSafely_handlesNullAndTrailingNewline() {
        assertEquals(
            "---\ntype: todo\n---\n\n- [ ] Buy milk\n",
            VaultLogic.appendLineSafely(null, "- [ ] Buy milk"),
        )
        assertEquals(
            "---\ntype: todo\n---\n\n- [ ] First\n- [ ] Second\n",
            VaultLogic.appendLineSafely("---\ntype: todo\n---\n\n- [ ] First\n", "- [ ] Second"),
        )
        assertEquals(
            "---\ntype: todo\n---\n\n- [ ] First\n- [ ] Second\n",
            VaultLogic.appendLineSafely("---\ntype: todo\n---\n\n- [ ] First", "- [ ] Second"),
        )
    }

    @Test
    fun parseLabels_trimsDropsBlanksAndDeduplicates() {
        assertEquals(
            listOf("work", "reading", "urgent"),
            VaultLogic.parseLabels(" work , , reading,work ,  , urgent , reading "),
        )
        assertEquals(emptyList<String>(), VaultLogic.parseLabels("  , , "))
    }
}
