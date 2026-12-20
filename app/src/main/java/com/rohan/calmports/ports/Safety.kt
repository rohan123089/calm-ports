package com.rohan.calmports.ports

/**
 * Apps that never open calmly. Their screens carry money, passwords, permissions or system
 * settings, and a plain-text copy of them (or a copied export) is not worth the risk. No override.
 */
object Safety {
    private val exact = setOf(
        "com.android.settings",
        "com.android.systemui",
        "com.android.vending",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.google.android.gms",
        "com.google.android.apps.walletnfc",
        "com.google.android.apps.nbu.paisa.user",
        "com.agilebits.onepassword",
        "com.x8bit.bitwarden",
        "com.lastpass.lpandroid",
        "com.google.android.apps.authenticator2",
        "com.authy.authy",
    )

    /** Package names containing any of these are treated as money or password apps. */
    private val words = listOf(
        "bank", "paypal", "venmo", "revolut", "monzo", "wallet", "payments", "password", "keepass",
        "bitwarden", "onepassword", "authenticator", "wise.android", "cashapp", "squareup", "crypto", "coinbase",
    )

    fun blocked(packageName: String): Boolean {
        val p = packageName.lowercase()
        return p in exact || words.any { it in p }
    }
}
