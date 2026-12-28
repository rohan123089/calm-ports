package com.rohan.calmports.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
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
class FinishTest {
    @get:Rule val compose = createComposeRule()
    private var text by mutableStateOf("")
    private val line = "call mom about the trip"

    private fun write(typed: String) {
        compose.setContent {
            CalmTheme {
                CompositionLocalProvider(LocalFinish provides { t -> if (t.isNotEmpty() && line.startsWith(t)) line.drop(t.length) else "" }) {
                    WordField(text, { text = it }, Type.Row, Modifier.fillMaxWidth().height(120.dp).testTag("field"))
                }
            }
        }
        compose.onNodeWithTag("field").performClick()
        compose.onNodeWithTag("field").performTextInput(typed)
        compose.waitForIdle()
    }

    private fun drag(from: Offset, by: Offset, ms: Long) {
        compose.onNodeWithTag("field").performTouchInput { swipe(from, from + by, ms) }
        compose.waitForIdle()
    }

    @Test fun aLongSwipeTakesAllOfIt() {
        write("call ")
        drag(Offset(200f, 60f), Offset(600f, 5f), 380)
        assertEquals(line, text)
    }

    @Test fun aShortSlowSwipeTakesOneWord() {
        write("call ")
        // 36 dp is about 95 pixels here.
        drag(Offset(200f, 60f), Offset(130f, 0f), 390)
        assertEquals("call mom", text)
    }

    @Test fun otherMovesLeaveTheWordsAlone() {
        write("call ")
        drag(Offset(700f, 60f), Offset(-500f, 0f), 200)
        drag(Offset(400f, 20f), Offset(60f, 250f), 200)
        compose.onNodeWithTag("field").performClick()
        assertEquals("call ", text)
    }

    @Test fun theFingerReachesWholeWords() {
        val ghost = "mom about the trip"
        assertEquals(0, FinishSwipe.reached(ghost, 30f, 36f, 160f))
        assertEquals(3, FinishSwipe.reached(ghost, 40f, 36f, 160f))
        assertEquals("mom about".length, FinishSwipe.reached(ghost, 80f, 36f, 160f))
        assertEquals(ghost.length, FinishSwipe.reached(ghost, 160f, 36f, 160f))
        assertEquals(4, FinishSwipe.reached(" mom", 40f, 36f, 160f))
    }
}
