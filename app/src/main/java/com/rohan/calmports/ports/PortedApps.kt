package com.rohan.calmports.ports

import android.content.Context
import android.content.Intent

/** An app that can be opened calmly. */
data class PortedApp(val id: String, val label: String, val packageName: String)

/** Every app opens normally until it is switched to calm in Settings; [chosen] are the calm ones. */
object PortedApps {
    private const val PREFS = "calm_apps"
    private const val KEY = "chosen"

    /** Put on Home the first time, if installed. Being on Home does not make an app calm. */
    val homeSuggestions = listOf(
        "com.whatsapp", "com.whatsapp.w4b", "com.google.android.youtube", "com.instagram.android",
    )

    /**
     * Apps you watch rather than read. Tapping a row here opens it in the real app (with the small
     * "Calm" button to come back), so the list stays words and the video or photo shows when you ask.
     */
    val watchOnOpen = setOf("com.google.android.youtube", "com.instagram.android")

    fun launchable(context: Context): List<PortedApp> {
        val pm = context.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != context.packageName }
            .map { (pkg, label) -> PortedApp(pkg, label, pkg) }
            .sortedBy { it.label.lowercase() }
    }

    fun chosenPackages(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY, null).orEmpty()
    }

    fun chosen(context: Context): List<PortedApp> {
        val picked = chosenPackages(context)
        return launchable(context).filter { it.packageName in picked && !Safety.blocked(it.packageName) }
    }

    fun choose(context: Context, packageName: String, on: Boolean) {
        val next = chosenPackages(context).toMutableSet().apply { if (on) add(packageName) else remove(packageName) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, next).apply()
    }
}
