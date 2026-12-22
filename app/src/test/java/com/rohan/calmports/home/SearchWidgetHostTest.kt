package com.rohan.calmports.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchWidgetHostTest {
    @Test fun ignoresVoiceLensAndAiModeButtonsWhenPickingSearchBarTarget() {
        assertTrue(SearchWidgetHost.isNonSearchDescription("Voice search"))
        assertTrue(SearchWidgetHost.isNonSearchDescription("Google Lens"))
        assertTrue(SearchWidgetHost.isNonSearchDescription("Search by mic"))
        assertTrue(SearchWidgetHost.isNonSearchDescription("Search a song"))
        assertTrue(SearchWidgetHost.isNonSearchDescription("AI Mode"))
        assertFalse(SearchWidgetHost.isNonSearchDescription("Google Search"))
        assertFalse(SearchWidgetHost.isNonSearchDescription("Search"))
        assertFalse(SearchWidgetHost.isNonSearchDescription(null))
        assertFalse(SearchWidgetHost.isNonSearchDescription(""))
    }
}
