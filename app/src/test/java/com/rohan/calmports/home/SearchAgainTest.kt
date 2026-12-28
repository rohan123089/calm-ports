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

    @Test fun everySearchIsItsOwnAndGoogleStaysOpen() {
        val sent = listOf("first", "second", "second").map { words ->
            assertTrue(WebSearch.openInGoogleApp(app as Context, words))
            shadowOf(app).nextStartedActivity.also { assertEquals(words, it.getStringExtra("query")) }
        }
        assertFalse(sent[0].filterEquals(sent[1]))
        assertFalse(sent[1].filterEquals(sent[2]))
        for (intent in sent) {
            assertFalse(intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
            assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        }
    }
}
