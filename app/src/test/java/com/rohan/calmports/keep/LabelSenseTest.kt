package com.rohan.calmports.keep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelSenseTest {
    private var made = 0
    private fun note(body: String, vararg labels: String, extra: String = "") =
        KeepNote("Keep/${made++}.md", "---\ntype: keep-card\nkind: note\nlabels: [${labels.joinToString(", ")}]\n$extra---\n$body\n")

    @Test fun everydayLabelsWorkFromTheFirstNote() {
        val s = LabelSense(emptyList())
        assertEquals(listOf("Shopping"), s.suggest("Buy oat milk"))
        assertEquals(listOf("Clinic"), s.suggest("Ask the preceptor about Friday"))
        assertEquals(emptyList<String>(), s.suggest("Something about dots breathing"))
        assertEquals(emptyList<String>(), s.suggest(""))
        assertEquals(emptyList<String>(), s.suggest("Buy oat milk", have = listOf("shopping")))
    }

    @Test fun yourOwnNotesTeachIt() {
        val s = LabelSense(listOf(
            note("Strap clasp for the puck, 3D print", "Hardware"), note("Puck battery and strap", "Hardware"),
            note("Call mum about the lamp", "Home"), note("Lamp is broken, call the shop"),
        ))
        assertEquals(listOf("Hardware"), s.suggest("New strap for the puck"))
        // One shared word in one note, or a word used everywhere, is no reason.
        assertEquals(emptyList<String>(), s.suggest("Call Sam"))
        // A note must not vote for the label it already has.
        assertEquals(emptyList<String>(), LabelSense(listOf(note("Strap and clasp", "Hardware"))).let { it.suggest("Strap and clasp", self = "Keep/4.md") })
    }

    @Test fun yourSpellingWins() {
        val s = LabelSense(listOf(note("a", "groceries"), note("b", "groceries"), note("c", "clinic"), note("d", "old", extra = "trashed: true\n")))
        assertEquals(listOf("groceries", "clinic"), s.known)
        assertEquals("clinic", s.spelled("#Clinic"))
        assertEquals("groceries", s.spelled("Grocery"))
        assertEquals("Lab codes", s.spelled("lab_codes"))
        assertEquals("clinic", s.suggest("clinic door code").first())
    }

    @Test fun hashtagsBecomeLabels() {
        assertEquals("Door code 4412" to listOf("clinic"), LabelSense.tagged("Door code 4412 #clinic"))
        assertEquals("Door code" to listOf("clinic", "codes"), LabelSense.tagged("#clinic Door code #codes"))
        assertEquals("Ask clinic about Friday" to listOf("clinic"), LabelSense.tagged("Ask #clinic about Friday"))
        assertEquals("clinic" to listOf("clinic"), LabelSense.tagged("#clinic"))
        for (no in listOf("Room #4", "https://example.com/a#part", "C# notes", "plain")) assertEquals(no to emptyList<String>(), LabelSense.tagged(no))
        assertTrue(LabelSense.tagged("a\nb #x1").first == "a\nb")
    }
}
