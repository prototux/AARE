package net.prototux.aare.ui.car.obd

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class ObdUnitsTest {
    @Test
    fun unitedStatesIsImperial() {
        val u = ObdUnits.of(Locale.US)
        assertEquals(listOf("mi", "°F", "psi"), listOf(u.distanceUnit, u.temperatureUnit, u.pressureUnit))
        assertEquals(62.14f, u.speed(100f), 0.01f)
        assertEquals(62.14f, u.distance(100f), 0.01f)
        assertEquals(194f, u.temperature(90f), 0.01f)
        assertEquals(-40f, u.temperature(-40f), 0.01f)
        assertEquals(23.52f, u.economy(10f), 0.01f)
        assertEquals(14.5f, u.pressure(1f), 0.01f)
    }

    @Test
    fun unitedKingdomKeepsCelsiusAndHasItsOwnGallon() {
        val u = ObdUnits.of(Locale.UK)
        assertEquals("mi", u.distanceUnit)
        assertEquals("°C", u.temperatureUnit)
        assertEquals(90f, u.temperature(90f), 0f)
        assertEquals(28.25f, u.economy(10f), 0.01f)
    }

    @Test
    fun elsewhereNothingIsConverted() {
        val u = ObdUnits.of(Locale.FRANCE)
        assertEquals(listOf("km", "°C", "bar"), listOf(u.distanceUnit, u.temperatureUnit, u.pressureUnit))
        assertEquals(listOf(100f, 100f, 90f, 10f, 1f), listOf(u.speed(100f), u.distance(100f), u.temperature(90f), u.economy(10f), u.pressure(1f)))
    }
}
