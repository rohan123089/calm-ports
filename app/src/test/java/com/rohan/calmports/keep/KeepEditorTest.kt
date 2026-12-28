package com.rohan.calmports.keep

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.rohan.calmports.ui.CalmTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What you wrote is saved however the note goes away, and only once. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-320dpi")
class KeepEditorTest {
    @get:Rule val compose = createComposeRule()
    private val log = mutableListOf<String>()
    private lateinit var back: OnBackPressedDispatcher
    private var labelled = false
    private var open by mutableStateOf(true)
    private val act = object : EditorActions {
        override fun close(title: String, rest: String, changed: Boolean) { log += "close $title $changed" }
        override fun keep(title: String, rest: String) { log += "keep $title" }
        override fun change(title: String, rest: String, changed: Boolean, op: (String) -> String) { val t = op(LIST); labelled = "labels: [Shopping]" in t; log += "change " + t.lines().last { it.isNotBlank() } }
    }

    private fun show(note: KeepNote?) {
        compose.setContent { back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher; CalmTheme { if (open) KeepEditor(note, photo = { _, _ -> }, act = act) } }
    }

    private fun goAway() { open = false; compose.waitForIdle() }

    @Test fun homeSavesANewNote() {
        show(null)
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Lab code")
        goAway()
        assertEquals(listOf("keep Lab code"), log)
    }

    @Test fun backSavesOnlyOnce() {
        show(null)
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Lab code")
        compose.onNodeWithText("Back").performClick()
        goAway()
        assertEquals(listOf("close Lab code true"), log)
    }

    @Test fun theBackGestureSavesToo() {
        show(null)
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Lab code")
        compose.runOnIdle { back.onBackPressed() }
        goAway()
        assertEquals(listOf("close Lab code true"), log)
    }

    @Test fun homeKeepsAnItemNotAddedYet() {
        show(KeepNote("Keep/a.md", LIST))
        compose.onAllNodes(hasSetTextAction())[1].performTextInput("eggs")
        goAway()
        assertEquals(listOf("change - [ ] eggs"), log)
    }

    @Test fun lookingChangesNothing() {
        show(KeepNote("Keep/a.md", LIST))
        goAway()
        assertEquals(emptyList<String>(), log)
    }

    @Test fun aSuggestedLabelIsOneTap() {
        show(KeepNote("Keep/a.md", LIST.replace("milk", "buy milk")))
        compose.onNodeWithText("+ Shopping").performClick()
        assertEquals(1, log.size)
        assertEquals(true, labelled)
    }

    private companion object { const val LIST = "---\ntype: keep-card\nkind: list\ncolor: plain\n---\nShop\n\n- [ ] milk\n" }
}
