package com.rohan.calmports.home

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SearchAgainTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun aSecondSearchReplacesTheFirst() {
        for (words in listOf("first", "second")) {
            assertTrue(WebSearch.openInGoogleApp(app as Context, words))
            val sent = shadowOf(app).nextStartedActivity
            assertEquals(words, sent.getStringExtra("query"))
            assertTrue(sent.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
        }
    }

    @Test fun nothingElseLosesItsPlace() {
        val page = WebSearch.launching(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")))
        assertFalse(page.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
        assertTrue(page.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }
}
