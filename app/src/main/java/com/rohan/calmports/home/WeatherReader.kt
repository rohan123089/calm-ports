package com.rohan.calmports.home

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Calm text-only weather snapshot for the Home screen. */
data class Weather(
    val temp: Int,
    val condition: String,
    val unit: String,
) {
    /** Compact display label, e.g. `57° · Cloudy`. */
    fun display(): String = "$temp\u00B0" + if (condition.isEmpty()) "" else " \u00B7 $condition"
}

/** Why the last try came back with nothing. */
enum class WeatherProblem { LocationOff, NoLocation, NoAnswer }

/** Pure formatting and parsing helpers for Open-Meteo responses (no API key, no account). */
object WeatherFormat {
    private val FAHRENHEIT_COUNTRIES = setOf("US", "LR", "MM", "BS", "BZ", "KY", "PW", "PR", "GU", "VI", "AS", "MP")
    private val CURRENT_BLOCK = Regex(""""current"\s*:\s*\{([^}]*)\}""")
    private val TEMP_FIELD = Regex(""""temperature_2m"\s*:\s*(-?\d+(?:\.\d+)?)""")
    private val CODE_FIELD = Regex(""""weather_code"\s*:\s*(\d+)""")

    fun useFahrenheit(locale: Locale = Locale.getDefault()): Boolean =
        locale.country.uppercase(Locale.ROOT) in FAHRENHEIT_COUNTRIES

    /** Rounds coordinates to 2 decimal places (~1 km) before building the Open-Meteo request URL. */
    fun url(lat: Double, lon: Double, fahrenheit: Boolean): String {
        val safeLat = if (lat.isFinite()) lat.coerceIn(-90.0, 90.0) else 0.0
        val safeLon = if (lon.isFinite()) lon.coerceIn(-180.0, 180.0) else 0.0
        val rLat = (safeLat * 100.0).roundToInt() / 100.0
        val rLon = (safeLon * 100.0).roundToInt() / 100.0
        val unitParam = if (fahrenheit) "fahrenheit" else "celsius"
        return String.format(
            Locale.ROOT,
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code&temperature_unit=%s",
            rLat,
            rLon,
            unitParam,
        )
    }

    /** Parses an Open-Meteo `current` JSON payload into a calm [Weather] summary. */
    fun parse(json: String, fahrenheit: Boolean): Weather? {
        val current = CURRENT_BLOCK.find(json)?.groupValues?.get(1) ?: return null
        val temp = TEMP_FIELD.find(current)?.groupValues?.get(1)?.toDoubleOrNull()?.roundToInt() ?: return null
        val code = CODE_FIELD.find(current)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return Weather(temp = temp, condition = condition(code), unit = if (fahrenheit) "F" else "C")
    }

    /** What Home shows: the weather, or plainly why there is none. */
    fun homeLabel(weather: Weather?, granted: Boolean, loading: Boolean, problem: WeatherProblem? = null): String = when {
        weather != null -> weather.display()
        !granted -> "Turn on weather"
        loading -> "Getting weather"
        else -> when (problem) {
            WeatherProblem.LocationOff -> "Location is off"
            WeatherProblem.NoLocation -> "No location yet, retry"
            WeatherProblem.NoAnswer -> "Can't load weather, retry"
            null -> "No weather, tap to retry"
        }
    }

    /** Maps WMO weather interpretation codes to short calm words. */
    fun condition(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        51, 53, 55, 56, 57 -> "Drizzle"
        61, 63, 65, 66, 67 -> "Rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Showers"
        85, 86 -> "Snow showers"
        95, 96, 99 -> "Thunderstorm"
        else -> ""
    }
}

/**
 * Fetches approximate-location weather quietly from Open-Meteo (free, no key, no account) and
 * caches the result for 30 minutes. Uses only rounded `ACCESS_COARSE_LOCATION` coordinates.
 */
object WeatherReader {
    private const val PREFS = "calm_weather"
    private const val KEY_TEMP = "temp"
    private const val KEY_CONDITION = "condition"
    private const val KEY_UNIT = "unit"
    private const val KEY_UPDATED_MS = "updated_ms"
    private const val KEY_ATTEMPT_MS = "attempt_ms"
    private const val TIMEOUT_MS = 5000
    private const val LOCATION_TIMEOUT_MS = 12_000L
    private const val FAIL_COOLDOWN_MS = 60L * 1000L
    const val DEFAULT_MAX_AGE_MS = 30L * 60L * 1000L
    /** Past this, saying nothing is better than saying what it was. */
    const val SHOW_FOR_MS = 90L * 60L * 1000L
    /** A remembered place older than this may be the last town you were in. */
    private const val PLACE_FRESH_MS = 15L * 60L * 1000L
    private const val PLACE_USABLE_MS = 2L * 60L * 60L * 1000L

    @Volatile var problem: WeatherProblem? = null
        private set
    private val oneAtATime = Mutex()

    fun hasPermission(ctx: Context): Boolean = runCatching {
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun cached(ctx: Context, nowMs: Long = System.currentTimeMillis()): Weather? = runCatching {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_TEMP)) return@runCatching null
        if (nowMs - prefs.getLong(KEY_UPDATED_MS, 0L) !in 0 until SHOW_FOR_MS) return@runCatching null
        val condition = prefs.getString(KEY_CONDITION, null) ?: return@runCatching null
        val unit = prefs.getString(KEY_UNIT, "C") ?: "C"
        Weather(prefs.getInt(KEY_TEMP, 0), condition, unit)
    }.getOrNull()

    /**
     * Returns cached weather if fresh, else fetches using rounded coarse location.
     * A request that has started always finishes: Home reopening cancels whoever asked, and the next
     * caller waits for that same answer instead of being turned away by the cooldown.
     */
    suspend fun fetchIfStale(ctx: Context, force: Boolean = false, maxAgeMs: Long = DEFAULT_MAX_AGE_MS): Weather? {
        val appCtx = ctx.applicationContext ?: ctx
        if (!hasPermission(appCtx)) return null
        return load(appCtx, force, maxAgeMs, locationOn = { locationOn(appCtx) }, locate = { getCoarseLocation(appCtx) }, get = ::httpGet)
    }

    internal suspend fun load(
        ctx: Context,
        force: Boolean,
        maxAgeMs: Long,
        locationOn: () -> Boolean,
        locate: suspend () -> Location?,
        get: (String) -> String?,
    ): Weather? = withContext(NonCancellable + Dispatchers.IO) {
        oneAtATime.withLock {
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val prev = cached(ctx)
            val nowMs = System.currentTimeMillis()
            if (!force && prev != null && nowMs - prefs.getLong(KEY_UPDATED_MS, 0L) in 0 until maxAgeMs) return@withLock prev
            if (!force && nowMs - prefs.getLong(KEY_ATTEMPT_MS, 0L) in 0 until FAIL_COOLDOWN_MS) return@withLock prev
            prefs.edit().putLong(KEY_ATTEMPT_MS, nowMs).apply()

            val loc = runCatching { locate() }.getOrNull()?.takeIf { it.latitude.isFinite() && it.longitude.isFinite() }
            if (loc == null) {
                problem = if (locationOn()) WeatherProblem.NoLocation else WeatherProblem.LocationOff
                return@withLock prev
            }
            val fahrenheit = WeatherFormat.useFahrenheit()
            val parsed = runCatching { get(WeatherFormat.url(loc.latitude, loc.longitude, fahrenheit)) }.getOrNull()
                ?.let { WeatherFormat.parse(it, fahrenheit) }
            if (parsed == null) {
                problem = WeatherProblem.NoAnswer
                return@withLock prev
            }
            problem = null
            prefs.edit()
                .putInt(KEY_TEMP, parsed.temp)
                .putString(KEY_CONDITION, parsed.condition)
                .putString(KEY_UNIT, parsed.unit)
                .putLong(KEY_UPDATED_MS, System.currentTimeMillis())
                .apply()
            parsed
        }
    }

    private fun locationOn(ctx: Context): Boolean =
        runCatching { ctx.getSystemService(LocationManager::class.java).isLocationEnabled }.getOrDefault(true)

    @SuppressLint("MissingPermission")
    private suspend fun getCoarseLocation(ctx: Context): Location? {
        val lm = runCatching { ctx.getSystemService(LocationManager::class.java) }.getOrNull() ?: return null
        val providers = listOf(
            LocationManager.FUSED_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )
        val bestLast = providers
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
        val age = bestLast?.let { System.currentTimeMillis() - it.time } ?: Long.MAX_VALUE
        if (age < PLACE_FRESH_MS) return bestLast
        // One provider can stay silent, for example indoors, so ask each in turn.
        for (p in providers) {
            if (p == LocationManager.PASSIVE_PROVIDER || !runCatching { lm.isProviderEnabled(p) }.getOrDefault(false)) continue
            currentFrom(lm, p, ctx)?.let { return it }
        }
        return bestLast.takeIf { age < PLACE_USABLE_MS }
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentFrom(lm: LocationManager, provider: String, ctx: Context): Location? =
        withTimeoutOrNull(LOCATION_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { runCatching { signal.cancel() } }
                try {
                    lm.getCurrentLocation(provider, signal, ContextCompat.getMainExecutor(ctx)) { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                } catch (_: Throwable) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }

    private fun httpGet(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "calm-ports")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.bufferedReader().use { it.readText() }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}

/** Opens the Weather app if installed, otherwise falls back to searching "weather" in the Google app. */
object WeatherApp {
    private const val PIXEL_WEATHER = "com.google.android.apps.weather"

    fun open(ctx: Context): Boolean {
        val launched = runCatching {
            val launch = ctx.packageManager.getLaunchIntentForPackage(PIXEL_WEATHER)
            if (launch != null) {
                ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (launched) return true
        return runCatching { WebSearch.openInGoogleApp(ctx, "weather") }.getOrDefault(false)
    }
}
