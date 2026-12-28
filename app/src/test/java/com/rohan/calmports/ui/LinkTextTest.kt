package com.rohan.calmports.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class LinkTextTest {
    @get:Rule val compose = createComposeRule()
    private val opened = mutableListOf<String>()
    private var rowTaps = 0

    private fun row(title: String, links: Boolean = true) = compose.setContent {
        CalmTheme {
            CompositionLocalProvider(LocalOpenLink provides { opened += it }) {
                ListRow(title, Modifier.testTag("row"), links = links, onClick = { rowTaps++ })
            }
        }
    }

    private fun tap(fromLeft: Float) {
        compose.onNodeWithTag("row").performTouchInput { click(Offset(width * fromLeft, centerY)) }
        compose.waitForIdle()
    }

    @Test fun aTapOnTheLinkOpensItAndLeavesTheRowAlone() {
        row("https://a.org/x")
        tap(0.15f)
        assertEquals(listOf("https://a.org/x"), opened)
        assertEquals(0, rowTaps)
    }

    @Test fun aTapBesideTheLinkIsForTheRow() {
        row("https://a.org/x")
        tap(0.9f)
        assertEquals(emptyList<String>(), opened)
        assertEquals(1, rowTaps)
    }

    @Test fun rowsThatOpenTheirOwnLinkKeepTheTap() {
        row("https://a.org/x", links = false)
        tap(0.15f)
        assertEquals(emptyList<String>(), opened)
        assertEquals(1, rowTaps)
    }
}
