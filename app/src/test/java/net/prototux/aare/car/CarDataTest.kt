package net.prototux.aare.car

import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.sensorsource.message.FuelDataOuterClass.FuelData
import aap_protobuf.service.sensorsource.message.SensorBatchOuterClass.SensorBatch
import aap_protobuf.service.sensorsource.message.VehicleEnergyModelDataOuterClass.VehicleEnergyModelData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarDataTest {

    @Test
    fun energyModelChargeIsStoredOverCapacity() {
        assertEquals(50f, CarData.EnergyModel(30_000, 60_000, null, null, null).batteryPercent!!, 0.01f)
        assertNull(CarData.EnergyModel(30_000, null, null, null, null).batteryPercent)
        assertNull(CarData.EnergyModel(30_000, 0, null, null, null).batteryPercent)
    }

    private fun wh(value: Int) = VehicleEnergyModelData.Int32Value.newBuilder().setValue(value)
    /** Still the same after 15 seconds: it counts. */
    private fun received(model: VehicleEnergyModelData.Builder): CarData.EnergyModel {
        for (at in listOf(0L, 15_000L)) CarData.update(SensorBatch.newBuilder().addVehicleEnergyModelData(model).build(), at)
        return CarData.state.value.energyModel!!.value
    }
    private fun battery(left: Int?, full: Int, at: Long, outside: Float? = null) = CarData.update(SensorBatch.newBuilder().addVehicleEnergyModelData(
        VehicleEnergyModelData.newBuilder().setVehicleInfo(VehicleEnergyModelData.VehicleInfo.newBuilder()
            // A level without a value is what a Lightning sends for one it doesn't know.
            .setBatteryLevelWh(left?.let(::wh) ?: VehicleEnergyModelData.Int32Value.newBuilder()).setBatteryCapacityWh(wh(full))
            .apply { if (outside != null) externalTempCelsius = outside })).build(), at)
    private fun gauge(level: Int, range: Int, at: Long, low: Boolean? = false) = CarData.update(SensorBatch.newBuilder().addFuelData(
        FuelData.newBuilder().setFuelLevel(level).setRange(range).apply { if (low != null) lowFuelWarning = low }).build(), at)
    private fun electricCar() = CarData.discovered(ServiceDiscoveryResponse.getDefaultInstance(), forceElectric = true)

    private val car get() = CarData.state.value

    @After
    fun forget() = CarData.reset()

    @Test
    fun energyModelTellsWhatTheCarLeavesOut() {
        val m = received(VehicleEnergyModelData.newBuilder().setVehicleInfo(VehicleEnergyModelData.VehicleInfo.newBuilder()
            .setBatteryLevelWh(wh(68_378)).setBatteryCapacityWh(wh(92_403)).setExternalTempCelsius(27.5f)))
        assertEquals(74f, m.batteryPercent!!, 0.1f)
        assertNull(m.batteryTemperatureC)
        assertNull(m.warmUp)
        assertEquals("68.4 of 92.4 kWh, battery not given, outside 27.5 °C, climate not given, charges at up to ? kW, warm-up plan not given", m.summary())
    }

    @Test
    fun energyModelReadsTheWarmUpPlan() {
        val m = received(VehicleEnergyModelData.newBuilder().setVehicleInfo(VehicleEnergyModelData.VehicleInfo.newBuilder().setBatteryTempCelsius(-2f))
            .setBatteryPreconditioning(VehicleEnergyModelData.BatteryPreconditioning.newBuilder().setPowerWatts(6_000).setMinimumLevelWh(18_000)
                .addTargets(VehicleEnergyModelData.BatteryPreconditioning.TargetTemperature.newBuilder().setChargerWatts(150_000).setBatteryTempCelsius(20f))))
        assertEquals(-2f, m.batteryTemperatureC!!, 0f)
        assertEquals(CarData.WarmUpPlan(6_000, 18_000, listOf(150_000 to 20f)), m.warmUp)
    }

    /** How a Ford F-150 Lightning starts: a stand-in at once, then nothing known, and the true level minutes later. */
    @Test
    fun aCarThatDoesNotKnowItsBatteryYet() {
        electricCar()
        assertFalse("nothing sent at all", car.batteryAwaited)
        battery(94_300, 100_000, at = 0)
        assertNull("the stand-in", car.batteryPercent)
        assertTrue(car.batteryAwaited)
        battery(null, 85_000, at = 7_000)
        gauge(0, 0, at = 8_000)
        assertNull(car.batteryPercent)
        assertNull(car.fuel!!.value.rangeKm)
        assertTrue(car.batteryAwaited)
        gauge(0, 340, at = 80_000)
        assertNull(car.batteryPercent)
        assertEquals(340, car.fuel!!.value.rangeKm)
        battery(68_000, 85_000, at = 130_000)
        assertEquals(80f, car.batteryPercent!!, 0.01f)
        assertFalse(car.batteryAwaited)
        assertEquals("the stand-in was not used up", 0, car.energyUse!!.usedWh)
        gauge(81, 338, at = 140_000)
        assertEquals("the car's own gauge", 81f, car.batteryPercent!!, 0f)
    }

    @Test
    fun aStandInThatIsRepeatedIsStillOne() {
        electricCar()
        for (s in 0..6) {
            battery(94_300, 100_000, at = s * 1_000L, outside = s.toFloat())
            assertNull("after $s s", car.batteryPercent)
        }
        assertEquals("the rest counts at once", 6f, car.energyModel!!.value.outsideTemperatureC!!, 0f)
        battery(null, 85_000, at = 7_000)
        gauge(0, 0, at = 30_000)
        assertNull(car.batteryPercent)
        battery(68_000, 85_000, at = 130_000)
        assertEquals(80f, car.batteryPercent!!, 0.01f)
    }

    @Test
    fun aLevelThatStaysTheSameCountsAfterAWhile() {
        electricCar()
        for (s in 0..14) battery(50_000, 100_000, at = s * 1_000L, outside = 4f)
        assertNull(car.batteryPercent)
        battery(50_000, 100_000, at = 15_000, outside = 5f)
        assertEquals(50f, car.batteryPercent!!, 0f)
        assertEquals(5f, car.energyModel!!.value.outsideTemperatureC!!, 0f)
    }

    @Test
    fun aFirstLevelNothingTakesBackCounts() {
        battery(50_000, 100_000, at = 0)
        gauge(0, 0, at = 14_000)
        assertNull(CarData.state.value.energyModel!!.value.batteryWh)
        gauge(0, 0, at = 15_000)
        assertEquals(50_000, CarData.state.value.energyModel!!.value.batteryWh)
    }

    @Test
    fun anEmptyOneIsEmpty() {
        electricCar()
        gauge(0, 0, at = 0, low = true)
        assertEquals(0f, CarData.state.value.batteryPercent!!, 0f)
        gauge(0, 0, at = 1, low = null)
        assertEquals("a car that has no warning", 0f, CarData.state.value.batteryPercent!!, 0f)
    }

    @Test
    fun theTemperatureOfACarThatIsSwitchedOffIsNone() {
        repeat(2) { battery(50_000, 100_000, at = 0, outside = 4f) }
        assertEquals(4f, CarData.state.value.energyModel!!.value.outsideTemperatureC!!, 0f)
        battery(50_000, 100_000, at = 1_000, outside = 87f)
        assertNull(CarData.state.value.energyModel!!.value.outsideTemperatureC)
    }

    @Test
    fun thePowerGoesDownWhileNoNewLevelComes() {
        electricCar()
        for (n in 0..4) battery(80_000 - n * 500, 100_000, at = n * 60_000L)
        val driving = CarData.state.value.energyUse!!.powerW!!
        assertEquals(30_000f, driving, 100f)
        gauge(79, 300, at = 540_000)
        assertEquals("a step in 5 minutes at the most", 6_000f, CarData.state.value.energyUse!!.powerW!!, 100f)
    }
}
