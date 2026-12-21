package com.rohan.calmports.kula

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime
import java.time.ZoneOffset

class CaptureFormatTest {

    private val fixedNow = OffsetDateTime.of(2026, 12, 21, 9, 5, 30, 0, ZoneOffset.ofHours(5))

    @Test
    fun extractUrlValidAndInvalid() {
        assertEquals("https://example.com/path?a=1", CaptureFormat.extractUrl("  https://example.com/path?a=1  "))
        assertEquals("http://example.org", CaptureFormat.extractUrl("http://example.org"))
        assertEquals("", CaptureFormat.extractUrl("just a note"))
        assertEquals("", CaptureFormat.extractUrl("ftp://example.com/file"))
        assertEquals("", CaptureFormat.extractUrl("mailto:user@example.com"))
        assertEquals("", CaptureFormat.extractUrl("http://"))
        assertEquals("", CaptureFormat.extractUrl("check out https://example.com"))
        assertEquals("", CaptureFormat.extractUrl("https://example.com extra"))
    }

    @Test
    fun guessKindClassifiesNoteLinkAndList() {
        assertEquals("link", CaptureFormat.guessKind("https://example.com/article"))
        assertEquals("list", CaptureFormat.guessKind("- [ ] milk\n- [x] bread"))
        assertEquals("list", CaptureFormat.guessKind("Groceries\n* [X] eggs"))
        assertEquals("note", CaptureFormat.guessKind("A quick thought about ports"))
        assertEquals("note", CaptureFormat.guessKind("Read https://example.com later"))
    }

    @Test
    fun captureSlugHandlesUrlsReservedNamesLengthAndFallback() {
        assertEquals("examplecom-docs-page", CaptureFormat.captureSlug("https://www.example.com/docs/page"))
        assertEquals("exampleorg-item", CaptureFormat.captureSlug("http://example.org/item"))
        assertEquals("_con", CaptureFormat.captureSlug("CON"))
        assertEquals("_prn", CaptureFormat.captureSlug("prn"))
        assertEquals("_aux", CaptureFormat.captureSlug("aux"))
        assertEquals("_nul", CaptureFormat.captureSlug("nul"))
        assertEquals("_com1", CaptureFormat.captureSlug("com1"))
        assertEquals("_lpt9", CaptureFormat.captureSlug("LPT9"))
        assertEquals("capture", CaptureFormat.captureSlug(""))
        assertEquals("capture", CaptureFormat.captureSlug("   !!! ???   "))
        assertEquals("first-line", CaptureFormat.captureSlug("\n  \r\nFirst line!\r\nSecond line"))

        val longText = "alpha beta gamma delta epsilon zeta eta theta iota"
        val slugDefault = CaptureFormat.captureSlug(longText)
        assertTrue(slugDefault.length <= 40)
        assertFalse(slugDefault.endsWith("-"))

        val slugShort = CaptureFormat.captureSlug("hello-world-again", max = 6)
        assertEquals("hello", slugShort)
    }

    @Test
    fun sanitizeDeviceTagNormalizesTruncatesAndFallsBack() {
        assertEquals("pixel-9_pro", CaptureFormat.sanitizeDeviceTag("Pixel 9_Pro!"))
        assertEquals("phone", CaptureFormat.sanitizeDeviceTag(""))
        assertEquals("phone", CaptureFormat.sanitizeDeviceTag("!!!---!!!"))
        val longTag = CaptureFormat.sanitizeDeviceTag("abcdefghijklmnopqrstuv")
        assertEquals(16, longTag.length)
        assertEquals("abcdefghijklmnop", longTag)
    }

    @Test
    fun captureRelPathUsesStampSanitizedDeviceAndSlug() {
        assertEquals(
            "Inbox/2026-12-21-0905-my-phone-hello-world.md",
            CaptureFormat.captureRelPath("Hello World!", "My Phone!", fixedNow),
        )
    }

    @Test
    fun addBodyAndCaptureNoteTextHandleLinkVsNoteAndLabels() {
        val linkWhy = "Worth  reading\nfor   sync design"
        val linkBody = CaptureFormat.addBody("https://example.com/sync", linkWhy, "link")
        assertEquals("https://example.com/sync\n\nWorth reading for sync design", linkBody)

        val linkNote = CaptureFormat.captureNoteText(
            body = linkBody,
            kind = "link",
            url = "https://example.com/sync",
            why = linkWhy,
            labels = listOf("sync", "read later"),
            preview = mapOf("title" to "Sync Design", "site" to "example.com"),
            now = fixedNow,
        )
        assertTrue(linkNote.contains("kind: link"))
        assertTrue(linkNote.contains("url: \"https://example.com/sync\""))
        assertFalse(linkNote.contains("\nwhy:"))
        assertTrue(linkNote.contains("labels: [sync, \"read later\"]"))
        assertTrue(linkNote.contains("title: \"Sync Design\""))
        assertTrue(linkNote.contains("site: example.com"))
        assertTrue(linkNote.contains("https://example.com/sync\n\nWorth reading for sync design"))

        val noteBody = CaptureFormat.addBody("Idea text", "Because  it matters", "note")
        assertEquals("Idea text", noteBody)

        val plainNote = CaptureFormat.captureNoteText(
            body = noteBody,
            kind = "note",
            why = "Because  it matters",
            labels = listOf("ideas", "work"),
            now = fixedNow,
        )
        assertTrue(plainNote.contains("kind: note"))
        assertTrue(plainNote.contains("why: \"Because it matters\""))
        assertTrue(plainNote.contains("labels: [ideas, work]"))
        assertTrue(plainNote.contains("\n\nIdea text\n"))
    }

    @Test
    fun parseCaptureItemRoundTripsNoteAndLink() {
        val noteText = CaptureFormat.captureNoteText(
            body = "# Heading\nBody second line\nThird line",
            source = "satchel",
            kind = "note",
            why = "Remember this",
            labels = listOf("alpha", "beta gamma"),
            now = fixedNow,
        )
        val parsedNote = CaptureFormat.parseCaptureItem(noteText, "Inbox/2026-12-21-0905-phone-heading.md")
        assertEquals("Heading", parsedNote.title)
        assertEquals("Body second line Third line", parsedNote.preview)
        assertEquals("note", parsedNote.kind)
        assertEquals("satchel", parsedNote.source)
        assertEquals("", parsedNote.url)
        assertEquals("2026-12-21T09:05:30+05:00", parsedNote.created)
        assertEquals("new", parsedNote.status)
        assertEquals("Remember this", parsedNote.why)
        assertEquals(listOf("alpha", "beta gamma"), parsedNote.labels)
        assertEquals("# Heading\nBody second line\nThird line", parsedNote.body)

        val linkBody = CaptureFormat.addBody("https://example.com/post", "Great breakdown", "link")
        val linkText = CaptureFormat.captureNoteText(
            body = linkBody,
            kind = "link",
            url = "https://example.com/post",
            why = "Great breakdown",
            labels = listOf("reading"),
            preview = mapOf(
                "title" to "A Great Post",
                "description" to "Summary here",
                "site" to "example.com",
                "image" to "https://example.com/img.png",
            ),
            now = fixedNow,
        )
        val parsedLink = CaptureFormat.parseCaptureItem(linkText, "Inbox/2026-12-21-0905-phone-examplecom-post.md")
        assertEquals("A Great Post", parsedLink.title)
        assertEquals("link", parsedLink.kind)
        assertEquals("https://example.com/post", parsedLink.url)
        assertEquals("Great breakdown", parsedLink.why)
        assertEquals(listOf("reading"), parsedLink.labels)
        assertEquals("Summary here", parsedLink.description)
        assertEquals("example.com", parsedLink.site)
        assertEquals("https://example.com/img.png", parsedLink.image)
    }

    @Test
    fun parseCaptureItemFallsBackToStemAndTruncatesLongTitle() {
        val emptyBody = CaptureFormat.parseCaptureItem("---\nkind: note\n---\n\n", "Inbox/my-stem.md")
        assertEquals("my-stem", emptyBody.title)

        val longLine = "x".repeat(120)
        val truncated = CaptureFormat.parseCaptureItem(longLine, "Inbox/long.md")
        assertEquals(90, truncated.title.length)
        assertTrue(truncated.title.endsWith("…"))
    }
}
