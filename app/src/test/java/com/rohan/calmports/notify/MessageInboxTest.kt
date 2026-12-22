package com.rohan.calmports.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MessageInboxTest {
    @Before fun reset() = MessageInbox.clearAll()

    private fun post(
        sbnKey: String,
        who: String,
        at: Long,
        lines: List<String> = listOf("hi"),
        quiet: Boolean = false,
        group: String = "g",
        summary: Boolean = false,
        pkg: String = "com.whatsapp",
    ) = MessageInbox.post(Incoming(sbnKey, pkg, who, lines, lines.size, at, quiet, group, summary))

    private val list get() = MessageInbox.list.value

    @Test fun anUpdateReplacesItsRowAndDoesNotCountTwice() {
        post("1", "Mona", 1, listOf("a"))
        post("1", "Mona", 2, listOf("a", "b"))
        post("1", "Mona", 2, listOf("a", "b"))
        assertEquals(1, list.size)
        assertEquals(2, list[0].count)
        assertEquals(listOf("a", "b"), list[0].lines)
    }

    @Test fun separateMailsFromOnePersonShareARowNewestFirst() {
        post("1", "Mona", 1, listOf("first"))
        post("2", "Sam", 2)
        post("3", "Mona", 3, listOf("second"))
        assertEquals(listOf("Mona", "Sam"), list.map { it.who })
        assertEquals(2, list[0].count)
        assertEquals(listOf("first", "second"), list[0].lines)
        assertEquals(setOf("1", "3"), list[0].sbnKeys)
    }

    @Test fun aDismissedNotificationLeaves() {
        post("1", "Mona", 1)
        post("2", "Mona", 2)
        MessageInbox.remove("2")
        assertEquals(1, list[0].count)
        MessageInbox.remove("1")
        assertTrue(list.isEmpty())
    }

    @Test fun quietOnlyWhenEveryNotificationIsQuiet() {
        post("1", "Mona", 1, quiet = true)
        assertTrue(list[0].quiet)
        post("2", "Mona", 2)
        assertFalse(list[0].quiet)
        MessageInbox.setQuiet(mapOf("1" to true, "2" to true))
        assertTrue(list[0].quiet)
    }

    @Test fun aGroupSummaryCountsOnlyWhenItStandsAlone() {
        post("s", "me@mail.com", 5, group = "x", summary = true)
        assertEquals(1, list.size)
        post("1", "Mona", 4, group = "x")
        assertEquals(listOf("Mona"), list.map { it.who })
    }

    @Test fun appChatterIsNotAPerson() {
        assertTrue(MessageInbox.isNoise("WhatsApp", "WhatsApp", "3 new messages"))
        assertTrue(MessageInbox.isNoise("Mona", "WhatsApp", "Checking for new messages"))
        assertTrue(MessageInbox.isNoise("Mona", "WhatsApp", "5 new messages from 2 chats"))
        assertFalse(MessageInbox.isNoise("Mona", "WhatsApp", "dinner at 8?"))
    }

    @Test fun urgentStaysButAQuestionIsAnsweredByWhatFollows() {
        fun send(key: String, at: Long, signal: Signal, links: List<String> = emptyList()) = MessageInbox.post(
            Incoming(key, "com.whatsapp", "Mona", listOf("x"), 1, at, false, signal = signal, links = links),
        )
        send("1", 1, Signal.Question, listOf("https://a.test"))
        send("2", 2, Signal.None, listOf("https://b.test"))
        assertEquals(Signal.None, list[0].signal)
        assertEquals(listOf("https://b.test", "https://a.test"), list[0].links)
        send("3", 3, Signal.Urgent)
        send("4", 4, Signal.None)
        assertEquals(Signal.Urgent, list[0].signal)
    }

    @Test fun syncReplacesMirrorAtomicallyAndRemovesGoneRows() {
        post("1", "Mona", 10, listOf("old"))
        post("2", "Sam", 20, listOf("gone"))
        MessageInbox.sync(
            listOf(
                Incoming("1", "com.whatsapp", "Mona", listOf("new"), 1, 30, false),
                Incoming("3", "com.whatsapp", "Priya", listOf("hello"), 1, 40, false),
            ),
        )
        assertEquals(listOf("Priya", "Mona"), list.map { it.who })
        assertEquals(listOf("new"), list[1].lines)
        assertEquals(30L, list[1].at)
        // Empty sync clears everything cleanly.
        MessageInbox.sync(emptyList())
        assertTrue(list.isEmpty())
    }

    @Test fun replyStoreRetainsOnlyLiveSbnKeys() {
        com.rohan.calmports.inbox.ReplyStore.clearAll()
        com.rohan.calmports.inbox.ReplyStore.put("wa|Mona", "1", com.rohan.calmports.inbox.ReplyHandle { true })
        com.rohan.calmports.inbox.ReplyStore.put("wa|Sam", "2", com.rohan.calmports.inbox.ReplyHandle { true })
        com.rohan.calmports.inbox.ReplyStore.retainBySbn(setOf("1"))
        assertTrue(com.rohan.calmports.inbox.ReplyStore.canReply("wa|Mona"))
        assertFalse(com.rohan.calmports.inbox.ReplyStore.canReply("wa|Sam"))
    }

    @Test fun messageSense() {
        assertEquals(Signal.Urgent, MessageSense.signal("call me ASAP", SourceKind.Message))
        assertEquals(Signal.Question, MessageSense.signal("are you free", SourceKind.Message))
        assertEquals(Signal.None, MessageSense.signal("Big sale, are you in?", SourceKind.Email))
        assertEquals(Signal.None, MessageSense.signal("see https://a.test/?q=1", SourceKind.Message))
        assertEquals(listOf("https://a.test/x"), MessageSense.links("see https://a.test/x."))
        assertEquals("Study group", MessageSense.chatName("Study group (3 messages): Sam", "Study group", true))
    }
}
