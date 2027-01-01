package net.prototux.aare.car

import aap_protobuf.service.sensorsource.message.FuelDataOuterClass.FuelData
import aap_protobuf.service.sensorsource.message.SensorBatchOuterClass.SensorBatch
import aap_protobuf.service.sensorsource.message.VehicleEnergyModelDataOuterClass.VehicleEnergyModelData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class CarDataTest {

    @Test
    fun energyModelChargeIsStoredOverCapacity() {
        assertEquals(50f, CarData.EnergyModel(30_000, 60_000, null, null, null).batteryPercent!!, 0.01f)
        assertNull(CarData.EnergyModel(30_000, null, null, null, null).batteryPercent)
        assertNull(CarData.EnergyModel(30_000, 0, null, null, null).batteryPercent)
    }

    @Before @After
    fun forget() = CarData.reset()

    private fun wh(value: Int) = VehicleEnergyModelData.Int32Value.newBuilder().setValue(value)
    private fun battery(left: Int?, full: Int, at: Long, outside: Float? = null) = CarData.update(SensorBatch.newBuilder().addVehicleEnergyModelData(
        VehicleEnergyModelData.newBuilder().setVehicleInfo(VehicleEnergyModelData.VehicleInfo.newBuilder()
            // A level without a value is what a Lightning sends for one it doesn't know.
            .setBatteryLevelWh(left?.let(::wh) ?: VehicleEnergyModelData.Int32Value.newBuilder()).setBatteryCapacityWh(wh(full))
            .apply { if (outside != null) externalTempCelsius = outside })).build(), at)
    private fun gauge(level: Int, range: Int, at: Long, low: Boolean? = false) = CarData.update(SensorBatch.newBuilder().addFuelData(
        FuelData.newBuilder().setFuelLevel(level).setRange(range).apply { if (low != null) lowFuelWarning = low }).build(), at)

    private val model get() = CarData.state.value.energyModel!!.value
    private val fuel get() = CarData.state.value.fuel!!.value

    /** How a Ford F-150 Lightning starts: a stand-in at once, then nothing known, and the true level minutes later. */
    @Test
    fun aCarThatDoesNotKnowItsBatteryYet() {
        battery(94_300, 100_000, at = 0)
        assertNull("the stand-in", model.batteryPercent)
        battery(null, 85_000, at = 7_000)
        gauge(0, 0, at = 8_000)
        assertNull(model.batteryPercent)
        assertNull(fuel.levelPercent)
        assertNull(fuel.rangeKm)
        gauge(0, 340, at = 80_000)
        assertEquals(340, fuel.rangeKm)
        battery(68_000, 85_000, at = 130_000)
        assertEquals(80f, model.batteryPercent!!, 0.01f)
    }

    @Test
    fun aStandInThatIsRepeatedIsStillOne() {
        for (s in 0..6) {
            battery(94_300, 100_000, at = s * 1_000L, outside = s.toFloat())
            assertNull("after $s s", model.batteryPercent)
        }
        assertEquals("the rest counts at once", 6f, model.outsideTemperatureC!!, 0f)
        battery(null, 85_000, at = 7_000)
        assertNull(model.batteryPercent)
    }

    @Test
    fun aLevelThatStaysTheSameCountsAfterAWhile() {
        for (s in 0..14) battery(50_000, 100_000, at = s * 1_000L)
        assertNull(model.batteryPercent)
        battery(50_000, 100_000, at = 15_000, outside = 5f)
        assertEquals(50f, model.batteryPercent!!, 0f)
        assertEquals(5f, model.outsideTemperatureC!!, 0f)
    }

    /** A car may send its energy model once and no more: any other sensor's news settles it. */
    @Test
    fun aFirstLevelNothingTakesBackCounts() {
        battery(50_000, 100_000, at = 0)
        gauge(50, 200, at = 14_000)
        assertNull(model.batteryWh)
        gauge(50, 200, at = 15_000)
        assertEquals(50_000, model.batteryWh)
    }

    @Test
    fun anEmptyOneIsEmpty() {
        gauge(0, 0, at = 0, low = true)
        assertEquals(0, fuel.levelPercent)
        gauge(0, 0, at = 1, low = null)
        assertEquals("a car that has no warning", 0, fuel.levelPercent)
    }

    @Test
    fun theTemperatureOfACarThatIsSwitchedOffIsNone() {
        battery(50_000, 100_000, at = 0, outside = 4f)
        assertEquals(4f, model.outsideTemperatureC!!, 0f)
        battery(50_000, 100_000, at = 1_000, outside = 87f)
        assertNull(model.outsideTemperatureC)
    }
}
