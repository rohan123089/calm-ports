package com.rohan.calmports.modes

import android.content.Context
import android.provider.Settings

/**
 * Turns system grayscale (the colour-correction "monochromacy" display filter) on or off.
 * Needs WRITE_SECURE_SETTINGS, which only adb can grant. Never throws when not granted.
 */
object GrayscaleController {
    const val ADB_COMMAND = "adb shell pm grant com.rohan.calmports android.permission.WRITE_SECURE_SETTINGS"

    private const val ENABLED = "accessibility_display_daltonizer_enabled"
    private const val TYPE = "accessibility_display_daltonizer"

    fun canWrite(ctx: Context): Boolean =
        ctx.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    fun isOn(ctx: Context): Boolean = try {
        Settings.Secure.getInt(ctx.contentResolver, ENABLED, 0) == 1 &&
            Settings.Secure.getInt(ctx.contentResolver, TYPE, -1) == 0
    } catch (_: Exception) {
        false
    }

    /** Returns true if the setting was written. */
    fun set(ctx: Context, on: Boolean): Boolean {
        if (!canWrite(ctx)) return false
        return try {
            val cr = ctx.contentResolver
            if (on) {
                Settings.Secure.putInt(cr, TYPE, 0)
                Settings.Secure.putInt(cr, ENABLED, 1)
            } else {
                Settings.Secure.putInt(cr, ENABLED, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
