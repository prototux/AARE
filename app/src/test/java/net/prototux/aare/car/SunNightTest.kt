package net.prototux.aare.car

import java.time.Instant
import net.prototux.aare.host.nightFrom
import net.prototux.aare.settings.LookPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SunNightTest {
    private class Place(val latitude: Double, val longitude: Double) {
        fun night(at: String, minutes: Int = 0) = SunNight.isNight(latitude, longitude, Instant.parse(at).toEpochMilli() + minutes * 60_000L)
    }

    private val london = Place(51.5074, -0.1278)
    private val newYork = Place(40.7128, -74.0060)
    private val sydney = Place(-33.8688, 151.2093)
    private val singapore = Place(1.3521, 103.8198)
    private val tromso = Place(69.6492, 18.9553)

    /** Times from an almanac, in UTC. */
    @Test fun theSunGoesDownAndComesUpWhenTheAlmanacSaysSo() {
        val sunsets = listOf(london to "2024-06-21T20:22:00Z", newYork to "2024-12-21T21:32:00Z", sydney to "2024-12-21T09:05:00Z", singapore to "2024-03-20T11:15:00Z")
        val sunrises = listOf(london to "2024-06-21T03:43:00Z", newYork to "2024-12-21T12:17:00Z", sydney to "2024-12-21T18:41:00Z", singapore to "2024-03-20T23:09:00Z")
        for ((place, at) in sunsets) {
            assertFalse("before sunset at $at", place.night(at, -3))
            assertTrue("after sunset at $at", place.night(at, 3))
        }
        for ((place, at) in sunrises) {
            assertTrue("before sunrise at $at", place.night(at, -3))
            assertFalse("after sunrise at $at", place.night(at, 3))
        }
    }

    @Test fun aPolarDayHasNoNightAndAPolarNightNoDay() {
        for (minutes in 0 until 24 * 60 step 10) {
            assertFalse("summer, $minutes", tromso.night("2027-06-21T00:00:00Z", minutes))
            assertTrue("winter, $minutes", tromso.night("2027-12-21T00:00:00Z", minutes))
        }
        // In between it has both.
        assertEquals(setOf(true, false), (0 until 24).map { tromso.night("2027-03-20T00:00:00Z", it * 60) }.toSet())
        // At the poles the direction means nothing, and the formula still holds.
        assertFalse(Place(90.0, 0.0).night("2027-06-21T00:00:00Z"))
        assertTrue(Place(-90.0, 0.0).night("2027-06-21T12:00:00Z"))
    }

    @Test fun eitherSideOfTheDateLineIsTheSame() {
        for (hour in 0 until 24) assertEquals("$hour", Place(-17.0, 180.0).night("2027-01-02T00:00:00Z", hour * 60), Place(-17.0, -180.0).night("2027-01-02T00:00:00Z", hour * 60))
    }

    @Test fun withoutAPositionTheClockDecides() {
        assertEquals((0..6) + (19..23), (0..23).filter { SunNight.isNight(it) })
    }

    @Test fun eachSourceSaysItsOwnAndTheCarStandsInForOneThatDoesnt() {
        fun from(source: String?, car: Boolean? = false, light: Boolean? = null, sun: Boolean? = null) = nightFrom(source, car, light, sun)
        assertFalse(from(LookPrefs.NIGHT_SOURCE_CAR, light = true, sun = true))
        assertTrue(from(LookPrefs.NIGHT_SOURCE_LIGHT_SENSOR, light = true, sun = false))
        assertTrue(from(LookPrefs.NIGHT_SOURCE_SUNSET, light = false, sun = true))
        assertFalse(from(LookPrefs.NIGHT_SOURCE_SUNSET, car = true, sun = false))
        assertFalse(from(LookPrefs.NIGHT_SOURCE_LIGHT_SENSOR))
        assertTrue(from(LookPrefs.NIGHT_SOURCE_LIGHT_SENSOR, car = true))
        // A car that says nothing.
        assertTrue(from(LookPrefs.NIGHT_SOURCE_CAR, car = null))
    }
}
