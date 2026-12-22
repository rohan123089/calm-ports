package com.rohan.calmports.home

import com.rohan.calmports.kula.CaptureFormat
import org.junit.Assert.*
import org.junit.Test
import java.time.OffsetDateTime

class CaptureShapeTest {
    @Test fun linkAndListAreGuessed() {
        assertEquals("link", CaptureFormat.guessKind("https://example.com/a"))
        assertEquals("list", CaptureFormat.guessKind("- [ ] milk\n- [ ] eggs"))
        assertEquals("note", CaptureFormat.guessKind("poster idea"))
    }

    @Test fun captureFileHasKulaFrontmatter() {
        val now = OffsetDateTime.parse("2026-12-21T09:00:00+10:00")
        val t = CaptureFormat.captureNoteText("read this", source = "calm-ports", kind = "note", why = "for essay", now = now)
        assertTrue(t.contains("type: capture"))
        assertTrue(t.contains("source: calm-ports"))
        assertTrue(t.contains("why: \"for essay\""))
        assertTrue(CaptureFormat.captureRelPath("read this", "calm-ports", now).startsWith("Inbox/"))
    }

    @Test fun linkCapturePutsWhyInBodyWithoutFrontmatterKey() {
        val now = OffsetDateTime.parse("2026-12-21T09:00:00+10:00")
        val url = "https://example.com/article"
        val why = "good reference for essay"
        val body = CaptureFormat.addBody(url, why, kind = "link")
        val note = CaptureFormat.captureNoteText(
            body = body,
            source = "calm-ports",
            kind = "link",
            url = url,
            why = why,
            now = now,
        )
        assertFalse(note.contains("\nwhy:"))
        assertTrue(note.contains("$url\n\n$why"))
    }
}
