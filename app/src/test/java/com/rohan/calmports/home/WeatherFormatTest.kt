package com.rohan.calmports.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class WeatherFormatTest {
    @Test fun roundsCoordinatesAndBuildsOpenMeteoUrl() {
        assertEquals(
            "https://api.open-meteo.com/v1/forecast?latitude=37.77&longitude=-122.42&current=temperature_2m,weather_code&temperature_unit=fahrenheit",
            WeatherFormat.url(37.7749, -122.4194, fahrenheit = true),
        )
        assertEquals(
            "https://api.open-meteo.com/v1/forecast?latitude=51.51&longitude=-0.13&current=temperature_2m,weather_code&temperature_unit=celsius",
            WeatherFormat.url(51.5074, -0.1278, fahrenheit = false),
        )
    }

    @Test fun parsesCurrentWeatherAndFormatsCalmLabel() {
        val json = """{"current":{"temperature_2m":57.4,"weather_code":2}}"""
        val weather = WeatherFormat.parse(json, fahrenheit = true)
        assertEquals(Weather(57, "Partly cloudy", "F"), weather)
        assertEquals("57° · Partly cloudy", weather?.display())
    }

    @Test fun picksUnitsByLocaleAndMapsCodes() {
        assertTrue(WeatherFormat.useFahrenheit(Locale.US))
        assertFalse(WeatherFormat.useFahrenheit(Locale.UK))
        assertEquals("Clear", WeatherFormat.condition(0))
        assertEquals("Rain", WeatherFormat.condition(63))
        assertEquals("Snow", WeatherFormat.condition(73))
        assertEquals("Thunderstorm", WeatherFormat.condition(95))
        assertNull(WeatherFormat.parse("{}", fahrenheit = false))
    }

    @Test fun saysWhyThereIsNoWeather() {
        assertEquals("Turn on weather", WeatherFormat.homeLabel(null, granted = false, loading = false))
        assertEquals("Getting weather", WeatherFormat.homeLabel(null, granted = true, loading = true))
        assertEquals("No weather, tap to retry", WeatherFormat.homeLabel(null, granted = true, loading = false))
        assertEquals("57\u00B0 \u00B7 Clear", WeatherFormat.homeLabel(Weather(57, "Clear", "F"), granted = true, loading = false))
    }
}
