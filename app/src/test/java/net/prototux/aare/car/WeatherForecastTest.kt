package net.prototux.aare.car

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherForecastTest {
    private val now = 1_000_000L * 1000

    private fun answer(extra: String = "") = JSONObject("""{"current":{"temperature_2m":6.6,"weather_code":3,"is_day":1}$extra}""")

    @Test fun readsTheHoursAheadAndTheDaysRange() {
        val weather = parseWeather(answer(""","daily":{"temperature_2m_max":[7.4],"temperature_2m_min":[-0.6]},"hourly":{
            "time":[999000,1000000,1003600,1007200],"temperature_2m":[1,2,3.5,-4.4],"weather_code":[0,0,61,45],"is_day":[1,1,1,0],"precipitation_probability":[0,0,80,null]}"""), false, now)
        assertEquals(7, weather.temperature)
        assertEquals(7, weather.high)
        assertEquals(-1, weather.low)
        // The hour that has begun is what the current weather says already.
        assertEquals(listOf(WeatherHour(1_003_600_000, 4, 61, true, 80), WeatherHour(1_007_200_000, -4, 45, false, null)), weather.hours)
    }

    /** An answer without the forecast, or with holes in it, still shows the current weather. */
    @Test fun theForecastIsOptional() {
        val bare = parseWeather(answer(), true, now)
        assertEquals("°F", bare.unit)
        assertNull(bare.high)
        assertEquals(emptyList<WeatherHour>(), bare.hours)
        val holes = parseWeather(answer(""","daily":{"temperature_2m_max":[null],"temperature_2m_min":[]},"hourly":{"time":[1003600,1007200],"temperature_2m":[null,5]}"""), false, now)
        assertNull(holes.high)
        assertNull(holes.low)
        assertEquals(listOf(5), holes.hours.map { it.temperature })
    }
}
