package com.rohan.calmports

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Lets Calm ports be offered as the phone's home app, and takes the offer away again.
 * Off means the home-app alias is disabled, so Android falls back to the Pixel launcher on its own.
 */
object HomeMode {
    private fun alias(ctx: Context) = ComponentName(ctx, "com.rohan.calmports.HomeAlias")

    fun isOn(ctx: Context): Boolean =
        ctx.packageManager.getComponentEnabledSetting(alias(ctx)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    /** Whether pressing Home actually lands here. */
    fun isDefault(ctx: Context): Boolean {
        val home = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
        return ctx.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == ctx.packageName
    }

    fun set(ctx: Context, on: Boolean) {
        ctx.packageManager.setComponentEnabledSetting(
            alias(ctx),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }
}
