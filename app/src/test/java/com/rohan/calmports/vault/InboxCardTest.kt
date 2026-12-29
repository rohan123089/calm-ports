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

    @Test fun aFileSharedToSatchelCanBeOpened() {
        val path = "Inbox/_attachments/shared-file-1a2b3c4d/file.pdf"
        val text = "---\nsource: satchel\nstatus: new\nkind: file\nfile: $path\nsize: \"1.2 MB\"\n---\n\nshared file\n\n"
        val c = InboxCard.parse(rel, text)!!
        assertEquals(path, c.file)
        assertEquals("PDF file", c.title)
        assertEquals("Shared to Satchel, 1.2 MB", c.from)
        // Given a name, it keeps its file.
        val named = InboxCard.parse(rel, InboxCard.withWords(text, "Renal slides"))!!
        assertEquals("Renal slides", named.title)
        assertEquals(path, named.file)
        // One that came without its file says so.
        val lost = InboxCard.parse(rel, "---\nsource: satchel\nstatus: new\n---\n\nshared file\n")!!
        assertEquals("", lost.file)
        assertEquals("Shared, but its file never arrived", lost.from)
        // A link's picture is not a file to open.
        assertEquals("", InboxCard.parse(rel, "---\nstatus: new\nkind: link\nurl: https://a.com/b\nimage: Inbox/_attachments/a/preview.jpg\n---\n\nhttps://a.com/b\n")!!.file)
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

    @Test fun aCardRemembersTheNoteItWasAddedTo() {
        val note = "Keep/a: note, \"x\".md"
        val sent = InboxCard.sent(memo, "Keep", "", at, note)
        val c = InboxCard.parse(rel, sent)!!
        assertEquals(note, c.into)
        assertEquals(note, c.keepRel)
        assertEquals("Keep, Groceries", c.tag("2026-12-27", null, mapOf(note to "Groceries")))
        assertEquals("Keep", c.tag("2026-12-27", null))
        assertEquals("Buy milk: tomorrow\nand eggs", InboxCard.contents(sent))
        val own = InboxCard.parse(rel, InboxCard.sent(sent, "Keep", "", at))!!
        assertEquals("", own.into)
        assertEquals("Keep/2026-12-27-1900-calm-ports-milk.md", own.keepRel)
        assertEquals("", InboxCard.parse(rel, InboxCard.waiting(sent))!!.into)
        assertFalse(InboxCard.sent(memo, "To-do", line, at).contains("filed_in"))
        assertFalse(InboxCard.keepText(sent, at).contains("filed_in"))
    }

    @Test fun aToDoKnowsItsMemo() {
        val new = InboxCard.parse(rel, InboxCard.sent(memo, "To-do", line, at))!!
        val old = new.copy(rel = "Inbox/old.md")
        assertEquals(mapOf("Buy milk: tomorrow" to new), InboxCard.todoSources(listOf(new, old, new.copy(to = "Keep"))))
    }

    @Test fun whatWentInANoteIsRememberedLineByLine() {
        val c = InboxCard.parse(rel, InboxCard.sent(memo, "Keep", InboxCard.oneLine("Eggs\nOat milk: \"big\""), at, "Keep/g.md"))!!
        assertEquals("Eggs\nOat milk: \"big\"", c.added)
        assertEquals("", InboxCard.parse(rel, InboxCard.sent(memo, "Keep", "", at, "Keep/g.md"))!!.added)
        assertEquals("Rice\nDal", InboxCard.parse(rel, InboxCard.sent(memo, "Keep", InboxCard.oneLine("Rice\nDal"), at, "Keep/g.md"))!!.added)
    }

    @Test fun wordsChangeAndNothingElseDoes() {
        val sent = InboxCard.sent(memo.trimEnd() + "\n\n![[Inbox/Audio/a.m4a]]\n", "To-do", line, at)
        val c = InboxCard.parse(rel, InboxCard.withWords(sent, " Buy oat milk "))!!
        assertEquals("Buy oat milk", c.words)
        assertEquals("Buy oat milk", c.title)
        assertEquals("Inbox/Audio/a.m4a", c.file)
        assertEquals(line, c.line)
    }
}
