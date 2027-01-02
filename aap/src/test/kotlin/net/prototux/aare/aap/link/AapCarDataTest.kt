package net.prototux.aare.aap.link

import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.media.sink.MediaSinkServiceOuterClass.MediaSinkService
import aap_protobuf.service.navigationstatus.NavigationStatusServiceOuterClass.NavigationStatusService
import aap_protobuf.service.sensorsource.SensorSourceServiceOuterClass.SensorSourceService
import aap_protobuf.service.sensorsource.message.CompassDataOuterClass.CompassData
import aap_protobuf.service.sensorsource.message.FuelDataOuterClass.FuelData
import aap_protobuf.service.sensorsource.message.LocationDataOuterClass.LocationData
import aap_protobuf.service.sensorsource.message.PassengerDataOuterClass.PassengerData
import aap_protobuf.service.sensorsource.message.SensorBatchOuterClass.SensorBatch
import aap_protobuf.service.sensorsource.message.SensorOuterClass.Sensor
import aap_protobuf.service.sensorsource.message.SensorTypeOuterClass.SensorType
import aap_protobuf.service.sensorsource.message.SpeedDataOuterClass.SpeedData
import aap_protobuf.service.sensorsource.message.VehicleEnergyModelDataOuterClass.VehicleEnergyModelData
import net.prototux.aare.link.CarAbout
import net.prototux.aare.link.CarCompass
import net.prototux.aare.link.CarEnergyModel
import net.prototux.aare.link.CarFuel
import net.prototux.aare.link.CarLocation
import net.prototux.aare.link.CarReadings
import net.prototux.aare.link.CarSensor
import net.prototux.aare.link.CarSpeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AapCarDataTest {

    @Test
    fun anEmptyBatchIsNoNews() = assertEquals(CarReadings(), SensorBatch.getDefaultInstance().toCarReadings())

    @Test
    fun fixedPointBecomesPlainUnitsAndWhatIsNotSentStaysUnknown() {
        val readings = SensorBatch.newBuilder()
            .addLocationData(LocationData.newBuilder().setLatitudeE7(469_480_000).setLongitudeE7(74_470_000).setAccuracyE3(4_500).setSpeedE3(13_900))
            .addCompassData(CompassData.newBuilder().setBearingE6(182_500_000))
            .build().toCarReadings()
        assertEquals(CarLocation(46.948, 7.447, accuracyM = 4.5f, speedMps = 13.9f), readings.location)
        assertEquals(CarCompass(182.5f), readings.compass)
        assertNull(readings.fuel)
    }

    @Test
    fun theLastSampleIsTheNewest() {
        val batch = SensorBatch.newBuilder().addSpeedData(SpeedData.newBuilder().setSpeedE3(1_000)).addSpeedData(SpeedData.newBuilder().setSpeedE3(2_000))
        assertEquals(CarSpeed(2f), batch.build().toCarReadings().speed)
    }

    /** An empty gauge is passed on as it is: what to make of it is the app's. */
    @Test
    fun aFuelGaugeAtZeroIsPassedOn() {
        val batch = SensorBatch.newBuilder().addFuelData(FuelData.newBuilder().setFuelLevel(0).setRange(0).setLowFuelWarning(false))
        assertEquals(CarFuel(0, 0, false), batch.build().toCarReadings().fuel)
    }

    @Test
    fun aSeatSensorThatSaysNothingIsNoNews() =
        assertNull(SensorBatch.newBuilder().addPassengerData(PassengerData.getDefaultInstance()).build().toCarReadings().passengerPresent)

    /** A Ford F-150 Lightning sends a level without a value while it doesn't know it. */
    @Test
    fun aBatteryLevelWithoutAValueIsUnknown() {
        fun wh(value: Int) = VehicleEnergyModelData.Int32Value.newBuilder().setValue(value)
        val batch = SensorBatch.newBuilder().addVehicleEnergyModelData(VehicleEnergyModelData.newBuilder().setVehicleInfo(
            VehicleEnergyModelData.VehicleInfo.newBuilder().setBatteryLevelWh(VehicleEnergyModelData.Int32Value.newBuilder())
                .setBatteryCapacityWh(wh(85_000)).setExternalTempCelsius(87f)))
        assertEquals(CarEnergyModel(null, 85_000, null, 87f, null), batch.build().toCarReadings().energyModel)
    }

    @Test
    fun everySensorHasItsOwnNameHere() {
        val all = SensorType.entries.map { it.toCarSensor() }
        assertEquals(all.size, all.toSet().size)
        assertEquals("in the protocol's order, which the log keeps", all.sorted(), SensorType.entries.sortedBy { it.number }.map { it.toCarSensor() })
    }

    @Test
    fun theCarIntroducesItself() {
        val response = ServiceDiscoveryResponse.newBuilder().setMake("Mazda").setModel("CX-9").setYear(" 2021 ")
            .addChannels(Service.newBuilder().setId(2).setMediaSinkService(MediaSinkService.getDefaultInstance()))
            .addChannels(Service.newBuilder().setId(7).setNavigationStatusService(NavigationStatusService.getDefaultInstance()))
            .addChannels(Service.newBuilder().setId(8).setSensorSourceService(SensorSourceService.newBuilder()
                .addSensors(Sensor.newBuilder().setSensorType(SensorType.SENSOR_SPEED))
                // A type this build doesn't know: it must not read as the default one, location.
                .addSensors(Sensor.getDefaultInstance())))
            .build()
        assertEquals(CarAbout("Mazda", "CX-9", 2021, sensors = setOf(CarSensor.SPEED),
            services = listOf("media sink#2", "navigation status#7", "sensors#8")), response.toCarAbout())
    }
}
