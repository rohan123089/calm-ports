package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalSearchTest {
    private val sample = listOf(
        SearchEntry("cal:1", SearchKind.Calendar, "Dentist appointment", "2026-12-23 · 10:00 · Main St", keywords = "Work Calendar"),
        SearchEntry("todo:1", SearchKind.Todo, "Buy dentist floss", "To-do · 2026-12-24"),
        SearchEntry("note:1", SearchKind.Note, "Poster idea", "note · 2026-12-20", keywords = "dentist waiting room sketch"),
        SearchEntry("read:1", SearchKind.ToRead, "Oral health article", "example.com", keywords = "https://example.com/teeth"),
        SearchEntry("inbox:1", SearchKind.Inbox, "Dr. Shah", "Gmail · Confirming your appointment"),
        SearchEntry("page:settings", SearchKind.Shortcut, "Settings", "Setup, search, calm apps"),
        SearchEntry("app:cal", SearchKind.App, "Calendar"),
    )

    @Test fun blankQueryReturnsNoResults() {
        assertTrue(UniversalSearch.search("", sample).isEmpty())
        assertTrue(UniversalSearch.search("   ", sample).isEmpty())
    }

    @Test fun matchesAcrossCalendarTodosNotesInboxAndRanksTitleMatchesFirst() {
        val hits = UniversalSearch.search("dentist", sample)
        assertEquals(listOf("cal:1", "todo:1", "note:1"), hits.map { it.entry.id })
    }

    @Test fun supportsMultiTermMatchingAcrossTitleAndDetail() {
        val hits = UniversalSearch.search("shah appointment", sample)
        assertEquals(listOf("inbox:1"), hits.map { it.entry.id })
    }

    @Test fun capsResultsPerKindCalmly() {
        val many = (1..12).map { SearchEntry("cal:$it", SearchKind.Calendar, "Meeting $it") }
        val hits = UniversalSearch.search("meeting", many, maxTotal = 20, maxPerKind = 6)
        assertEquals(6, hits.size)
    }

    @Test fun findsSettingsShortcutByKeywordOrTitle() {
        val hits = UniversalSearch.search("settings", sample)
        assertEquals("page:settings", hits.first().entry.id)
    }

    @Test fun supportsAcronymAndCompactTitleMatching() {
        val items = listOf(
            SearchEntry("app:gc", SearchKind.App, "Google Calendar"),
            SearchEntry("app:wa", SearchKind.App, "WhatsApp"),
            SearchEntry("sys:wifi", SearchKind.SystemSetting, "Wi-Fi", "Wireless networks", keywords = "wifi internet"),
        )
        assertEquals("app:gc", UniversalSearch.search("gc", items).first().entry.id)
        assertEquals("app:wa", UniversalSearch.search("whats app", items).first().entry.id)
        assertEquals("sys:wifi", UniversalSearch.search("wifi", items).first().entry.id)
    }

    @Test fun matchesContactsByNameOrDigitsAndRanksAheadOfCalendarOnTie() {
        val items = listOf(
            SearchEntry("cal:priya", SearchKind.Calendar, "Priya Patel"),
            SearchEntry("contact:1", SearchKind.Contact, "Priya Patel", "+1 415 555 0199", keywords = "14155550199"),
        )
        assertEquals(listOf("contact:1", "cal:priya"), UniversalSearch.search("priya", items).map { it.entry.id })
        assertEquals(listOf("contact:1"), UniversalSearch.search("4155550199", items).map { it.entry.id })
    }

    @Test fun collapsesInternalWhitespaceForExactMatching() {
        val hits = UniversalSearch.search("  dentist    appointment  ", sample)
        assertEquals("cal:1", hits.first().entry.id)
        assertEquals(100, hits.first().score)
    }
}
