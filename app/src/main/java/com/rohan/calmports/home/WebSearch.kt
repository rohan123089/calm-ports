package com.rohan.calmports.home

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.speech.RecognizerIntent
import java.net.URLEncoder

/**
 * What search hands off beyond local results: Google app search, Google Drive search, voice, and
 * Lens. Each is handed to Google's own apps. Suggestions while typing are in [GoogleSuggest].
 */
object WebSearch {
    const val GOOGLE = "com.google.android.googlequicksearchbox"
    const val GOOGLE_DRIVE = "com.google.android.apps.docs"
    private const val LENS = "com.google.ar.lens"

    /** Google's "Web" view (udm=14): plain links, without the AI summary and the cards above them. */
    fun url(query: String): String = "https://www.google.com/search?udm=14&q=" + URLEncoder.encode(query.trim(), "UTF-8")

    /** Google Drive search URL for fallback when Drive doesn't expose ACTION_SEARCH directly. */
    fun driveUrl(query: String): String =
        "https://drive.google.com/drive/search?q=" + URLEncoder.encode(query.trim(), "UTF-8")

    /** The default browser, if one is set. */
    fun browser(ctx: Context): String? = ctx.packageManager
        .resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://")), PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName

    /** Open the query in the Google app directly (never Chrome unless Google app is absent). */
    fun openInGoogleApp(ctx: Context, query: String): Boolean {
        val q = query.trim()
        val intents = listOf(
            Intent(Intent.ACTION_WEB_SEARCH)
                .setPackage(GOOGLE)
                .apply { if (q.isNotEmpty()) putExtra(SearchManager.QUERY, q) },
            Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH)
                .setPackage(GOOGLE)
                .apply { if (q.isNotEmpty()) putExtra(SearchManager.QUERY, q) },
            Intent(Intent.ACTION_VIEW, Uri.parse(url(q)))
                .setPackage(GOOGLE),
            Intent(Intent.ACTION_WEB_SEARCH)
                .apply { if (q.isNotEmpty()) putExtra(SearchManager.QUERY, q) },
            Intent(Intent.ACTION_VIEW, Uri.parse(url(q))),
        )
        return startFirst(ctx, intents)
    }

    /** Open Google Drive searching for [query], falling back to Drive URL or launcher intent. */
    fun openGoogleDrive(ctx: Context, query: String): Boolean {
        val q = query.trim()
        val intents = buildList {
            if (q.isNotEmpty()) {
                add(
                    Intent(Intent.ACTION_SEARCH)
                        .setPackage(GOOGLE_DRIVE)
                        .putExtra(SearchManager.QUERY, q),
                )
                add(
                    Intent(Intent.ACTION_VIEW, Uri.parse(driveUrl(q)))
                        .setPackage(GOOGLE_DRIVE),
                )
                add(Intent(Intent.ACTION_VIEW, Uri.parse(driveUrl(q))))
            }
            ctx.packageManager.getLaunchIntentForPackage(GOOGLE_DRIVE)?.let(::add)
        }
        return startFirst(ctx, intents)
    }

    /** Speech to text. The words come back to us and go in the search box. */
    fun voice(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)

    /** The Lens app if it is installed, otherwise Lens inside the Google app. */
    fun lens(ctx: Context): Boolean {
        val ways = listOfNotNull(
            ctx.packageManager.getLaunchIntentForPackage(LENS),
            Intent(Intent.ACTION_VIEW, Uri.parse("google://lens")).setPackage(GOOGLE),
        )
        return startFirst(ctx, ways)
    }

    /**
     * Android does not look at the words when it compares two searches. If the last one is still open it takes the new one for the
     * same thing, brings the old page forward and drops the new words. So a search for one app starts that app's page over.
     */
    fun launching(intent: Intent): Intent {
        val search = intent.`package` != null && intent.hasExtra(SearchManager.QUERY)
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or if (search) Intent.FLAG_ACTIVITY_CLEAR_TASK else 0)
    }

    private fun startFirst(ctx: Context, intents: List<Intent>): Boolean {
        for (intent in intents) {
            try {
                ctx.startActivity(launching(intent))
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        return false
    }
}
