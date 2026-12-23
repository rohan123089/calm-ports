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
        assertTrue(SearchWidgetHost.isNonSearchDescription("Sound search"))
        assertTrue(SearchWidgetHost.isNonSearchDescription("AI Mode"))
        assertTrue(SearchWidgetHost.isNonSearchDescription("Discover"))
        assertTrue(SearchWidgetHost.isNonSearchDescription("Gemini"))
        assertTrue(SearchWidgetHost.isNonSearchDescription("Weather"))
        assertFalse(SearchWidgetHost.isNonSearchDescription("Google Search"))
        assertFalse(SearchWidgetHost.isNonSearchDescription("Search"))
        assertFalse(SearchWidgetHost.isNonSearchDescription(null))
        assertFalse(SearchWidgetHost.isNonSearchDescription(""))
    }

    @Test fun selectsCompactGoogleSearchBarProviderAndSkipsOtherGoogleWidgets() {
        assertTrue(SearchWidgetHost.isSearchProviderMatch("Search", "com.google.android.apps.searchwidget.SearchWidgetProvider"))
        assertTrue(SearchWidgetHost.isSearchProviderMatch("Google", "com.google.android.googlequicksearchbox.SearchWidgetProvider"))
        assertTrue(SearchWidgetHost.isSearchProviderMatch("Google", "com.google.android.qsb.QsbWidgetProvider"))
        assertFalse(SearchWidgetHost.isSearchProviderMatch("Sound Search", "com.google.android.sound.SoundSearchWidget"))
        assertFalse(SearchWidgetHost.isSearchProviderMatch("AI Mode", "com.google.android.search.AiModeWidget"))
        assertFalse(SearchWidgetHost.isSearchProviderMatch("Discover", "com.google.android.discover.DiscoverWidget"))
        assertFalse(SearchWidgetHost.isSearchProviderMatch("At a Glance", "com.google.android.ataglance.Widget"))
        assertFalse(SearchWidgetHost.isSearchProviderMatch("Weather", "com.google.android.weather.Widget"))
        assertFalse(SearchWidgetHost.isSearchProviderMatch("Google Lens", "com.google.android.lens.LensWidget"))
    }
}
