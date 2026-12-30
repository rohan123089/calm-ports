package com.rohan.calmports.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The laptop's Ondah has the same note in its own tests (helper/test/plan.test.mjs), so both read one file the same way. */
class PlanNoteTest {
    private val note = "---\ntype: day-plan\ndate: 2026-12-30\n---\n- **First ✓** Edema lecture\n- **Then** Ten questions\n- **Later, skipped** Laundry\n- **Main idea** Starling forces\n\nMy own words\n"
    private val steps = listOf(Step("First", "Edema lecture", StepState.Done), Step("Then", "Ten questions"), Step("Later", "Laundry", StepState.Skipped), Step("Main idea", "Starling forces"))
    private fun s(text: String, state: StepState = StepState.Open, label: String = "First", rel: String = "") = Step(label, text, state, rel, if (rel.isEmpty()) "" else text)

    @Test fun readsAndWritesTheSharedNote() {
        assertEquals(steps, PlanNote.read(note))
        assertEquals(note, PlanNote.write(note, "2026-12-30", steps))
        assertEquals(note.substringBefore("\nMy own"), PlanNote.write(null, "2026-12-30", steps))
        assertEquals("Todo/Plan/2026-12-30.md", PlanNote.path("2026-12-30"))
        assertTrue(PlanNote.read(note.replace("\n", "\r\n")) == steps)
        assertEquals("Mine\n- **First** A b\n", PlanNote.write("Mine\n\n", "2026-12-30", listOf(Step("*First*", " A\n b "), Step("Then", " "))))
    }

    @Test fun takesTheSideThatChanged() {
        val base = listOf(s("A", rel = "Todo/To-do.md"), s("B"))
        val laptop = listOf(s("A", StepState.Done), s("B"), s("C"))
        assertEquals(listOf("Todo/To-do.md", "", ""), PlanNote.settle(base, base, laptop).map { it.rel })
        assertTrue(PlanNote.same(laptop, PlanNote.settle(base, base, laptop)))
        assertEquals(laptop, PlanNote.settle(base, laptop, base))
        // The note was deleted on the laptop, or a plan made here has no note yet.
        assertEquals(emptyList<Step>(), PlanNote.settle(base, base, emptyList()))
        assertEquals(base, PlanNote.settle(emptyList(), base, emptyList()))
        assertEquals(base, PlanNote.settle(base, base, base))
    }

    @Test fun putsChangesOnBothSidesTogether() {
        val base = listOf(s("A"), s("B"), s("C"))
        val phone = listOf(s("A", StepState.Done), s("B"), s("New here"))
        val laptop = listOf(s("B", StepState.Skipped), s("A"), s("C"), s("New there"))
        assertEquals(
            listOf(s("B", StepState.Skipped), s("A", StepState.Done), s("New there"), s("New here")),
            PlanNote.settle(base, phone, laptop),
        )
        // Taken out here but ticked there: the tick is worth more.
        assertEquals(listOf(s("A"), s("C", StepState.Done), s("D")), PlanNote.settle(listOf(s("A"), s("C")), listOf(s("A"), s("D")), listOf(s("A"), s("C", StepState.Done))))
        // Both made a plan before they knew of each other.
        assertEquals(listOf("A", "B"), PlanNote.settle(emptyList(), listOf(s("B")), listOf(s("A"))).map { it.text })
    }

    @Test fun fillingInAgainKeepsWhatTheFormCannotShow() {
        val lines = listOf("First", "Then", "Later")
        val had = listOf(s("A", StepState.Done, "first"), s("B", label = "Then"), s("C", label = "Later"), s("D", label = "Later"), s("E", label = "Main idea"))
        assertEquals("C", Templates.shownFor("later", Templates.shown(had))?.text)
        val again = Templates.refill(listOf(s("A"), s("X", label = "Later")), lines, had)
        assertEquals(listOf("A" to StepState.Done, "X" to StepState.Open, "D" to StepState.Open, "E" to StepState.Open), again.map { it.text to it.state })
        // Moving a line in the form must not leave a second one behind.
        assertEquals(listOf("D", "A", "E"), Templates.refill(listOf(s("D"), s("A", label = "Then")), lines, had).map { it.text })
    }
}
