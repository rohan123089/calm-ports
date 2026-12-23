package com.rohan.calmports.kula

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TodoFormatTest {

    // 2026-12-21 is a Monday.
    private val todayStr = "2026-12-21"
    private val today = LocalDate.of(2026, 12, 21)

    @Test
    fun parseTaskTextExtractsFieldsAndStripsMetadata() {
        val emoji = TodoFormat.parseTaskText("Buy milk #errands #home/kitchen ⏫ 📅 2026-12-25 [list:: st] ✅ 2026-12-20")
        assertEquals("Buy milk #errands #home/kitchen", emoji.title)
        assertEquals("2026-12-25", emoji.due)
        assertEquals("st", emoji.list)
        assertEquals(listOf("errands", "home/kitchen"), emoji.tags)

        val dataview = TodoFormat.parseTaskText("Send report 🔼 [due:: 2026-12-30] [list:: work] 🔽")
        assertEquals("Send report", dataview.title)
        assertEquals("2026-12-30", dataview.due)
        assertEquals("work", dataview.list)
        assertEquals(emptyList<String>(), dataview.tags)
    }

    @Test
    fun parseWhenHandlesRelativeWeekdaysMonthDayAndIso() {
        assertEquals("", TodoFormat.parseWhen("   ", todayStr))
        assertEquals("", TodoFormat.parseWhen("nonsense", todayStr))
        assertEquals("2027-03-10", TodoFormat.parseWhen("2027-03-10", todayStr))
        assertEquals(todayStr, TodoFormat.parseWhen("today", todayStr))
        assertEquals("2026-12-22", TodoFormat.parseWhen("tomorrow", todayStr))
        assertEquals("2026-12-22", TodoFormat.parseWhen("tmrw", todayStr))

        // Same weekday advances a full week.
        assertEquals("2026-12-28", TodoFormat.parseWhen("monday", todayStr))
        assertEquals("2026-12-28", TodoFormat.parseWhen("mon", todayStr))
        assertEquals("2026-12-23", TodoFormat.parseWhen("wed", todayStr))
        assertEquals("2026-12-27", TodoFormat.parseWhen("sunday", todayStr))

        // Month + day rolls year when earlier than todayStr, and rejects invalid calendar dates.
        assertEquals("2026-12-25", TodoFormat.parseWhen("dec 25", todayStr))
        assertEquals("2026-12-21", TodoFormat.parseWhen("Dec. 21", todayStr))
        assertEquals("2027-01-05", TodoFormat.parseWhen("jan 5", todayStr))
        assertEquals("2027-12-20", TodoFormat.parseWhen("dec 20", todayStr))
        assertEquals("", TodoFormat.parseWhen("feb 30", todayStr))
        assertEquals("", TodoFormat.parseWhen("feb 29", todayStr))
    }

    @Test
    fun newTaskLineFormatsWithAndWithoutDueAndList() {
        assertEquals("- [ ] Call Alice", TodoFormat.newTaskLine("  Call   Alice  "))
        assertEquals("- [ ] Call Alice 📅 2026-12-22", TodoFormat.newTaskLine("Call Alice", due = "2026-12-22"))
        assertEquals("- [ ] Call Alice [list:: st]", TodoFormat.newTaskLine("Call Alice", listId = "st"))
        assertEquals(
            "- [ ] Call Alice [list:: st] 📅 2026-12-22",
            TodoFormat.newTaskLine("Call Alice", due = "2026-12-22", listId = "st"),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun newTaskLineRejectsBlankTitle() {
        TodoFormat.newTaskLine("   ")
    }

    @Test
    fun sectionForAndDayLabelClassifyDates() {
        assertEquals(TodoFormat.Section.Undated, TodoFormat.sectionFor("", todayStr))
        assertEquals(TodoFormat.Section.Overdue, TodoFormat.sectionFor("2026-12-20", todayStr))
        assertEquals(TodoFormat.Section.Today, TodoFormat.sectionFor("2026-12-21", todayStr))
        assertEquals(TodoFormat.Section.Soon, TodoFormat.sectionFor("2026-12-22", todayStr))
        assertEquals(TodoFormat.Section.Soon, TodoFormat.sectionFor("2026-12-27", todayStr))
        assertEquals(TodoFormat.Section.Later, TodoFormat.sectionFor("2026-12-28", todayStr))

        assertEquals("", TodoFormat.dayLabel("", todayStr))
        assertEquals("Today", TodoFormat.dayLabel("2026-12-21", todayStr))
        assertEquals("Tomorrow", TodoFormat.dayLabel("2026-12-22", todayStr))
        assertEquals("Yesterday", TodoFormat.dayLabel("2026-12-20", todayStr))
        assertEquals("Fri Dec 25", TodoFormat.dayLabel("2026-12-25", todayStr))
    }

    @Test
    fun tickByTextHandlesHappyPathMissingAndDuplicate() {
        val note = "- [ ] Alpha\n- [ ] Beta\n- [x] Done task ✅ 2026-12-10"
        val updated = TodoFormat.tickByText(note, "Beta", today)
        assertEquals("- [ ] Alpha\n- [x] Beta ✅ 2026-12-21\n- [x] Done task ✅ 2026-12-10", updated)

        assertNull(TodoFormat.tickByText(note, "Missing", today))
        assertNull(TodoFormat.tickByText(note, "Done task ✅ 2026-12-10", today))

        val dupNote = "- [ ] Repeat\n- [ ] Repeat"
        assertNull(TodoFormat.tickByText(dupNote, "Repeat", today))
    }

    @Test
    fun setDueByTextSetsClearsAndRejectsMissingOrDuplicate() {
        val note = "- [ ] Plan trip\n- [ ] Book hotel [due:: 2026-12-24]"
        assertEquals(
            "- [ ] Plan trip 📅 2026-12-29\n- [ ] Book hotel [due:: 2026-12-24]",
            TodoFormat.setDueByText(note, "Plan trip", "2026-12-29"),
        )
        assertEquals(
            "- [ ] Plan trip\n- [ ] Book hotel",
            TodoFormat.setDueByText(note, "Book hotel [due:: 2026-12-24]", ""),
        )
        assertNull(TodoFormat.setDueByText(note, "Nope", "2026-12-29"))
        assertNull(TodoFormat.setDueByText("- [ ] X\n- [ ] X", "X", "2026-12-29"))
    }

    @Test
    fun stepsProgressListStepsAndTickStepByText() {
        val note = listOf(
            "- [ ] Pack bags",
            "  - [x] Passport ✅ 2026-12-20",
            "  - [ ] Charger 📅 2026-12-22",
            "  - [ ] Socks",
            "- [ ] Lock door",
        ).joinToString("\n")

        assertEquals(1 to 3, TodoFormat.stepsProgress(note, 0))
        assertNull(TodoFormat.stepsProgress(note, 4))
        assertNull(TodoFormat.stepsProgress(note, 99))

        val steps = TodoFormat.listSteps(note, 0)
        assertEquals(3, steps.size)
        assertTrue(steps[0].done)
        assertEquals("Charger 📅 2026-12-22", steps[1].text)
        assertEquals(2, steps[1].lineIndex)

        val ticked = TodoFormat.tickStepByText(note, "Pack bags", "Charger", today)
        assertEquals(
            listOf(
                "- [ ] Pack bags",
                "  - [x] Passport ✅ 2026-12-20",
                "  - [x] Charger 📅 2026-12-22 ✅ 2026-12-21",
                "  - [ ] Socks",
                "- [ ] Lock door",
            ).joinToString("\n"),
            ticked,
        )

        assertNull(TodoFormat.tickStepByText(note, "Pack bags", "Passport", today))
        assertNull(TodoFormat.tickStepByText(note, "Pack bags", "Unknown", today))
        assertNull(TodoFormat.tickStepByText(note, "Unknown parent", "Socks", today))
        assertNull(TodoFormat.tickStepByText("- [ ] P\n  - [ ] S\n  - [ ] S", "P", "S", today))
    }

    @Test
    fun parseListsStateDefaultsAndSerializeRoundTrip() {
        val fallback = TodoFormat.parseListsState("")
        assertEquals("st", fallback.defaultList)
        assertEquals(listOf("st", "lt", "ideas"), fallback.lists.map { it.id })

        val custom = TodoFormat.ListsState(
            defaultList = "work",
            lists = listOf(
                TodoFormat.ListDef("home", "Home & Garden", "sage"),
                TodoFormat.ListDef("work", "Work", "sky"),
            ),
        )
        val serialized = TodoFormat.serializeListsNote(custom)
        val parsed = TodoFormat.parseListsState(serialized)
        assertEquals(custom, parsed)

        val updated = TodoFormat.serializeListsNote(
            custom.copy(defaultList = "missing"),
            previous = serialized + "\nExtra note\n",
        )
        assertTrue(updated.contains("Extra note"))
        val reparsed = TodoFormat.parseListsState(updated)
        assertEquals("home", reparsed.defaultList)
        assertEquals(custom.lists, reparsed.lists)
    }

    @Test
    fun makeListIdAvoidsCollisions() {
        assertEquals("gl", TodoFormat.makeListId("Grocery List", emptyList()))
        assertEquals("gl2", TodoFormat.makeListId("Grocery List", listOf("gl")))
        assertEquals("wor", TodoFormat.makeListId("Work", emptyList()))
        assertEquals("list", TodoFormat.makeListId("!!!", emptyList()))
    }
}
