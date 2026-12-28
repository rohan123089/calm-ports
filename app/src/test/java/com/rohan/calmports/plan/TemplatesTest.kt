package com.rohan.calmports.plan

import com.rohan.calmports.home.AgendaItem
import com.rohan.calmports.home.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class TemplatesTest {
    private val lines = listOf("First", "Then", "Later")
    private val plan = Template(1, "Plan tomorrow", lines)
    private val hour = 3_600_000L

    private fun fill(s: String, had: List<String> = listOf("", "", "")) = Templates.fill(s, lines, had)
    private fun event(title: String, at: Long, allDay: Boolean = false) =
        AgendaItem("2026-12-29", if (allDay) "" else "21:30", title, Kind.Event, startMs = at, endMs = at + hour / 2, allDay = allDay)
    private fun todo(title: String, day: String = "") = AgendaItem(day, "", title, Kind.Todo, sourceRel = "Todo/To-do.md", rawTaskText = title)

    @Test fun hearsTheLineNames() {
        assertEquals(listOf("Edema", "Ten questions", "Calm ports"), fill("first edema, then ten questions, later calm ports"))
        assertEquals(listOf("Edema", "Ten questions", "Calm ports"), fill("Tomorrow first edema and then ten questions and later calm ports."))
        assertEquals(listOf("Edema", "", "Calm ports"), fill("First edema. Later, calm ports"))
        assertEquals(listOf("Edema", "Questions", "Laundry"), fill("Later laundry, first edema, then questions"))
        assertEquals(listOf("Edema", "Ten questions", ""), fill("First edema\nthen ten questions"))
    }

    @Test fun listensOnlyForWholeWords() {
        assertEquals(listOf("", "Athens lecture", ""), fill("then athens lecture"))
        assertEquals(listOf("Email the firstborn list", "", ""), fill("first email the firstborn list"))
    }

    @Test fun neverDropsWords() {
        assertEquals(listOf("Watch edema", "", ""), fill("watch edema"))
        assertEquals(listOf("Edema", "Laundry", ""), fill("laundry", listOf("Edema", "", "")))
        assertEquals(listOf("Edema", "Questions", "Laundry, call mum"), fill("call mum", listOf("Edema", "Questions", "Laundry")))
        assertEquals(listOf("Edema", "Laundry", "Old"), fill("then laundry", listOf("Edema", "Questions", "Old")))
        assertEquals(listOf("Bring a towel, edema", "", ""), fill("bring a towel first edema").map { it.replace("Edema", "edema") })
        assertEquals(listOf("Edema", "", ""), fill("", listOf("Edema", "", "")))
    }

    @Test fun worksWithLinesYouMakeUp() {
        val mine = listOf("Main idea", "Confused about", "Ask (someone)")
        assertEquals(listOf("Starling forces", "Lymph", "Sam"), Templates.fill("main idea starling forces confused about lymph ask (someone) Sam", mine))
        assertEquals(listOf("", "Fluid"), Templates.fill("then what fluid", listOf("Then", "Then what")))
    }

    @Test fun opensByName() {
        assertEquals(plan, Templates.forEvent(event(" plan  Tomorrow", 0), listOf(plan)))
        assertNull(Templates.forEvent(event("Plan tomorrow's trip", 0), listOf(plan)))
        assertNull(Templates.forEvent(todo("Plan tomorrow"), listOf(plan)))
        assertEquals("first edema", Templates.spoken("Plan tomorrow, first edema", listOf(plan))?.second)
        assertNull(Templates.spoken("I should plan tomorrow", listOf(plan)))
    }

    @Test fun plansTheRightDay() {
        assertEquals(LocalDate.of(2026, 12, 30), Templates.dayFor(LocalDateTime.of(2026, 12, 29, 21, 30)))
        assertEquals(LocalDate.of(2026, 12, 30), Templates.dayFor(LocalDateTime.of(2026, 12, 30, 0, 40)))
    }

    @Test fun oneLineAtATime() {
        var p = DayPlan("2026-12-30", lines.map { Step(it, it) })
        assertEquals(0, p.current)
        p = p.mark(0, StepState.Done).mark(1, StepState.Skipped)
        assertEquals(2, p.current)
        assertEquals(listOf("Then", "Later"), p.left.map { it.text })
        assertEquals(-1, p.mark(2, StepState.Done).current)
    }

    @Test fun itsEventComesFirstOnHomeUntilItIsFilledIn() {
        val at = 100 * hour
        val all = listOf("Today" to event("Holiday", 0, allDay = true), "Today" to event("Call", at + hour), "Today" to event("Plan tomorrow", at), "Tomorrow" to event("Lecture", at + 12 * hour))
        fun titles(now: Long, planned: Boolean = false) = Templates.onHome(all, listOf(plan), now, planned).map { it.second.title }
        assertEquals("Holiday", titles(at - 3 * hour).first())
        assertEquals("Plan tomorrow", titles(at - hour / 2).first())
        assertEquals("Plan tomorrow", titles(at + 2 * hour).first())
        assertTrue("Plan tomorrow" !in titles(at, planned = true))
        assertEquals(all, Templates.onHome(all, emptyList(), at, false))
    }

    @Test fun offersTodosInOrder() {
        val got = Templates.choices(
            listOf(Step("Later", "Laundry")), listOf(todo("Far", "2027-02-01"), todo("Form", "2026-12-28")),
            listOf(todo("Old"), todo("New"), todo("laundry")), LocalDate.of(2026, 12, 30),
        )
        assertEquals(listOf("Laundry", "Form", "New", "Old", "Far"), got.map { it.text })
    }

    @Test fun savesAndReadsBack() {
        val odd = Template(7, "A\tb \\ c", listOf("One\nline", "Two"), Keep.Note)
        assertEquals(listOf(plan, odd), Templates.decode(Templates.encode(listOf(plan, odd))))
        assertEquals(listOf(plan), Templates.decode("nonsense\n" + Templates.encode(listOf(plan))))
        assertTrue(Templates.decode("").isEmpty())
        val p = DayPlan("2026-12-30", listOf(Step("First", "Edema", StepState.Done, "Todo/To-do.md", "Edema 📅 2026-12-30"), Step("Then", "x")))
        assertEquals(p, Templates.decodePlan(p.date, Templates.encodePlan(p)))
    }

    @Test fun saysWhatIsWrong() {
        assertEquals("", Templates.problem(plan, listOf(plan)))
        assertTrue(Templates.problem(plan.copy(id = 2), listOf(plan)).isNotEmpty())
        assertTrue(Templates.problem(plan.copy(lines = listOf("A", "a")), emptyList()).isNotEmpty())
        assertTrue(Templates.problem(plan.copy(lines = emptyList()), emptyList()).isNotEmpty())
    }

    @Test fun takesTodosBack() {
        val note = "---\ntype: todo\n---\n\n- [ ] Milk\n- [ ] Email\n- [ ] Milk\n"
        assertEquals("---\ntype: todo\n---\n\n- [ ] Milk\n- [ ] Email\n", Templates.without(note, "- [ ] Milk"))
        assertNull(Templates.without(note, "- [ ] Gone"))
        assertEquals("- [ ] Milk 📅 2026-12-30\n", Templates.reopened("- [x] Milk 📅 2026-12-30 ✅ 2026-12-30\n", "Milk 📅 2026-12-30 ✅ 2026-12-30", "Milk 📅 2026-12-30"))
        assertNull(Templates.reopened("- [x] A\n- [x] A\n", "A", "A"))
    }
}
