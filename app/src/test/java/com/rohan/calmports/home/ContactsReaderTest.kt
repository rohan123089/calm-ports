package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Test

class ContactsReaderTest {
    @Test fun digitsKeyStripsFormatting() {
        assertEquals("5551234567", ContactFormat.digitsKey("(555) 123-4567"))
        assertEquals("15551234567", ContactFormat.digitsKey("+1 555.123.4567"))
        assertEquals("", ContactFormat.digitsKey("  --  "))
    }

    @Test fun dedupeIgnoresBlankNamesAndSortsByName() {
        val result = ContactFormat.dedupe(
            listOf(
                Contact("1", "", "555-0100"),
                Contact("2", "   ", "555-0101"),
                Contact("3", "Charlie", "555-0103"),
                Contact("4", "alice", "555-0102"),
                Contact("5", "Bob", "555-0104"),
            ),
        )
        assertEquals(
            listOf(
                Contact("4", "alice", "555-0102"),
                Contact("5", "Bob", "555-0104"),
                Contact("3", "Charlie", "555-0103"),
            ),
            result,
        )
    }

    @Test fun dedupeCollapsesMatchingNormalizedNameAndDigits() {
        val result = ContactFormat.dedupe(
            listOf(
                Contact("1", "Alice", "(555) 123-4567"),
                Contact("2", "  alice ", "555-123-4567"),
                Contact("3", "Alice", "555-999-0000"),
            ),
        )
        assertEquals(
            listOf(
                Contact("1", "Alice", "(555) 123-4567"),
                Contact("3", "Alice", "555-999-0000"),
            ),
            result,
        )
    }

    @Test fun dedupePrefersEntriesWithPhoneNumber() {
        val result = ContactFormat.dedupe(
            listOf(
                Contact("1", "Alice", ""),
                Contact("2", "alice", "   "),
                Contact("3", "Alice", "555-1234"),
                Contact("4", "Dana", ""),
                Contact("5", "dana", "  "),
            ),
        )
        assertEquals(
            listOf(
                Contact("3", "Alice", "555-1234"),
                Contact("4", "Dana", ""),
            ),
            result,
        )
    }
}
