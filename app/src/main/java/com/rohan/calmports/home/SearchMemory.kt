package com.rohan.calmports.home

import android.content.Context
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

/** Something chosen from search before: an app, a person, a file, or a Google search. */
data class Remembered(
    val key: String,
    val label: String,
    /** What was typed when it was last chosen. */
    val typed: String,
    val uses: Int,
    val lastMs: Long,
    /** Times chosen at night, in the morning, in the afternoon and in the evening. */
    val bands: List<Int> = List(4) { 0 },
)

/**
 * What search learns from what you pick, so the likeliest thing comes first: how often, how lately,
 * at what time of day, and after typing what. Pure; [SearchMemoryStore] keeps it on the phone.
 */
object SearchMemory {
    const val MAX = 300
    const val MAX_BOOST = 25
    private const val DAY_MS = 86_400_000.0
    private const val WEB = "web:"

    fun webKey(text: String) = WEB + text.trim().lowercase(Locale.ROOT)

    /** Ids of events and to-dos hold a position that shifts, so those are remembered by name. */
    fun keyOf(entry: SearchEntry): String =
        if (entry.kind == SearchKind.App) entry.id else "${entry.kind.name}|${entry.title.trim().lowercase(Locale.ROOT)}"

    fun isWeb(item: Remembered) = item.key.startsWith(WEB)

    /** 0 night, 1 morning, 2 afternoon, 3 evening. */
    fun band(hour: Int): Int = (hour / 6).coerceIn(0, 3)

    fun record(items: List<Remembered>, key: String, label: String, typed: String, nowMs: Long, hour: Int, max: Int = MAX): List<Remembered> {
        val name = clean(label)
        if (name.isEmpty()) return items
        val old = items.firstOrNull { it.key == key }
        val at = band(hour)
        val bands = (old?.bands ?: List(4) { 0 }).mapIndexed { i, n -> if (i == at) n + 1 else n }
        val next = Remembered(clean(key), name, clean(typed).lowercase(Locale.ROOT), (old?.uses ?: 0) + 1, nowMs, bands)
        return (listOf(next) + items.filterNot { it.key == key }).sortedByDescending { weight(it, nowMs) }.take(max)
    }

    fun forget(items: List<Remembered>, key: String): List<Remembered> = items.filterNot { it.key == key }

    /** Uses, halved every two weeks. */
    fun weight(item: Remembered, nowMs: Long): Double =
        item.uses * 0.5.pow(((nowMs - item.lastMs).coerceAtLeast(0) / DAY_MS) / 14)

    /** 0 to [MAX_BOOST]: how much sooner this should come up for [query] right now. */
    fun boost(item: Remembered, query: String, nowMs: Long, hour: Int): Int {
        val often = (5 * ln(1 + weight(item, nowMs))).coerceAtMost(12.0)
        val nowish = if (item.uses >= 3) 5.0 * item.bands[band(hour)] / item.uses else 0.0
        val q = query.trim().lowercase(Locale.ROOT)
        val sameStart = q.isNotEmpty() && item.typed.isNotEmpty() && (item.typed.startsWith(q) || q.startsWith(item.typed))
        return (often + nowish + if (sameStart) 8 else 0).toInt().coerceIn(0, MAX_BOOST)
    }

    /** Past Google searches that carry on from what is typed, likeliest first. */
    fun webMatches(items: List<Remembered>, query: String, nowMs: Long, hour: Int): List<Remembered> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()
        return items.filter { isWeb(it) && it.label.lowercase(Locale.ROOT).startsWith(q) }
            .sortedByDescending { boost(it, query, nowMs, hour) }
    }

    fun serialize(items: List<Remembered>): String = items.joinToString("\n") {
        listOf(it.key, it.label, it.typed, it.uses, it.lastMs, it.bands.joinToString(",")).joinToString("\t")
    }

    fun deserialize(raw: String?): List<Remembered> = raw.orEmpty().lineSequence().mapNotNull { line ->
        val f = line.split('\t')
        if (f.size != 6 || f[0].isEmpty()) return@mapNotNull null
        val bands = f[5].split(',').mapNotNull { it.toIntOrNull() }
        if (bands.size != 4) return@mapNotNull null
        Remembered(f[0], f[1], f[2], f[3].toIntOrNull() ?: return@mapNotNull null, f[4].toLongOrNull() ?: return@mapNotNull null, bands)
    }.toList()

    private fun clean(s: String) = s.replace(Regex("\\s+"), " ").trim().take(200)
}

/** Stays on the phone; the app has no backup. */
object SearchMemoryStore {
    private const val PREFS = "calm_search"
    private const val KEY = "memory"
    private const val GOOGLE = "google_suggestions"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(ctx: Context): List<Remembered> = SearchMemory.deserialize(prefs(ctx).getString(KEY, null))

    fun save(ctx: Context, items: List<Remembered>) = prefs(ctx).edit().putString(KEY, SearchMemory.serialize(items)).apply()

    /** Whether typing in Search asks Google for suggestions. */
    fun googleOn(ctx: Context): Boolean = prefs(ctx).getBoolean(GOOGLE, true)

    fun setGoogle(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(GOOGLE, on).apply()
}
