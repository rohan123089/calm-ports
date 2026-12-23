package com.rohan.calmports.apps

import android.content.Context

/** Apps hidden from the app drawer list (still findable by typing their name in Search). */
object HiddenApps {
    private const val PREFS = "calm_home"
    private const val KEY = "hidden_apps"

    fun list(context: Context): Set<String> =
        deserialize(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    fun save(context: Context, packages: Set<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, serialize(packages))
            .apply()
    }

    fun toggle(current: Set<String>, packageName: String): Set<String> =
        if (packageName in current) current - packageName else current + packageName

    fun serialize(packages: Set<String>): String =
        packages.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString("\n")

    fun deserialize(raw: String?): Set<String> =
        raw?.lineSequence()?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet().orEmpty()
}
