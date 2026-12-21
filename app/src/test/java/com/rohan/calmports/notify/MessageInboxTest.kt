package com.rohan.calmports.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MessageInboxTest {
    @Before fun reset() = MessageInbox.clearAll()

    @Test fun countsPerPersonAndPutsLatestFirst() {
        MessageInbox.record("com.whatsapp", "Mona", 1)
        MessageInbox.record("com.whatsapp", "Sam", 2)
        MessageInbox.record("com.whatsapp", "Mona", 3)
        val list = MessageInbox.list.value
        assertEquals(listOf("Mona", "Sam"), list.map { it.who })
        assertEquals(2, list.first().count)
    }

    @Test fun clearRemovesOnePerson() {
        MessageInbox.record("com.whatsapp", "Mona", 1)
        MessageInbox.record("com.whatsapp", "Sam", 2)
        MessageInbox.clear("com.whatsapp|Mona")
        assertEquals(listOf("Sam"), MessageInbox.list.value.map { it.who })
    }

    @Test fun appChatterIsNotAPerson() {
        assertTrue(MessageInbox.isNoise("WhatsApp", "WhatsApp", "3 new messages"))
        assertTrue(MessageInbox.isNoise("Mona", "WhatsApp", "Checking for new messages"))
        assertTrue(MessageInbox.isNoise("Mona", "WhatsApp", "5 new messages from 2 chats"))
        assertFalse(MessageInbox.isNoise("Mona", "WhatsApp", "dinner at 8?"))
    }

    @Test fun aRepostedNotificationIsNotCountedTwice() {
        MessageInbox.record("com.whatsapp", "Mona", 5, stamps = listOf(1, 2))
        MessageInbox.record("com.whatsapp", "Mona", 6, stamps = listOf(1, 2))
        MessageInbox.record("com.whatsapp", "Mona", 7, stamps = listOf(1, 2, 3))
        assertEquals(3, MessageInbox.list.value.single().count)
    }

    @Test fun clearedMessagesStayClearedButResolvedOnesMayReturn() {
        MessageInbox.record("com.whatsapp", "Mona", 1)
        MessageInbox.clear("com.whatsapp|Mona")
        MessageInbox.record("com.whatsapp", "Mona", 1)
        assertTrue(MessageInbox.list.value.isEmpty())
        MessageInbox.record("com.whatsapp", "Sam", 2)
        MessageInbox.resolve("com.whatsapp|Sam")
        MessageInbox.record("com.whatsapp", "Sam", 2)
        assertEquals(listOf("Sam"), MessageInbox.list.value.map { it.who })
    }

    @Test fun sensesQuestionsUrgencyAndLinks() {
        assertEquals(Signal.Question, MessageSense.signal("dinner at 8?", SourceKind.Message))
        assertEquals(Signal.Urgent, MessageSense.signal("Call me ASAP", SourceKind.Message))
        assertEquals(Signal.None, MessageSense.signal("see https://x.com/?q=1", SourceKind.Message))
        assertEquals(Signal.None, MessageSense.signal("Ready to save?", SourceKind.Email))
        assertEquals(listOf("https://x.com/a"), MessageSense.links("read this https://x.com/a."))
    }

    @Test fun groupChatNameDropsCountAndSender() {
        assertEquals("Study group", MessageSense.chatName("Study group (3 messages): Sam", null, true))
        assertEquals("Study group", MessageSense.chatName("Sam", "Study group", true))
        assertEquals("Mona", MessageSense.chatName("Mona (2 new messages)", null, false))
    }
}
