package net.prototux.aare.ui.car

import net.prototux.aare.ui.car.RailWidget.BATTERY
import net.prototux.aare.ui.car.RailWidget.CAR_BATTERY
import net.prototux.aare.ui.car.RailWidget.CLOCK
import net.prototux.aare.ui.car.RailWidget.TEMPERATURE
import net.prototux.aare.ui.car.RailWidget.WEATHER
import net.prototux.aare.car.usesFahrenheit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RailWidgetsTest {
    @Test
    fun parseDropsUnknownAndRepeatedIds() {
        assertEquals(listOf(BATTERY, CLOCK), RailWidget.parse(listOf("battery", "gone", "clock", "battery")))
    }

    @Test
    fun showingAddsAtTheEndAndHidingRemoves() {
        assertEquals(listOf(CLOCK, WEATHER), listOf(CLOCK).with(WEATHER, true))
        assertEquals(listOf(CLOCK, WEATHER), listOf(CLOCK, WEATHER).with(WEATHER, true)) // already shown: unchanged
        assertEquals(listOf(CLOCK), listOf(CLOCK, WEATHER).with(WEATHER, false))
    }

    @Test
    fun everyWidgetCanBeHiddenUnlikeDashboardCards() {
        // Unlike DashCard, a rail widget isn't the only thing filling the space: an empty list is fine.
        assertEquals(emptyList<RailWidget>(), listOf(CLOCK).with(CLOCK, false))
    }

    @Test
    fun movingReordersTheChosenWidgets() {
        assertEquals(listOf(BATTERY, CLOCK, WEATHER), listOf(CLOCK, BATTERY, WEATHER).movedBy(1, -1))
    }

    @Test
    fun defaultIsClockBatteryWeather() {
        assertEquals(listOf(CLOCK, BATTERY, WEATHER), RailWidget.DEFAULT)
        assertEquals(TEMPERATURE, RailWidget.entries.first { it.id == "temperature" })
    }

    @Test
    fun temperatureGivesWayToTheWeatherWithoutACarSensor() {
        // No car sensor: the temperature widget would show the weather chip, already there once.
        assertEquals(listOf(CLOCK, WEATHER), listOf(CLOCK, TEMPERATURE, WEATHER).forDisplay(carHasTemperature = false))
        assertEquals(listOf(TEMPERATURE), listOf(TEMPERATURE).forDisplay(carHasTemperature = false)) // alone: it is the weather
        assertEquals(listOf(TEMPERATURE, WEATHER), listOf(TEMPERATURE, WEATHER).forDisplay(carHasTemperature = true))
    }

    @Test
    fun theClockIsWhereTheCarBatteryWouldBeUntilTheCarGivesIt() {
        val chosen = listOf(CAR_BATTERY, BATTERY)
        assertEquals(chosen, chosen.withCarBattery(given = true, warming = false))
        assertEquals(listOf(CLOCK, BATTERY), chosen.withCarBattery(given = false, warming = false))
        // The clock once, where the user has it.
        assertEquals(listOf(BATTERY, CLOCK), listOf(CAR_BATTERY, BATTERY, CLOCK).withCarBattery(given = false, warming = false))
    }

    @Test
    fun aBatteryBeingWarmedUpAlwaysShows() {
        assertEquals(listOf(CAR_BATTERY, CLOCK), listOf(CLOCK).withCarBattery(given = true, warming = true))
        assertEquals(listOf(CAR_BATTERY, CLOCK, BATTERY), listOf(CAR_BATTERY, BATTERY).withCarBattery(given = false, warming = true))
        assertEquals(listOf(BATTERY, CAR_BATTERY), listOf(BATTERY, CAR_BATTERY).withCarBattery(given = true, warming = true))
        assertEquals(listOf(CLOCK), listOf(CLOCK).withCarBattery(given = true, warming = false))
    }

    @Test
    fun temperaturesFollowTheLocaleUnit() {
        assertEquals("21°", temperatureLabel(21.4f, fahrenheit = false))
        assertEquals("71°F", temperatureLabel(21.4f, fahrenheit = true))
        assertEquals("-5°", temperatureLabel(-4.6f, fahrenheit = false))
        assertTrue(usesFahrenheit(Locale.US))
        assertFalse(usesFahrenheit(Locale.FRANCE))
    }
}
