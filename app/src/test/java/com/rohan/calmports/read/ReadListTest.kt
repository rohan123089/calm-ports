package com.rohan.calmports.read

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadListTest {
    private val today = "2026-12-21"
    private fun entry(line: String) = ReadList.parse(line).single()

    @Test fun sharedPageUsesItsTitle() {
        val line = ReadList.lineFor("https://example.com/a", "Heart failure [review]", today)!!
        assertEquals("- [ ] [Heart failure (review)](https://example.com/a) ➕ 2026-12-21", line)
        assertEquals("Heart failure (review)", entry(line).title)
        assertEquals("https://example.com/a", entry(line).url)
        assertEquals(today, entry(line).added)
    }

    @Test fun bareLinkTextAndNothing() {
        assertEquals("example.com/a", entry(ReadList.lineFor("https://www.example.com/a", today = today)!!).title)
        assertEquals("Robbins chapter 12", entry(ReadList.lineFor("Robbins\n chapter 12", today = today)!!).title)
        assertNull(ReadList.lineFor("  ", today = today))
    }

    @Test fun parenthesesInLinksSurvive() {
        val e = entry(ReadList.lineFor("https://en.wikipedia.org/wiki/Shock_(circulatory)", today = today)!!)
        assertEquals("https://en.wikipedia.org/wiki/Shock_%28circulatory%29", e.url)
    }

    @Test fun fileLinesAndHandWrittenLines() {
        val file = entry(ReadList.fileLine("Read/Files/notes.pdf", "notes.pdf", today))
        assertEquals("Read/Files/notes.pdf", file.file)
        assertEquals("notes.pdf", file.title)
        val hand = entry("* [x] the paper https://x.org/p")
        assertTrue(hand.done)
        assertEquals("the paper", hand.title)
        assertEquals("https://x.org/p", hand.url)
    }

    @Test fun addingKeepsTheNoteAndSkipsAnUnreadDuplicate() {
        val line = ReadList.lineFor("https://x.org", today = today)!!
        val first = ReadList.add(null, line)
        assertTrue(first.startsWith("---\ntype: reading-list\n---"))
        assertEquals(first, ReadList.add(first, line))
        val done = ReadList.setDone(first, ReadList.parse(first).single(), true)
        assertEquals(2, ReadList.parse(ReadList.add(done, line)).size)
    }

    @Test fun tickingAndRemovingChangeOnlyThatLine() {
        val note = "# Mine\r\n- [ ] one\r\n- [ ] two [ ] brackets\r\n"
        val two = ReadList.parse(note)[1]
        val ticked = ReadList.setDone(note, two, true)
        assertEquals("# Mine\r\n- [ ] one\r\n- [x] two [ ] brackets\r\n", ticked)
        assertEquals(note, ReadList.setDone(ticked, ReadList.parse(ticked)[1], false))
        assertEquals("# Mine\r\n- [ ] two [ ] brackets\r\n", ReadList.remove(note, ReadList.parse(note)[0]))
        assertEquals(note, ReadList.remove(note, ReadEntry("- [ ] gone", false, "gone")))
    }
}
