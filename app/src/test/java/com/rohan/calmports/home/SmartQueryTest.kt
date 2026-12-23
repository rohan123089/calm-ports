package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmartQueryTest {
    @Test fun recognizesFullUrlsAndBareDomains() {
        assertEquals("https://example.com/path", SmartQuery.openUrl("https://example.com/path"))
        assertEquals("https://github.com", SmartQuery.openUrl("github.com"))
        assertEquals("https://wikipedia.org/wiki/Calm", SmartQuery.openUrl("wikipedia.org/wiki/Calm"))
        assertEquals("https://example.com?a=1", SmartQuery.openUrl("example.com?a=1"))
        assertEquals("https://example.com#top", SmartQuery.openUrl("example.com#top"))
        assertNull(SmartQuery.openUrl("hello world"))
        assertNull(SmartQuery.openUrl("calm.local"))
        assertNull(SmartQuery.openUrl("notes"))
    }

    @Test fun recognizesPhoneNumbersAndIgnoresDatesOrShortDigits() {
        assertEquals("+1 415 555 0100", SmartQuery.phoneNumber("+1 415 555 0100"))
        assertEquals("555-0199", SmartQuery.phoneNumber("555-0199"))
        assertNull(SmartQuery.phoneNumber("2026-12-23"))
        assertNull(SmartQuery.phoneNumber("2020-2025"))
        assertNull(SmartQuery.phoneNumber("12345"))
        assertNull(SmartQuery.phoneNumber("call mum"))
    }
}
