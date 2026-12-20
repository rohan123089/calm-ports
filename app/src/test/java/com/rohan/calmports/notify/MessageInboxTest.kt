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
}
