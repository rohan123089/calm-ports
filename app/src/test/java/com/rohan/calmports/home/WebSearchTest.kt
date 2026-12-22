package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Test

class WebSearchTest {
    @Test fun queryIsEncodedIntoTheWebOnlyView() {
        assertEquals(
            "https://www.google.com/search?udm=14&q=salt+%26+water+100%25",
            WebSearch.url("  salt & water 100% "),
        )
    }
}
