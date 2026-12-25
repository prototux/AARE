package net.prototux.aare.ui.car

import net.prototux.aare.R
import net.prototux.aare.car.CarData
import net.prototux.aare.car.EnergyUse
import net.prototux.aare.obd.ObdReadings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

/** What the car info card makes of what a car sends. */
class CarInfoTest {
    private val metric = CarUnits(miles = false, american = false)
    private val american = CarUnits(miles = true, american = true)
    /** The name of a text, with what goes into it. */
    private val words = Words { id, with -> (NAMES[id] ?: "?") + with.joinToString("") { " $it" } }

    private fun <T> now(value: T) = CarData.Timed(value, 0)
    private fun model(left: Int? = 68_378, of: Int? = 92_403, battery: Float? = null, outside: Float? = 1f, done: Int? = null) =
        CarData.EnergyModel(left, of, hvacOn = null, outsideTemperatureC = outside, batteryTemperatureC = battery, chargeDoneInSeconds = done)
    private fun CarInfo.of(car: CarData.State, units: CarUnits = metric, warming: Boolean = false, obd: ObdReadings? = null) = read(car, obd, warming, units, words)

    @Before fun numbers() = Locale.setDefault(Locale.US)

    @Test fun aCarThatSendsNothingHasNoCard() {
        assertFalse(CarInfo.entries.anyGiven(CarData.State(), null))
        assertTrue(CarInfo.entries.all { it.of(CarData.State()) == null })
    }

    @Test fun theBatteryAndWhatIsLeftInIt() {
        val car = CarData.State(energyModel = now(model()))
        assertEquals("74%", CarInfo.BATTERY.of(car)!!.full)
        assertTrue(CarInfo.BATTERY.of(car)!!.main)
        assertEquals("68.4" to "energy", CarInfo.ENERGY.of(car)!!.run { value to label })
        assertTrue(CarInfo.DEFAULT.anyGiven(car, null))
    }

    @Test fun aBatteryTheCarHasNotToldYetIsNotEmpty() {
        val car = CarData.State(fuel = now(CarData.Fuel(null, 340, false)), fuelTypes = listOf(10))
        assertEquals(Triple("–%", "awaited", Tone.AWAITED), CarInfo.BATTERY.of(car)!!.run { Triple(value, label, tone) })
        assertEquals("340", CarInfo.RANGE.of(car)!!.value)
        assertNull("a petrol car has none", CarInfo.BATTERY.of(car.copy(fuelTypes = listOf(1))))
    }

    @Test fun aLowBatteryAndACharging() {
        assertEquals(Tone.LOW, CarInfo.BATTERY.of(CarData.State(energyModel = now(model(left = 9_000))))!!.tone)
        val plugged = CarData.State(energyModel = now(model(left = 9_000, done = 2_400)))
        assertEquals(Tone.CHARGING, CarInfo.BATTERY.of(plugged)!!.tone)
        assertNull("not plugged in", CarInfo.CHARGE_DONE.of(CarData.State(energyModel = now(model(done = 0)))))
    }

    @Test fun thePowerIsUsedOrCharged() {
        fun at(watts: Float?) = CarInfo.POWER.of(CarData.State(energyUse = EnergyUse(watts, 0, 0f)))
        assertNull(at(null))
        assertEquals("18" to "power", at(18_200f)!!.run { value to label })
        assertEquals("1.5", at(1_540f)!!.value)
        assertEquals("0.0", at(-20f)!!.value)
        assertEquals("142" to "power in", at(-142_000f)!!.run { value to label })
        assertEquals(Tone.CHARGING, at(-142_000f)!!.tone)
        assertEquals("from a level in large steps", "average", CarInfo.POWER.of(CarData.State(energyUse = EnergyUse(18_200f, 0, 0f, stepWh = 560)))!!.label)
    }

    @Test fun theConsumptionInTheCountrysWay() {
        val car = CarData.State(energyUse = EnergyUse(null, usedWh = 5_000, drivenM = 20_000f))
        assertEquals("25.0", CarInfo.CONSUMPTION.of(car)!!.value)
        assertEquals("2.5", CarInfo.CONSUMPTION.of(car, american)!!.value)
        assertNull("too short", CarInfo.CONSUMPTION.of(CarData.State(energyUse = EnergyUse(null, 100, 500f))))
        assertNull("too few steps", CarInfo.CONSUMPTION.of(CarData.State(energyUse = EnergyUse(null, 2_240, 8_000f, stepWh = 560))))
    }

    @Test fun theBatterysTemperatureAndItsWarmUp() {
        val cold = CarData.State(energyModel = now(model(battery = -2f)))
        assertEquals("-2°" to Tone.PLAIN, CarInfo.BATTERY_TEMPERATURE.of(cold)!!.run { value.replace('−', '-') to tone })
        assertEquals("28°F", CarInfo.BATTERY_TEMPERATURE.of(cold, american)!!.value)
        assertEquals("warming" to Tone.WARM, CarInfo.BATTERY_TEMPERATURE.of(cold, warming = true)!!.run { label to tone })
        val silent = CarData.State(energyModel = now(model()))
        assertNull(CarInfo.BATTERY_TEMPERATURE.of(silent))
        assertEquals("shown also by a car that gives no temperature", "On", CarInfo.BATTERY_TEMPERATURE.of(silent, warming = true)!!.value)
    }

    @Test fun distancesInTheCountrysUnits() {
        val car = CarData.State(odometer = now(CarData.Odometer(48_210f, 100f)))
        assertEquals("48,210", CarInfo.ODOMETER.of(car)!!.value)
        assertEquals("29,956", CarInfo.ODOMETER.of(car, american)!!.value)
        assertEquals("62", CarInfo.TRIP.of(car, american)!!.value)
    }

    @Test fun theAdapterFillsWhatTheCarLeavesOut() {
        val obd = ObdReadings(rpm = 1_850f, coolant = 91f, fuel = 40f, outside = 7f, battery = 14.2f)
        assertEquals("1,850", CarInfo.RPM.of(CarData.State(), obd = obd)!!.value)
        assertEquals("91°", CarInfo.COOLANT.of(CarData.State(), obd = obd)!!.value)
        assertEquals("40%", CarInfo.FUEL.of(CarData.State(), obd = obd)!!.value)
        assertEquals("7°", CarInfo.OUTSIDE.of(CarData.State(), obd = obd)!!.value)
        assertEquals("the car's own comes first", "1°", CarInfo.OUTSIDE.of(CarData.State(energyModel = now(model())), obd = obd)!!.value)
    }

    @Test fun theUsersChoice() {
        assertEquals(CarInfo.DEFAULT, CarInfo.parse(null))
        assertEquals(emptyList<CarInfo>(), CarInfo.parse(emptyList()))
        assertEquals(listOf(CarInfo.GEAR, CarInfo.POWER), CarInfo.parse(listOf("gear", "from a later version", "power", "gear")))
        assertEquals("each has an id of its own", CarInfo.entries.size, CarInfo.entries.map { it.id }.toSet().size)
    }

    private companion object {
        val NAMES = mapOf(R.string.car_info_power to "power", R.string.car_info_power_in to "power in", R.string.car_info_energy to "energy",
            R.string.car_info_awaited to "awaited", R.string.car_info_power_average to "average",
            R.string.car_info_warming to "warming", R.string.dash_vehicle_battery to "battery", R.string.car_data_on to "on")
    }
}
