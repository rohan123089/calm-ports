package com.rohan.calmports.home

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

/**
 * Hands a spoken or typed command (lights, thermostat, timers...) to Google's own app, which is what talks to
 * Google Home. Calm ports never talks to your devices itself and has no internet permission.
 * Whether Google acts on a typed command depends on your Google app and assistant settings.
 */
object AssistantHandoff {
    private const val GOOGLE = "com.google.android.googlequicksearchbox"

    fun send(ctx: Context, command: String): Boolean {
        val search = Intent(Intent.ACTION_WEB_SEARCH).setPackage(GOOGLE)
            .putExtra(SearchManager.QUERY, command).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(search); return true } catch (_: ActivityNotFoundException) {}
        val listen = Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { ctx.startActivity(listen); true } catch (_: ActivityNotFoundException) { false }
    }
}
