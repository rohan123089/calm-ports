package com.rohan.calmports.keep

import com.rohan.calmports.kula.KeepFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepNoteTest {
    private fun note(body: String, name: String = "a", rank: String = "", pinned: Boolean = false, extra: String = "") =
        KeepNote("Keep/$name.md", "---\ntype: keep-card\nkind: note\ncolor: sage\npinned: $pinned\narchived: false\nlabels: [clinic]\nrank: \"$rank\"\n${extra}mine: x\n---\n$body")

    @Test fun editingKeepsPhotosAndUnknownFields() {
        val n = note("Dal\n\n![[Keep/pic.jpg]]\nwith rice\n")
        assertEquals("Dal", n.title)
        assertEquals("with rice", n.rest)
        assertEquals(listOf("Keep/pic.jpg"), n.photos)
        val out = KeepNote("Keep/a.md", KeepNote.written(n.text, "Dal", "with roti"))
        assertEquals("with roti", out.rest)
        assertEquals(n.photos, out.photos)
        assertTrue(out.text.contains("mine: x"))
    }

    @Test fun aListWithoutATitleKeepsItsFirstItem() {
        val n = note("- [ ] milk\n- [x] eggs\n")
        assertEquals("", n.title)
        assertEquals(listOf("milk", "eggs"), n.items.map { it.text })
        val out = KeepNote("Keep/a.md", KeepNote.withItem(n, " rice "))
        assertEquals(listOf("milk", "eggs", "rice"), out.items.map { it.text })
        val named = KeepNote("Keep/a.md", KeepNote.written(out.text, "Shop", out.rest))
        assertEquals("Shop", named.title)
        assertEquals(3, named.items.size)
        assertEquals("", named.aside)
    }

    @Test fun ticking() {
        val n = note("Shop\n\n- [ ] milk\n- [ ] eggs\n")
        val t = KeepNote("Keep/a.md", KeepFormat.tickChecklistItem(n.text, "milk")!!)
        assertEquals(listOf(true, false), t.items.map { it.done })
    }

    @Test fun movingWritesOnlyWhatChanged() {
        val list = listOf(note("p", "p", "V", pinned = true), note("a", "a", "A"), note("b", "b", "M"), note("c", "c", "Z"), note("d", "d"))
        fun after(rel: String, index: Int): List<String> {
            val r = KeepNote.moved(list, "Keep/$rel.md", index)
            return list.map { n -> r[n.rel]?.let { KeepNote(n.rel, KeepFormat.withRank(n.text, it)) } ?: n }.sortedWith(KeepNote.ORDER).map { it.rel.removePrefix("Keep/").removeSuffix(".md") }
        }
        assertEquals(listOf("p", "c", "a", "b", "d"), after("c", 1))
        assertEquals(listOf("p", "b", "c", "a", "d"), after("a", 3))
        assertEquals(setOf("Keep/c.md"), KeepNote.moved(list.dropLast(1), "Keep/c.md", 1).keys)
        // A pinned note stays above the others wherever it is dropped.
        assertEquals("p", after("p", 4).first())
    }

    @Test fun filters() {
        val all = listOf(note("a", "a"), KeepNote("Keep/b.md", KeepFormat.withArchived(note("b").text, true)), KeepNote("Keep/c.md", KeepFormat.withTrashed(note("c").text, true)))
        fun names(f: String?, q: String = "") = all.filter { n ->
            when (f) { "Trash" -> n.card.trashed; "Archive" -> n.card.archived && !n.card.trashed; else -> !n.card.archived && !n.card.trashed } && n.has(q)
        }.map { it.title }
        assertEquals(listOf("a"), names(null))
        assertEquals(listOf("b"), names("Archive"))
        assertEquals(listOf("c"), names("Trash"))
        assertTrue(all[0].has("CLINIC"))
        assertFalse(all[0].has("zzz"))
    }

    @Test fun addingToAListMakesItemsAndTakesThemBack() {
        val n = note("Groceries\n\n- [ ] milk\n- [x] eggs\n")
        val more = KeepNote.withAdded(n.text, "rice\n- dal\n")
        assertEquals(n.text + "- [ ] rice\n- [ ] dal\n", more)
        assertEquals(n.text, KeepNote.withoutAdded(more, "rice\n- dal\n"))
        // Ticked since: it is yours now, so it stays.
        assertEquals(null, KeepNote.withoutAdded(KeepFormat.tickChecklistItem(more, "dal")!!, "rice\n- dal"))
    }

    @Test fun addingToWordsKeepsThemAsTheyAre() {
        val n = note("Clinic\n\nDoor code on the card\n")
        val more = KeepNote.withAdded(n.text, "Ask Mary\nabout Friday")
        assertEquals(n.text + "\nAsk Mary\nabout Friday\n", more)
        assertEquals(n.text, KeepNote.withoutAdded(more, "Ask Mary\nabout Friday"))
        val later = more + "\nand more\n"
        assertEquals(n.text + "\nand more\n", KeepNote.withoutAdded(later, "Ask Mary\nabout Friday"))
        assertEquals(n.text, KeepNote.withAdded(n.text, "  \n"))
    }

    @Test fun aRecordingGoesAlong() {
        val more = KeepNote("Keep/a.md", KeepNote.withAdded(note("Shop\n\n- [ ] milk\n").text, "rice\n\n![[Inbox/Audio/a.m4a]]"))
        assertEquals(listOf("milk", "rice"), more.items.map { it.text })
        assertEquals(listOf("Inbox/Audio/a.m4a"), more.files.map { it.rel })
        assertEquals(listOf("milk", "rice", "dal"), KeepNote("Keep/a.md", KeepNote.withAdded(more.text, "dal")).items.map { it.text })
    }

    @Test fun theNoteYouNamedComesFirst() {
        val list = listOf(note("Clinic\n", "a"), note("Grocery list\n", "b"), note("Groceries\n", "c"), note("\n", "d"))
        assertEquals("Keep/c.md", KeepNote.likelyFirst(list, "add eggs to groceries").first().rel)
        assertEquals(list.map { it.rel }, KeepNote.likelyFirst(list, "hello").map { it.rel })
    }

    @Test fun wordsArePutRightWhereTheyAre() {
        val n = note("Groceries\n\n- [ ] mlk\n- [ ] eggs\n")
        assertEquals(note("Groceries\n\n- [ ] milk\n- [ ] eggs\n").text, KeepNote.replaced(n.text, "mlk", "milk"))
        val own = note("Ask Mry\nabout Friday\n\nadded later\n")
        assertEquals(note("Ask Mary\nabout Friday\n\nadded later\n").text, KeepNote.replaced(own.text, "Ask Mry\nabout Friday", "Ask Mary\nabout Friday"))
        assertEquals(null, KeepNote.replaced(own.text, "gone", "x"))
    }

    @Test fun emptyBoxesStayEmptyBoxes() {
        val n = note("Shop\n\n- [ ] milk\n- [ ] \n- [x] eggs ✅ 2026-12-19\n- [ ] \n")
        assertEquals(listOf("milk", "eggs ✅ 2026-12-19"), n.items.map { it.text })
        assertEquals("", n.aside)
        val more = KeepNote.withAdded(n.text, "rice")
        assertEquals(note("Shop\n\n- [ ] milk\n- [ ] \n- [x] eggs ✅ 2026-12-19\n- [ ] rice\n- [ ] \n").text, more)
        assertEquals(n.text, KeepNote.withoutAdded(more, "rice"))
        assertEquals(more, KeepNote.withItem(n, " rice "))
        val renamed = KeepNote("Keep/a.md", KeepNote.written(n.text, "Shopping", n.rest))
        assertEquals("", renamed.aside)
        assertEquals(listOf("milk", "eggs ✅ 2026-12-19"), renamed.items.map { it.text })
        assertEquals(note("Shop\n\n- [ ] rice\n- [ ] \n").text, KeepNote.withAdded(note("Shop\n\n- [ ] \n").text, "rice"))
    }

    @Test fun anItemGoesWithTheOthersNotAfterAPhoto() {
        val n = note("Shop\n\n- [ ] milk\n\n![[Keep/pic.jpg]]\n")
        assertEquals(note("Shop\n\n- [ ] milk\n- [ ] rice\n\n![[Keep/pic.jpg]]\n").text, KeepNote.withAdded(n.text, "rice"))
    }
}
