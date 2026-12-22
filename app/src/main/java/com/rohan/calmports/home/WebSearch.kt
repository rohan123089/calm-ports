package com.rohan.calmports.home

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.speech.RecognizerIntent
import java.net.URLEncoder

/**
 * What the Pixel search bar does beyond finding apps: web search, voice and Lens. Each is handed to
 * the browser or to Google's own apps, so Calm ports still needs no internet or microphone permission.
 */
object WebSearch {
    private const val GOOGLE = "com.google.android.googlequicksearchbox"
    private const val LENS = "com.google.ar.lens"

    /** Google's "Web" view (udm=14): plain links, without the AI summary and the cards above them. */
    fun url(query: String): String = "https://www.google.com/search?udm=14&q=" + URLEncoder.encode(query.trim(), "UTF-8")

    /** The default browser, if one is set. */
    fun browser(ctx: Context): String? = ctx.packageManager
        .resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://")), PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName

    /** Speech to text. The words come back to us and go in the search box. */
    fun voice(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)

    /** The Lens app if it is installed, otherwise Lens inside the Google app. */
    fun lens(ctx: Context): Boolean {
        val ways = listOfNotNull(
            ctx.packageManager.getLaunchIntentForPackage(LENS),
            Intent(Intent.ACTION_VIEW, Uri.parse("google://lens")).setPackage(GOOGLE),
        )
        for (way in ways) {
            try {
                ctx.startActivity(way.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        return false
    }
}
