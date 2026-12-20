package com.rohan.calmports.ports

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyTest {
    @Test fun blocksMoneyPasswordsAndSystem() {
        listOf("com.android.settings", "com.monzo.android", "com.bitwarden.mobile", "uk.co.hsbc.hsbcukmobilebanking", "com.google.android.permissioncontroller")
            .forEach { assertTrue(it, Safety.blocked(it)) }
    }

    @Test fun allowsNormalApps() {
        listOf("com.whatsapp", "com.google.android.youtube", "com.instagram.android").forEach { assertFalse(it, Safety.blocked(it)) }
    }
}
