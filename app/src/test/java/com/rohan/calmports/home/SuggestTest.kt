package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestTest {
    private val day = 86_400_000L
    private val now = 400 * day

    @Test fun ghostFinishesTheFirstFitAndKeepsYourLetters() {
        assertEquals("endar", Suggest.ghost("cal", listOf("Local", "Calendar", "Calculator")))
        assertEquals(" failure stages", Suggest.ghost("heart", listOf("Heart failure stages")))
        assertEquals("", Suggest.ghost("calendar", listOf("Calendar")))
        assertEquals("", Suggest.ghost("c", listOf("Calendar")))
        assertEquals("", Suggest.ghost("", listOf("Calendar")))
    }

    @Test fun ghostFinishesNamesAfterCallOrText() {
        assertEquals("ya Patel", Suggest.ghost("call pri", listOf("Pringles"), listOf("Priya Patel")))
        assertEquals(" mobile", Suggest.ghost("call of duty", listOf("call of duty mobile")))
    }

    @Test fun ghostFinishesDaysInTodosOnly() {
        assertEquals("orrow", Suggest.ghost("todo call mum tom", listOf("todo call mum tomato")))
        assertEquals("day", Suggest.ghost("+ gym fri", emptyList()))
        assertEquals("", Suggest.ghost("todo sun", emptyList()))
        assertEquals("", Suggest.ghost("note mon", listOf("Note monkey")))
    }

    @Test fun personQueries() {
        assertEquals(PersonQuery(PersonQuery.Verb.Call, "pri"), Suggest.person("call pri"))
        assertEquals(PersonQuery(PersonQuery.Verb.Message, "Mum"), Suggest.person("Text Mum "))
        assertEquals(null, Suggest.person("call"))
        assertEquals(null, Suggest.person("textbook of medicine"))
    }

    @Test fun onlyWebSearchesGoToGoogle() {
        for (q in listOf("orthostatic hypotension", "me", "notes app", "todoist")) assertTrue(q, Suggest.mayAskGoogle(q))
        for (q in listOf("todo buy milk", "+ milk", "note private", "n private", "read this", "hey google lights", "a", "630 555 0199", "me@example.com", "https://a.b", "ssn 123456789")) {
            assertFalse(q, Suggest.mayAskGoogle(q))
        }
    }

    @Test fun rowsPutPastSearchesFirstWithoutRepeats() {
        val past = SearchMemory.record(emptyList(), SearchMemory.webKey("Rome weather"), "Rome weather", "rom", now, 9)
        val rows = Suggest.rows("rom", past, listOf("rom", "rome weather", "romeo", "Roman", "a", "b", "c"), skip = setOf("roman"))
        assertEquals(listOf("Rome weather", "romeo", "a", "b", "c"), rows.map { it.text })
        assertEquals(listOf(true, false, false, false, false), rows.map { it.recent })
    }

    @Test fun googleAnswerIsRead() {
        assertEquals(
            listOf("caf\u00e9 \"one\"", "two, [three]"),
            GoogleSuggest.parse("""["ca",["caf\u00e9 \"one\"","two, [three]"],[],{"google:suggestsubtypes":[[512],[433]]}]"""),
        )
        for (bad in listOf("", "<html>", "[]", "[\"a\"]", "[\"a\",[", "[\"a\",[\"b", "[\"a\",[\"\\u12")) assertTrue(bad, GoogleSuggest.parse(bad).isEmpty())
        assertTrue(GoogleSuggest.url(" a & b ", "en").endsWith("&hl=en&q=a+%26+b"))
    }

    @Test fun memorySurvivesSavingAndForgets() {
        var m = SearchMemory.record(emptyList(), "app:a", "A\tb\nc", "a", now, 9)
        m = SearchMemory.record(m, "app:a", "A b c", "ab", now + 1, 20)
        assertEquals(m, SearchMemory.deserialize(SearchMemory.serialize(m)))
        assertEquals(2, m.single().uses)
        assertEquals(listOf(0, 1, 0, 1), m.single().bands)
        assertTrue(SearchMemory.deserialize("junk\n\t\t\t\t\t").isEmpty())
        assertTrue(SearchMemory.forget(m, "app:a").isEmpty())
    }

    @Test fun whatYouPickComesFirstAndOldHabitsFade() {
        val entries = listOf(SearchEntry("app:cal", SearchKind.App, "Calculator"), SearchEntry("app:gcal", SearchKind.App, "Calendar"))
        assertEquals("app:cal", UniversalSearch.search("cal", entries).first().entry.id)
        var m = emptyList<Remembered>()
        repeat(4) { m = SearchMemory.record(m, "app:gcal", "Calendar", "cal", now, 9) }
        fun first(q: String, at: Long) = UniversalSearch.search(q, entries, boost = { e ->
            m.firstOrNull { it.key == SearchMemory.keyOf(e) }?.let { SearchMemory.boost(it, q, at, 9) } ?: 0
        }).first().entry.id
        assertEquals("app:gcal", first("cal", now))
        assertEquals("app:cal", first("calculator", now))
        assertTrue(SearchMemory.boost(m[0], "", now + 90 * day, 9) < SearchMemory.boost(m[0], "", now, 9))
    }

    @Test fun oneSlipStillFinds() {
        val entries = listOf(SearchEntry("app:gcal", SearchKind.App, "Google Calendar"), SearchEntry("app:wa", SearchKind.App, "WhatsApp"))
        for (q in listOf("calender", "calednar", "clendar", "callendar")) assertEquals(q, "app:gcal", UniversalSearch.search(q, entries).firstOrNull()?.entry?.id)
        assertEquals("app:wa", UniversalSearch.search("whatsup", entries).firstOrNull()?.entry?.id)
        assertTrue(UniversalSearch.search("xyzzy", entries).isEmpty())
        assertTrue(UniversalSearch.search("cat", entries).isEmpty())
    }

    @Test fun eventsOnNowComeBeforePastOnes() {
        fun entry(id: String) = SearchEntry(id, SearchKind.Calendar, "Lecture")
        fun event(start: Long) = AgendaItem("2026-12-21", "09:00", "Lecture", Kind.Event, startMs = start, endMs = start + 3_600_000)
        assertEquals(15, Suggest.nowBoost(entry("a"), event(now + 3_600_000), now))
        assertEquals(-10, Suggest.nowBoost(entry("b"), event(now - day), now))
        assertEquals(0, Suggest.nowBoost(entry("c"), event(now + 5 * day), now))
        assertEquals(10, Suggest.nowBoost(SearchEntry("t", SearchKind.Todo, "Lecture notes", trailing = "Today"), null, now))
    }
}
