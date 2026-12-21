package com.rohan.calmports.inbox

import com.rohan.calmports.notify.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class InboxLogicTest {
    private fun item(key: String, who: String, at: Long, kind: SourceKind = SourceKind.Message) =
        InboxItem(key, "pkg", who, kind, 1, at)

    private val a = item("a", "Ann", 1)
    private val b = item("b", "Bob", 3)
    private val c = item("c", "Cy", 2)

    @Test fun flaggedFirstThenNewest() {
        assertEquals(listOf("a", "b", "c"), InboxLogic.sort(listOf(a, b, c), setOf("a")).map { it.key })
        assertEquals(listOf("b", "c", "a"), InboxLogic.sort(listOf(a, b, c), emptySet()).map { it.key })
    }

    @Test fun groupFilter() {
        val m = mapOf("ann" to Group.Work, "bob" to Group.Personal)
        assertEquals(3, InboxLogic.filter(listOf(a, b, c), Group.All, m).size)
        assertEquals(listOf("a"), InboxLogic.filter(listOf(a, b, c), Group.Work, m).map { it.key })
        assertEquals(listOf("b"), InboxLogic.filter(listOf(a, b, c), Group.Personal, m).map { it.key })
    }

    @Test fun senderKeyIgnoresCaseAndSpace() {
        assertEquals(listOf("a"), InboxLogic.filter(listOf(a), Group.Work, mapOf(InboxLogic.senderKey(" ANN ") to Group.Work)).map { it.key })
    }

    @Test fun groupsRoundTrip() {
        val m = mapOf("ann" to Group.Work, "a|b" to Group.Personal)
        assertEquals(m, InboxLogic.decodeGroups(InboxLogic.encodeGroups(m)))
        assertTrue(InboxLogic.decodeGroups(setOf("junk", "All|x", "Nope|y")).isEmpty())
    }

    @Test fun missedCallsUseNameElseNumberNewestFirst() {
        val rows = listOf(
            CallRow("+1555", null, 10), CallRow("+1999", "Mona", 20), CallRow("+1555", "", 30), CallRow(null, null, 40),
        )
        val items = InboxLogic.callItems(rows, "dialer")
        assertEquals(listOf("+1555", "Mona"), items.map { it.who })
        assertEquals(2, items.first().count)
        assertEquals(30L, items.first().at)
        assertTrue(items.all { it.kind == SourceKind.Call && it.packageName == "dialer" })
    }
}

class ReplyStoreTest {
    @Before fun reset() = ReplyStore.clearAll()

    @Test fun sendsWhenActive() {
        var got: String? = null
        ReplyStore.put("k", "sbn1", ReplyHandle { got = it; true })
        assertEquals(ReplyResult.Sent, ReplyStore.reply("k", "hi"))
        assertEquals("hi", got)
    }

    @Test fun goneAfterNotificationRemoved() {
        ReplyStore.put("k", "sbn1", ReplyHandle { true })
        ReplyStore.removeBySbn("sbn1")
        assertEquals(ReplyResult.Gone, ReplyStore.reply("k", "hi"))
    }

    @Test fun blankAndFailureAreReported() {
        ReplyStore.put("k", "s", ReplyHandle { false })
        assertEquals(ReplyResult.Empty, ReplyStore.reply("k", "  "))
        assertEquals(ReplyResult.Failed, ReplyStore.reply("k", "hi"))
        assertEquals(ReplyResult.Gone, ReplyStore.reply("k", "hi"))
    }

    @Test fun throwingHandleIsFailure() {
        ReplyStore.put("k", "s", ReplyHandle { throw IllegalStateException() })
        assertEquals(ReplyResult.Failed, ReplyStore.reply("k", "hi"))
    }
}

class InboxSectionsTest {
    private fun item(key: String, at: Long, quiet: Boolean = false) =
        InboxItem(key, "pkg", key, SourceKind.Message, 1, at, quiet = quiet, lines = listOf("secret"))

    @Test fun quietRowsAreFoldedUnlessFlagged() {
        val s = InboxLogic.sections(listOf(item("a", 1), item("b", 2, true), item("c", 3, true)), setOf("c"), Group.All, emptyMap())
        assertEquals(listOf("c", "a"), s.main.map { it.key })
        assertEquals(listOf("b"), s.quiet.map { it.key })
    }

    @Test fun flaggedRowsOutliveTheirNotificationWithoutText() {
        val saved = InboxLogic.decodeFlag(InboxLogic.encodeFlag(item("a", 5)))!!
        assertTrue(saved.lines.isEmpty())
        val all = InboxLogic.merge(emptyList(), emptyList(), listOf(saved))
        assertEquals(listOf("a"), all.map { it.key })
        assertTrue(all[0].gone)
        assertEquals(0, InboxLogic.waiting(all))
    }

    @Test fun aClearedCallStaysClearedUntilTheyRingAgain() {
        val calls = InboxLogic.callItems(listOf(CallRow("+1", "Mum", 10)), "dialer")
        assertTrue(InboxLogic.merge(emptyList(), calls, clearedCalls = mapOf("call|Mum" to 10L)).isEmpty())
        val again = InboxLogic.callItems(listOf(CallRow("+1", "Mum", 11)), "dialer")
        assertEquals(1, InboxLogic.merge(emptyList(), again, clearedCalls = mapOf("call|Mum" to 10L)).size)
    }
}
