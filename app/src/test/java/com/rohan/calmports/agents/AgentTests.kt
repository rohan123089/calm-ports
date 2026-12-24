package com.rohan.calmports.agents

import com.rohan.calmports.ports.PortedApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentTests {
    private fun app(label: String, pkg: String) = PortedApp(pkg, label, pkg)

    @Test fun findsAppsByPackageOrName() {
        val phone = listOf(
            app("Claude", "com.anthropic.claude"), app("Claude", "com.copycat.claude"),
            app("Google Antigravity", "com.google.example"), app("Instinct", "com.example.instinct"), app("Instincts Game", "com.game"),
        )
        assertEquals("com.anthropic.claude", Agents.match(Agent.Claude, phone)?.packageName)
        assertEquals("com.google.example", Agents.match(Agent.Antigravity, phone)?.packageName)
        assertEquals("com.example.instinct", Agents.match(Agent.Instinct, phone)?.packageName)
        assertNull(Agents.match(Agent.ChatGpt, phone))
    }

    @Test fun neverGuessesBetweenTwo() =
        assertNull(Agents.match(Agent.Instinct, listOf(app("Instinct", "a.a"), app("Instinct", "b.b"))))

    private val box = Seen(1, 2, hint = "Message Claude", editable = true, left = 50, top = 2000, right = 900, bottom = 2080)
    private fun screen(vararg more: Seen) = listOf(Seen(0, 2 + more.size, right = 1080, bottom = 2300), box) + more
    private fun button(index: Int, words: String = "", id: String = "", x: Int = 950, y: Int = 2000, enabled: Boolean = true, end: Int = index + 1) =
        Seen(index, end, id = id, description = words, clickable = true, enabled = enabled, left = x, top = y, right = x + 80, bottom = y + 80)

    @Test fun findsBoxAndSend() {
        val all = screen(button(2, "Attach file", x = 0), button(3, "Dictate", x = 850), button(4, "Send message"))
        assertEquals(1, ComposeBox.box(all)?.index)
        assertEquals(4, ComposeBox.send(box, all, 1f)?.index)
    }

    @Test fun findsSendNamedByItsIcon() {
        val all = screen(button(2, end = 4), Seen(3, 4, description = "Send"))
        assertEquals(2, ComposeBox.send(box, all, 1f)?.index)
    }

    @Test fun findsSendById() = assertEquals(2, ComposeBox.send(box, screen(button(2, id = "x:id/send_button")), 1f)?.index)

    @Test fun ignoresLookalikes() {
        assertNull(ComposeBox.send(box, screen(button(2, "Send feedback")), 1f))
        assertNull(ComposeBox.send(box, screen(button(2, "Send", y = 300)), 1f))
        assertNull(ComposeBox.send(box, screen(button(2, "Send", enabled = false)), 1f))
        assertNull(ComposeBox.send(box, screen(button(2, id = "x:id/resend_info")), 1f))
    }

    @Test fun signInPagesAreNotMessageBoxes() {
        val email = Seen(0, 1, hint = "Email address", editable = true, bottom = 50)
        assertNull(ComposeBox.box(listOf(email)))
        assertTrue(ComposeBox.signedOut(listOf(email, button(1, "Continue with Google"))))
        assertFalse(ComposeBox.signedOut(screen(button(2, "Send"))))
    }

    @Test fun keepsDrafts() {
        assertEquals("", ComposeBox.draft(box))
        assertEquals("", ComposeBox.draft(box.copy(text = "Message Claude", showingHint = true)))
        assertEquals("half a thought", ComposeBox.draft(box.copy(text = "half a thought")))
    }

    @Test fun findsNewChatOnly() {
        assertNotNull(ComposeBox.newChat(screen(button(2, "New chat"))))
        assertNull(ComposeBox.newChat(screen(button(2, "New chat with my notes from Tuesday"))))
    }

    @Test fun knowsWhatIsStillRunning() {
        assertTrue(AgentWatch.isRunning(true, null, 0, false))
        assertTrue(AgentWatch.isRunning(false, "progress", 0, false))
        assertFalse(AgentWatch.isRunning(false, "msg", 0, false))
    }

    @Test fun routineKeyOnlyGoesToClaude() {
        val good = "https://api.anthropic.com/v1/claude_code/routines/trig_01AB/fire"
        assertNull(RoutineFire.problem(good, "sk-ant-oat01-abc"))
        assertNotNull(RoutineFire.problem("https://api.anthropic.com.evil.com/v1/claude_code/routines/trig_01/fire", "sk-ant-oat01-abc"))
        assertNotNull(RoutineFire.problem(good.replace("https", "http"), "sk-ant-oat01-abc"))
        assertNotNull(RoutineFire.problem(good, "sk-ant-api03-abc"))
    }

    @Test fun reportSaysWhatHappened() {
        val text = AgentReport.write(
            "Pixel", mapOf(Agent.Claude to app("Claude", "com.anthropic.claude")), mapOf(Agent.Claude to "1.0"),
            mapOf(Agent.Claude to RunResult(Outcome.Sent, true, 4_200, true, "Message Claude", listOf("Send"))),
            emptyList(), "", emptyMap(),
        )
        assertTrue("Send: Sent, 4.2 s, in a new chat" in text)
        assertTrue("Instinct: not found" in text)
    }
}
