package net.prototux.aare.car

import aap_protobuf.service.sensorsource.message.SensorBatchOuterClass.SensorBatch
import aap_protobuf.service.sensorsource.message.VehicleEnergyModelDataOuterClass.VehicleEnergyModelData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarDataTest {

    @Test
    fun energyModelChargeIsStoredOverCapacity() {
        assertEquals(50f, CarData.EnergyModel(30_000, 60_000, null, null, null).batteryPercent!!, 0.01f)
        assertNull(CarData.EnergyModel(30_000, null, null, null, null).batteryPercent)
        assertNull(CarData.EnergyModel(30_000, 0, null, null, null).batteryPercent)
    }

    private fun wh(value: Int) = VehicleEnergyModelData.Int32Value.newBuilder().setValue(value)
    private fun received(model: VehicleEnergyModelData.Builder): CarData.EnergyModel {
        CarData.update(SensorBatch.newBuilder().addVehicleEnergyModelData(model).build())
        return CarData.state.value.energyModel!!.value
    }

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
}
