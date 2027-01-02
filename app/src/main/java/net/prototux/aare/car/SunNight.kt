package net.prototux.aare.car

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Night by the sun, for night mode in a car that doesn't know it's night (#697). Worked out here: nobody is asked, or told where the car is. */
internal object SunNight {
    /** The height of the sun's centre, in degrees, as its upper edge goes: half the sun's width, and how far the air bends its light. */
    private const val SUNSET = -0.833

    /**
     * Whether the sun is down at [latitude], [longitude] (degrees, north and east positive) at [timeMs] since 1970, to
     * within a minute or two. By its height rather than the times it rises and sets, which a polar day or night has none of.
     */
    fun isNight(latitude: Double, longitude: Double, timeMs: Long): Boolean = height(latitude, longitude, timeMs) < SUNSET

    /** The same where the position isn't known, by the [hour] of the day alone. */
    fun isNight(hour: Int): Boolean = hour < 7 || hour >= 19

    /** The sun's height above the horizon in degrees: the usual short formula for its place in the sky, good to 0.01 degrees in this century. */
    private fun height(latitude: Double, longitude: Double, timeMs: Long): Double {
        val days = timeMs / 86_400_000.0 - 10_957.5 // since noon on 1 January 2000
        val anomaly = Math.toRadians(357.528 + 0.9856003 * days)
        val along = Math.toRadians(280.460 + 0.9856474 * days + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly))
        val tilt = Math.toRadians(23.439 - 0.0000004 * days)
        val ascension = atan2(cos(tilt) * sin(along), cos(along))
        val declination = asin(sin(tilt) * sin(along))
        val sinceNoon = Math.toRadians(280.46061837 + 360.98564736629 * days + longitude) - ascension
        val lat = Math.toRadians(latitude)
        return Math.toDegrees(asin(sin(lat) * sin(declination) + cos(lat) * cos(declination) * cos(sinceNoon)))
    }
}
