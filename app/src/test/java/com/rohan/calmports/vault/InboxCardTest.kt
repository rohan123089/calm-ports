package com.rohan.calmports.vault

import com.rohan.calmports.kula.Frontmatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxCardTest {
    private val rel = "Inbox/2026-12-27-1900-calm-ports-milk.md"
    private val at = "2026-12-27T19:00:00-06:00"
    private val memo = VaultLogic.captureNoteWithBody("Buy milk: tomorrow\nand eggs", "", "calm-ports-memo", now = java.time.OffsetDateTime.parse(at)).second
    private val line = "- [ ] Buy milk: tomorrow 📅 2026-12-28 [list:: st]"

    @Test fun aMemoWaitsUntilItIsSentOn() {
        val c = InboxCard.parse(rel, memo)!!
        assertEquals("Needs a place", c.tag("2026-12-27", emptySet()))
        assertEquals("Buy milk: tomorrow\nand eggs", c.words)
        val sent = InboxCard.sent(memo, "To-do", "to-do", line, at)
        val s = InboxCard.parse(rel, sent)!!
        assertEquals("To-do", s.to)
        assertEquals(line, s.line)
        assertEquals("Buy milk: tomorrow\nand eggs", s.words)
        assertEquals("To-do, Tomorrow", s.tag("2026-12-27", setOf("Buy milk: tomorrow")))
        assertEquals("Done", s.tag("2026-12-27", emptySet()))
        assertEquals("", InboxCard.parse(rel, InboxCard.waiting(sent))!!.to)
        assertNull(InboxCard.parse(rel, InboxCard.letGo(memo)))
    }

    @Test fun theLastPlaceIsTheOneShown() {
        val twice = InboxCard.sent(InboxCard.sent(memo, "To-do", "to-do", line, at), "Keep", "keep", "", at)
        val c = InboxCard.parse(rel, twice)!!
        assertEquals("Keep", c.to)
        assertEquals("", c.line)
        assertEquals(2, Regex("- \\{ to:").findAll(twice).count())
    }

    @Test fun aLinkIsSortedInToReadAndNowhereElse() {
        fun card(extra: String, body: String) = InboxCard.parse(rel, "---\nstatus: new\n$extra---\n\n$body\n")
        assertEquals("To read", card("kind: link\nurl: \"https://instagram.com/reel/AbC\"\n", "https://instagram.com/reel/AbC")!!.to)
        assertEquals("To read", card("labels: [recipe]\n", "dal https://example.com/dal")!!.to)
        assertNull(card("labels: [let-go]\n", "https://example.com/dal"))
        // Words with a link in them may still be something to do.
        assertEquals("", card("", "ask Sam about https://example.com/dal")!!.to)
    }

    @Test fun cardsSentByKulaOrSatchelReadTheSame() {
        fun by(to: String) = InboxCard.parse(rel, "---\nstatus: routed\nrouted:\n  - { to: $to, as: x, ts: \"$at\", by: human }\n---\n\nhello { to: Nowhere, as: y }\n")!!.to
        assertEquals("To-do", by("Todo/To-do.md"))
        assertEquals("To read", by("Saved"))
        assertEquals("Biochem", by("Notes/Biochem.md"))
    }

    @Test fun keepCardsHaveKulasFieldsAndTheSameWords() {
        val k = InboxCard.keepText(memo, at)
        val (fm, body) = Frontmatter.split(k)
        assertEquals("keep-card", fm["type"])
        assertEquals("true", fm["keep"])
        assertEquals(at, fm["created"])
        for (gone in listOf("tags", "privacy", "date", "status")) assertFalse(gone, gone in fm)
        assertEquals(Frontmatter.split(memo).second, body)
        val card = KeepCard.parse("Keep/a.md", k)!!
        assertEquals("Buy milk: tomorrow", card.title)
        assertNull(KeepCard.parse("Keep/a.md", KeepCard.away(k)))
        assertTrue(k.contains("to: Keep"))
    }
}
