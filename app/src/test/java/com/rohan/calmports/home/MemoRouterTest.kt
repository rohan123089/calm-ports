package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoRouterTest {
    private val today = "2026-12-22"

    @Test fun blankSpeechReturnsNull() {
        assertNull(MemoRouter.route("   ", today))
    }

    @Test fun explicitPrefixesRouteCorrectly() {
        val todo = MemoRouter.route("todo submit tax form tomorrow at 9am", today) as MemoDest.Todo
        assertEquals("submit tax form", todo.title)
        assertEquals("2026-12-23", todo.due)
        assertEquals("09:00", todo.at)

        val note = MemoRouter.route("note great book quote", today) as MemoDest.Inbox
        assertEquals("great book quote", note.text)
        assertTrue(!note.needsSort)

        val read = MemoRouter.route("read https://example.com/article", today) as MemoDest.Read
        assertEquals("https://example.com/article", read.text)

        val assist = MemoRouter.route("hey google turn off kitchen light", today) as MemoDest.Assistant
        assertEquals("turn off kitchen light", assist.command)
    }

    @Test fun naturalRemindersAndTaskVerbsRouteToTodo() {
        val r1 = MemoRouter.route("remind me to call Alex tomorrow at 2pm", today) as MemoDest.Todo
        assertEquals("call Alex", r1.title)
        assertEquals("2026-12-23", r1.due)
        assertEquals("14:00", r1.at)

        val r2 = MemoRouter.route("buy oat milk", today) as MemoDest.Todo
        assertEquals("buy oat milk", r2.title)
        assertEquals("", r2.due)

        val r3 = MemoRouter.route("don't forget to pay rent friday", today) as MemoDest.Todo
        assertEquals("pay rent", r3.title)
        assertEquals("2026-12-25", r3.due)
    }

    @Test fun urlsAndReadLaterRouteToRead() {
        val r1 = MemoRouter.route("check this out https://news.ycombinator.com", today) as MemoDest.Read
        assertTrue(r1.text.contains("https://news.ycombinator.com"))

        val r2 = MemoRouter.route("read later The Pragmatic Programmer", today) as MemoDest.Read
        assertEquals("The Pragmatic Programmer", r2.text)
    }

    @Test fun unsureThoughtsFallbackToInboxToSort() {
        val fallback = MemoRouter.route("interesting pattern for the living room shelves", today) as MemoDest.Inbox
        assertEquals("interesting pattern for the living room shelves", fallback.text)
        assertTrue(fallback.needsSort)
        assertTrue(fallback.confirmation().contains("Inbox"))
    }
}
