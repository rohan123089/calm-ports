package com.rohan.calmports.home

import android.app.SearchManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import com.rohan.calmports.service.SessionPolicy
import java.lang.ref.WeakReference

/**
 * Holds and triggers a user-bound Google Search app widget so Calm ports can launch the exact
 * search engine underneath its black-and-white overlay without hardcoding private Activity names.
 * Falls back to public GLOBAL_SEARCH / WEB_SEARCH intents if no widget is bound.
 */
object SearchWidgetHost {
    const val GOOGLE_PACKAGE = SessionPolicy.GOOGLE_SEARCH_PACKAGE
    const val HOST_ID = 0x43414C4D // "CALM"
    private const val PREFS = "calm_search_widget"
    private const val KEY_WIDGET_ID = "widget_id"

    private val NON_SEARCH_DESCRIPTIONS = listOf(
        "voice", "mic", "microphone", "lens", "camera", "song", "music", "sound",
        "ai mode", "gemini", "discover", "doodle", "profile", "account", "weather",
    )

    private val NON_SEARCH_PROVIDER_WORDS = listOf(
        "discover", "weather", "finance", "at a glance", "sound", "song",
        "voice", "ai mode", "lens", "news", "sports", "stock", "gemini", "circle",
    )

    @Volatile private var attachedView: WeakReference<AppWidgetHostView>? = null
    @Volatile private var attachedWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var host: AppWidgetHost? = null

    fun host(context: Context): AppWidgetHost {
        val existing = host
        if (existing != null) return existing
        return AppWidgetHost(context.applicationContext, HOST_ID).also { host = it }
    }

    fun boundWidgetId(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)

    fun saveWidgetId(context: Context, id: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_WIDGET_ID, id).apply()
    }

    fun clearWidget(context: Context) {
        val oldId = boundWidgetId(context)
        if (oldId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            runCatching { host(context).deleteAppWidgetId(oldId) }
        }
        attachedView = null
        attachedWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        saveWidgetId(context, AppWidgetManager.INVALID_APPWIDGET_ID)
    }

    /** Replace the previously bound widget ID without losing the old binding if a new bind is canceled. */
    fun replaceWidgetId(context: Context, newId: Int) {
        val oldId = boundWidgetId(context)
        if (oldId != AppWidgetManager.INVALID_APPWIDGET_ID && oldId != newId) {
            runCatching { host(context).deleteAppWidgetId(oldId) }
        }
        saveWidgetId(context, newId)
        attachedWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    }

    fun isBound(context: Context): Boolean {
        val id = boundWidgetId(context)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return false
        return AppWidgetManager.getInstance(context).getAppWidgetInfo(id) != null
    }

    /** Attach the currently inflated Google Search widget view (kept behind Calm ports UI). */
    fun attachView(view: AppWidgetHostView?, widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID) {
        attachedView = view?.let(::WeakReference)
        attachedWidgetId = if (view != null) widgetId else AppWidgetManager.INVALID_APPWIDGET_ID
    }

    /** Create an [AppWidgetHostView] for the bound widget id, if valid. */
    fun createBoundView(context: Context): AppWidgetHostView? {
        val id = boundWidgetId(context)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return null
        val info = AppWidgetManager.getInstance(context).getAppWidgetInfo(id) ?: return null
        return runCatching { host(context).createView(context, id, info) }.getOrNull()
    }

    fun attachedId(): Int = attachedWidgetId

    /** Locate the Google app's compact Search bar widget provider, excluding Discover/Voice/AI cards. */
    fun findGoogleSearchProvider(context: Context): AppWidgetProviderInfo? {
        val manager = AppWidgetManager.getInstance(context)
        val candidates = manager.installedProviders.filter { it.provider.packageName == GOOGLE_PACKAGE }
        if (candidates.isEmpty()) return null
        return candidates
            .sortedWith(
                compareByDescending<AppWidgetProviderInfo> { isSearchProvider(it, context) }
                    .thenByDescending { info ->
                        val cls = info.provider.className.lowercase()
                        "searchwidget" in cls || "qsb" in cls
                    }
                    .thenBy { it.minHeight },
            )
            .firstOrNull()
    }

    internal fun isSearchProviderMatch(label: String, className: String): Boolean {
        val l = label.lowercase()
        val c = className.lowercase()
        if (NON_SEARCH_PROVIDER_WORDS.any { it in l || it in c }) return false
        return "search" in l || "search" in c || "qsb" in c
    }

    private fun isSearchProvider(info: AppWidgetProviderInfo, context: Context): Boolean {
        val label = runCatching { info.loadLabel(context.packageManager) }.getOrNull().orEmpty()
        return isSearchProviderMatch(label, info.provider.className)
    }

    /** Build an intent asking Android to bind the Google Search widget (or pick one manually). */
    fun bindOrPickIntent(context: Context): Pair<Int, Intent>? {
        val widgetHost = host(context)
        val widgetId = runCatching { widgetHost.allocateAppWidgetId() }.getOrNull() ?: return null
        val provider = findGoogleSearchProvider(context)
        val intent = if (provider != null) {
            Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
        } else {
            Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        }
        return widgetId to intent
    }

    /** True if the widget provider is already allowed to bind silently without showing a dialog. */
    fun trySilentBind(context: Context, provider: ComponentName): Int? {
        val manager = AppWidgetManager.getInstance(context)
        val id = runCatching { host(context).allocateAppWidgetId() }.getOrNull() ?: return null
        val ok = runCatching { manager.bindAppWidgetIdIfAllowed(id, provider) }.getOrDefault(false)
        if (ok) {
            replaceWidgetId(context, id)
            return id
        }
        runCatching { host(context).deleteAppWidgetId(id) }
        return null
    }

    /**
     * Trigger Google Search through the bound widget's own click handler first (exact widget
     * behavior), then fall back to public GLOBAL_SEARCH / WEB_SEARCH intents.
     */
    fun triggerSearch(context: Context, query: String = ""): Boolean {
        if (query.isBlank() && clickWidgetBar()) return true
        return launchFallbackIntent(context, query)
    }

    private fun clickWidgetBar(): Boolean {
        val root = attachedView?.get() ?: return false
        val target = findSearchBarTarget(root) ?: return false
        return runCatching { target.performClick() }.getOrDefault(false)
    }

    /** Pure scoring helper so picking the bar target out of nested clickable views is unit-testable. */
    internal fun isNonSearchDescription(description: String?): Boolean {
        val d = description?.trim()?.lowercase().orEmpty()
        if (d.isEmpty()) return false
        return NON_SEARCH_DESCRIPTIONS.any { it in d }
    }

    /** Walk a bound widget view tree to pick the main search bar target (ignoring Logo/Voice/Lens/AI). */
    private fun findSearchBarTarget(root: View): View? {
        var best: View? = null
        var bestScore = Int.MIN_VALUE
        fun score(v: View): Int {
            val desc = v.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val w = if (v.width > 0) v.width else v.measuredWidth
            val descBonus = when {
                "google search" in desc || desc == "search" -> 10_000
                "search" in desc -> 5_000
                desc == "google" -> -2_000
                else -> 0
            }
            return descBonus + w
        }
        fun visit(v: View) {
            if (v.visibility != View.VISIBLE) return
            val desc = v.contentDescription?.toString()
            if (v.isClickable && !isNonSearchDescription(desc)) {
                val s = score(v)
                if (best == null || s > bestScore) {
                    best = v
                    bestScore = s
                }
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) visit(v.getChildAt(i))
            }
        }
        visit(root)
        return best ?: root.takeIf { it.isClickable }
    }

    private fun launchFallbackIntent(context: Context, query: String): Boolean {
        val intents = buildList {
            // Prefer GLOBAL_SEARCH first so universal/on-device suggestions stay included.
            add(
                Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH)
                    .setPackage(GOOGLE_PACKAGE)
                    .apply { if (query.isNotBlank()) putExtra(SearchManager.QUERY, query) },
            )
            add(
                Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH)
                    .apply { if (query.isNotBlank()) putExtra(SearchManager.QUERY, query) },
            )
            add(
                Intent(Intent.ACTION_WEB_SEARCH)
                    .setPackage(GOOGLE_PACKAGE)
                    .apply { if (query.isNotBlank()) putExtra(SearchManager.QUERY, query) },
            )
        }
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        return false
    }
}
