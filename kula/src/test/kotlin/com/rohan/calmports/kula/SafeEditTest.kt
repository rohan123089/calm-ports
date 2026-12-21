package com.rohan.calmports.kula

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SafeEditTest {

    @Test
    fun unchangedFingerprintAppliesTransform() {
        val snap = SafeEdit.Snapshot("line1\nline2")
        val result = SafeEdit.apply(snap, "line1\nline2") { it.replace("line2", "line2-done") }
        assertEquals(SafeEdit.Result.Written("line1\nline2-done"), result)
    }

    @Test
    fun changedFingerprintRetriesTransformAgainstFreshText() {
        val snap = SafeEdit.Snapshot("- [ ] A\n- [ ] B")
        val fresh = "- [ ] A\n- [ ] B\n- [ ] C"
        val result = SafeEdit.apply(snap, fresh) { it.replace("- [ ] B", "- [x] B") }
        assertEquals(SafeEdit.Result.Written("- [ ] A\n- [x] B\n- [ ] C"), result)
    }

    @Test
    fun changedFingerprintWithNoOpTransformReturnsChangedOnOtherDevice() {
        val snap = SafeEdit.Snapshot("alpha")
        val result = SafeEdit.apply(snap, "alpha updated") { it }
        assertEquals(SafeEdit.Result.ChangedOnOtherDevice, result)
    }

    @Test
    fun changedFingerprintWithNullTransformReturnsChangedOnOtherDevice() {
        val snap = SafeEdit.Snapshot("alpha")
        val result = SafeEdit.apply(snap, "beta") { null }
        assertEquals(SafeEdit.Result.ChangedOnOtherDevice, result)
    }

    @Test
    fun unchangedFingerprintWithNullTransformReturnsTransformMissed() {
        val snap = SafeEdit.Snapshot("alpha")
        val result = SafeEdit.apply(snap, "alpha") { null }
        assertEquals(SafeEdit.Result.TransformMissed, result)
    }

    @Test
    fun fingerprintOfIsDeterministicAndSensitiveToChanges() {
        assertEquals(SafeEdit.fingerprintOf("hello"), SafeEdit.fingerprintOf("hello"))
        assertNotEquals(SafeEdit.fingerprintOf("hello"), SafeEdit.fingerprintOf("hellp"))
        assertNotEquals(SafeEdit.fingerprintOf("hello"), SafeEdit.fingerprintOf("hello "))
    }
}
