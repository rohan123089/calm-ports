package com.rohan.calmports.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddenAppsTest {
    @Test fun toggleAddsAndRemovesPackage() {
        val added = HiddenApps.toggle(emptySet(), "com.example.game")
        assertTrue("com.example.game" in added)
        val removed = HiddenApps.toggle(added, "com.example.game")
        assertFalse("com.example.game" in removed)
    }

    @Test fun serializeAndDeserializeRoundTrip() {
        val raw = HiddenApps.serialize(setOf("b.app", "a.app", " ", ""))
        assertEquals("a.app\nb.app", raw)
        assertEquals(setOf("a.app", "b.app"), HiddenApps.deserialize(raw))
        assertEquals(emptySet<String>(), HiddenApps.deserialize(null))
    }
}
