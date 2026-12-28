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
        val sent = InboxCard.sent(memo, "To-do", line, at)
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
        val twice = InboxCard.sent(InboxCard.sent(memo, "To-do", line, at), "Keep", "", at)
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
        assertEquals("Recipes", card("labels: [recipe]\n", "dal https://example.com/dal")!!.tag("2026-12-27", null))
        // Words with a link in them may still be something to do.
        assertEquals("", card("", "ask Sam about https://example.com/dal")!!.to)
    }

    @Test fun whatAnAppSharedIsALinkWithAName() {
        fun card(extra: String, body: String) = InboxCard.parse(rel, "---\nstatus: new\n$extra---\n\n$body\n")!!
        val video = card("", "Check out this video, \"ariana grande adam sandler\" https://share.google/JLabc")
        assertEquals("To read", video.to)
        assertEquals("ariana grande adam sandler", video.title)
        assertEquals("https://share.google/JLabc", video.url)
        val source = card("", "Source: YouTube\nhttps://share.google/uoeRY32ggb9f3p")
        assertEquals("To read", source.to)
        assertEquals("Shared link", source.title)
        assertFalse(source.named)
        assertEquals("Backyard Birding Gifts & Supplies | Bird Collective", card("", "Backyard Birding Gifts & Supplies | Bird Collective https://share.google/NeLBD").title)
    }

    @Test fun aReelReadBySatchelShowsItsWordsOnce() {
        val said = "london jackson on Instagram: \"internet treasures :,) comment NASA for all of my resources!\""
        val c = InboxCard.parse(rel, "---\nstatus: new\nkind: link\nurl: \"https://www.instagram.com/reel/AbC/\"\ntitle: \"${said.replace("\"", "\\\"")}\"\n---\n\nhttps://www.instagram.com/reel/AbC/\n\n$said\n\n## Description\n\ninternet treasures :,) comment NASA for all of my resources!\n")!!
        assertEquals("internet treasures :,) comment NASA for all of my resources!", c.title)
        assertEquals("london jackson, instagram.com", c.from)
        assertEquals("", c.about)
    }

    @Test fun whatALinkTurnedOutToBeIsWrittenOnItsCard() {
        val before = VaultLogic.captureNoteWithBody("Source: YouTube\nhttps://share.google/abc", "", "satchel", now = java.time.OffsetDateTime.parse(at)).second
        val after = VaultLogic.describeCard(before, "https://www.youtube.com/watch?v=abcdefghijk", "Dal: the \"easy\" way", "Asha", "")
        val c = InboxCard.parse(rel, after)!!
        assertEquals("Dal: the \"easy\" way", c.title)
        assertEquals("Asha, youtube.com", c.from)
        assertEquals("To read", c.to)
        assertTrue(c.named)
        assertEquals(Frontmatter.split(before).second, Frontmatter.split(after).second)
        assertEquals(after, VaultLogic.describeCard(after, "https://www.youtube.com/watch?v=abcdefghijk", null, "Asha", ""))
    }

    @Test fun aSharedFileIsCalledByItsName() {
        val c = InboxCard.parse(rel, "---\nstatus: new\n---\n\nshared file\n\n![[Inbox/Files/Renal notes.pdf]]\n")!!
        assertEquals("Renal notes.pdf", c.title)
        assertEquals("Inbox/Files/Renal notes.pdf", c.file)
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
        val card = com.rohan.calmports.kula.KeepFormat.parseCard(k)
        assertEquals("Buy milk: tomorrow", card.title)
        assertFalse(card.archived || card.trashed)
        assertTrue(k.contains("to: Keep"))
    }
}
