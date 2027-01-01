package net.prototux.aare.ui.car.obd

import net.prototux.aare.car.usesFahrenheit
import net.prototux.aare.ui.car.usesMiles
import java.util.Locale

/**
 * The Cockpit's units, by the phone's region like the other dashboard cards. The adapter's readings,
 * the trip and the history stay metric: only what is shown is converted, here.
 */
internal class ObdUnits(val miles: Boolean, val fahrenheit: Boolean, private val ukGallon: Boolean) {
    val distanceUnit = if (miles) "mi" else "km"
    val temperatureUnit = if (fahrenheit) "°F" else "°C"
    val pressureUnit = if (miles) "psi" else "bar"
    /** Signed; psi is a finer unit than bar, so one decimal is enough. */
    val pressurePattern = if (miles) "%+.1f" else "%+.2f"

    fun speed(kmh: Float) = if (miles) kmh * MILES_PER_KM else kmh
    fun distance(km: Float) = if (miles) km * MILES_PER_KM else km
    fun temperature(c: Float) = if (fahrenheit) c * 9 / 5 + 32 else c
    fun economy(kmPerLiter: Float) = if (miles) kmPerLiter * MILES_PER_KM * (if (ukGallon) LITERS_PER_UK_GALLON else LITERS_PER_US_GALLON) else kmPerLiter
    fun pressure(bar: Float) = if (miles) bar * PSI_PER_BAR else bar

    companion object {
        private const val MILES_PER_KM = 0.621371f
        private const val LITERS_PER_US_GALLON = 3.785412f
        private const val LITERS_PER_UK_GALLON = 4.54609f
        private const val PSI_PER_BAR = 14.50377f

        fun of(locale: Locale = Locale.getDefault()) = ObdUnits(usesMiles(locale), usesFahrenheit(locale), ukGallon = locale.country == "GB")
    }
}
