package com.rohan.calmports.home

import android.location.Location
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WeatherReaderTest {
    private val ctx = org.robolectric.RuntimeEnvironment.getApplication()
    private val place = Location("test").apply { latitude = 29.95; longitude = -90.07 }
    private val answer = """{"current_units":{"temperature_2m":"°F"},"current":{"time":"2026-12-24T00:45","temperature_2m":61.4,"weather_code":3}}"""

    @Before fun clean() { ctx.getSharedPreferences("calm_weather", 0).edit().clear().commit() }

    private suspend fun load(force: Boolean = false, on: Boolean = true, locate: suspend () -> Location?, get: (String) -> String? = { answer }) =
        WeatherReader.load(ctx, force, WeatherReader.DEFAULT_MAX_AGE_MS, { on }, locate, get)

    /** Granting the permission reopens Home, which cancels the first request part way through. */
    @Test fun reopeningHomeStillGetsTheWeather() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val found = CompletableDeferred<Location>()
        val first = launch { load(force = true, locate = { started.complete(Unit); found.await() }) }
        started.await()
        first.cancel()
        val second = async { load(locate = { error("should reuse the first answer") }) }
        found.complete(place)
        assertEquals(61, second.await()?.temp)
    }

    @Test fun saysWhatWentWrong() = runBlocking {
        assertNull(load(force = true, on = false, locate = { null }))
        assertEquals(WeatherProblem.LocationOff, WeatherReader.problem)
        assertNull(load(force = true, locate = { null }))
        assertEquals(WeatherProblem.NoLocation, WeatherReader.problem)
        assertNull(load(force = true, locate = { place }, get = { null }))
        assertEquals(WeatherProblem.NoAnswer, WeatherReader.problem)
        assertEquals(61, load(force = true, locate = { place })?.temp)
        assertNull(WeatherReader.problem)
    }

    @Test fun oldWeatherIsNotShown() = runBlocking {
        load(force = true, locate = { place })
        val now = System.currentTimeMillis()
        assertEquals(61, WeatherReader.cached(ctx, now + 30 * 60_000)?.temp)
        assertNull(WeatherReader.cached(ctx, now + 3 * 60 * 60_000))
    }
}
