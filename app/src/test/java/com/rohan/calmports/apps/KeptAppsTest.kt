package com.rohan.calmports.apps

import com.rohan.calmports.ports.PortedApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeptAppsTest {
    private fun app(name: String) = PortedApp(name, name, name)
    private val maps = app("maps")

    @Test fun askedButStillInstalledIsNotShownYet() {
        val r = KeptApps.reconcile(KeptApps.keep(emptyList(), maps), setOf("maps"), emptyList())
        assertTrue(r.shelf.isEmpty())
        assertEquals(1, r.kept.size)
    }

    @Test fun goesOnTheShelfOnceGoneAndLeavesWhenBack() {
        val gone = KeptApps.reconcile(KeptApps.keep(emptyList(), maps), emptySet(), emptyList())
        assertEquals(listOf(maps), gone.shelf)
        val back = KeptApps.reconcile(gone.kept, setOf("maps"), emptyList())
        assertTrue(back.kept.isEmpty() && back.shelf.isEmpty())
    }

    @Test fun archivedInAndroidSettingsShowsToo() {
        val r = KeptApps.reconcile(KeptApps.keep(emptyList(), maps), emptySet(), listOf(app("bus"), maps))
        assertEquals(listOf("bus", "maps"), r.shelf.map { it.packageName })
    }

    @Test fun storedAndReadBack() {
        val kept = listOf(KeptApp("a.b", "Two\tWords", gone = true), KeptApp("c.d", "Plain"))
        assertEquals(listOf(KeptApp("a.b", "Two Words", true), KeptApp("c.d", "Plain")), KeptApps.deserialize(KeptApps.serialize(kept)))
        assertTrue(KeptApps.deserialize(null).isEmpty())
        assertTrue(KeptApps.deserialize("junk\n\n").isEmpty())
    }
}
