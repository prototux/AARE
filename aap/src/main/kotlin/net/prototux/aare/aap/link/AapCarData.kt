package net.prototux.aare.aap.link

import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.sensorsource.message.SensorBatchOuterClass.SensorBatch
import aap_protobuf.service.sensorsource.message.SensorTypeOuterClass.SensorType
import aap_protobuf.service.sensorsource.message.VehicleEnergyModelDataOuterClass.VehicleEnergyModelData.HvacStatus
import aap_protobuf.service.sensorsource.message.VehicleEnergyModelDataOuterClass.VehicleEnergyModelData.VehicleInfo
import net.prototux.aare.aap.channels.SensorChannel
import net.prototux.aare.link.CarAbout
import net.prototux.aare.link.CarCompass
import net.prototux.aare.link.CarDeadReckoning
import net.prototux.aare.link.CarDoors
import net.prototux.aare.link.CarEnergyModel
import net.prototux.aare.link.CarEnvironment
import net.prototux.aare.link.CarFuel
import net.prototux.aare.link.CarHvac
import net.prototux.aare.link.CarLights
import net.prototux.aare.link.CarLocation
import net.prototux.aare.link.CarOdometer
import net.prototux.aare.link.CarReadings
import net.prototux.aare.link.CarReadingsListener
import net.prototux.aare.link.CarSatellites
import net.prototux.aare.link.CarSensor
import net.prototux.aare.link.CarSpeed
import net.prototux.aare.link.CarVector
import net.prototux.aare.link.HeadLights
import net.prototux.aare.link.TurnSignal

/** The head unit's sensor batches as [listener] takes them. */
class AapReadings(private val listener: CarReadingsListener) : SensorChannel.Listener {
    override fun onSensors(batch: SensorBatch) = listener.onReadings(batch.toCarReadings())
}

/** Who the car is and what it offers, from its service discovery. */
fun ServiceDiscoveryResponse.toCarAbout(): CarAbout {
    val sensors = channelsList.firstOrNull { it.hasSensorSourceService() }?.sensorSourceService
    return CarAbout(
        make = headunitInfo.make.ifEmpty { make },
        model = headunitInfo.model.ifEmpty { model },
        year = headunitInfo.year.ifEmpty { year }.trim().toIntOrNull(),
        // sensor_type is optional: an unknown type parses as unset and would read as the default (location).
        sensors = sensors?.sensorsList?.filter { it.hasSensorType() }?.map { it.sensorType.toCarSensor() }?.toSet().orEmpty(),
        fuelTypes = sensors?.supportedFuelTypesList?.map { it.number }.orEmpty(),
        evConnectorTypes = sensors?.supportedEvConnectorTypesList?.map { it.number }.orEmpty(),
        services = channelsList.map { it.inWords() },
    )
}

/** What a discovered service is, with its channel id; vendor extensions with their name. */
private fun Service.inWords(): String = when {
    hasSensorSourceService() -> "sensors"
    hasMediaSinkService() -> "media sink"
    hasInputSourceService() -> "input"
    hasMediaSourceService() -> "microphone"
    hasBluetoothService() -> "bluetooth"
    hasRadioService() -> "radio"
    hasNavigationStatusService() -> "navigation status"
    hasMediaPlaybackService() -> "media playback status"
    hasPhoneStatusService() -> "phone status"
    hasMediaBrowserService() -> "media browser"
    hasVendorExtensionService() -> "vendor extension '${vendorExtensionService.name}'"
    hasGenericNotificationService() -> "generic notification"
    hasWifiProjectionService() -> "wifi projection"
    else -> "unknown"
} + "#$id"

internal fun SensorType.toCarSensor(): CarSensor = when (this) {
    SensorType.SENSOR_LOCATION -> CarSensor.LOCATION
    SensorType.SENSOR_COMPASS -> CarSensor.COMPASS
    SensorType.SENSOR_SPEED -> CarSensor.SPEED
    SensorType.SENSOR_RPM -> CarSensor.RPM
    SensorType.SENSOR_ODOMETER -> CarSensor.ODOMETER
    SensorType.SENSOR_FUEL -> CarSensor.FUEL
    SensorType.SENSOR_PARKING_BRAKE -> CarSensor.PARKING_BRAKE
    SensorType.SENSOR_GEAR -> CarSensor.GEAR
    SensorType.SENSOR_OBDII_DIAGNOSTIC_CODE -> CarSensor.DIAGNOSTICS
    SensorType.SENSOR_NIGHT_MODE -> CarSensor.NIGHT_MODE
    SensorType.SENSOR_ENVIRONMENT_DATA -> CarSensor.ENVIRONMENT
    SensorType.SENSOR_HVAC_DATA -> CarSensor.HVAC
    SensorType.SENSOR_DRIVING_STATUS_DATA -> CarSensor.DRIVING_STATUS
    SensorType.SENSOR_DEAD_RECKONING_DATA -> CarSensor.DEAD_RECKONING
    SensorType.SENSOR_PASSENGER_DATA -> CarSensor.PASSENGER
    SensorType.SENSOR_DOOR_DATA -> CarSensor.DOORS
    SensorType.SENSOR_LIGHT_DATA -> CarSensor.LIGHTS
    SensorType.SENSOR_TIRE_PRESSURE_DATA -> CarSensor.TIRE_PRESSURE
    SensorType.SENSOR_ACCELEROMETER_DATA -> CarSensor.ACCELEROMETER
    SensorType.SENSOR_GYROSCOPE_DATA -> CarSensor.GYROSCOPE
    SensorType.SENSOR_GPS_SATELLITE_DATA -> CarSensor.GPS_SATELLITES
    SensorType.SENSOR_TOLL_CARD -> CarSensor.TOLL_CARD
    SensorType.SENSOR_VEHICLE_ENERGY_MODEL_DATA -> CarSensor.ENERGY_MODEL
    SensorType.SENSOR_TRAILER_DATA -> CarSensor.TRAILER
    SensorType.SENSOR_RAW_VEHICLE_ENERGY_MODEL -> CarSensor.RAW_ENERGY_MODEL
    SensorType.SENSOR_RAW_EV_TRIP_SETTINGS -> CarSensor.RAW_EV_TRIP_SETTINGS
}

/** The fixed-point fields in plain units. A batch may hold several samples of a sensor: the last one is the newest. */
internal fun SensorBatch.toCarReadings() = CarReadings(
    location = locationDataList.lastOrNull()?.let { l ->
        CarLocation(l.latitudeE7 / 1e7, l.longitudeE7 / 1e7,
            accuracyM = if (l.hasAccuracyE3()) l.accuracyE3 / 1e3f else null,
            altitudeM = if (l.hasAltitudeE2()) l.altitudeE2 / 1e2 else null,
            speedMps = if (l.hasSpeedE3()) l.speedE3 / 1e3f else null,
            bearingDeg = if (l.hasBearingE6()) l.bearingE6 / 1e6f else null)
    },
    compass = compassDataList.lastOrNull()?.let { c ->
        CarCompass(c.bearingE6 / 1e6f, if (c.hasPitchE6()) c.pitchE6 / 1e6f else null, if (c.hasRollE6()) c.rollE6 / 1e6f else null)
    },
    speed = speedDataList.lastOrNull()?.let { v ->
        CarSpeed(v.speedE3 / 1e3f, if (v.hasCruiseEngaged()) v.cruiseEngaged else null, if (v.hasCruiseSetSpeed()) v.cruiseSetSpeed else null)
    },
    rpm = rpmDataList.lastOrNull()?.let { it.rpmE3 / 1e3f },
    odometer = odometerDataList.lastOrNull()?.let { o -> CarOdometer(o.kmsE1 / 10f, if (o.hasTripKmsE1()) o.tripKmsE1 / 10f else null) },
    // "range" names no unit; the old car support library documents km.
    fuel = fuelDataList.lastOrNull()?.let { f ->
        CarFuel(if (f.hasFuelLevel()) f.fuelLevel else null, if (f.hasRange()) f.range else null, if (f.hasLowFuelWarning()) f.lowFuelWarning else null)
    },
    parkingBrake = parkingBrakeDataList.lastOrNull()?.parkingBrake,
    gear = gearDataList.lastOrNull()?.gear?.number,
    diagnostics = diagnosticsDataList.lastOrNull()?.dtc?.toByteArray(),
    nightMode = nightModeDataList.lastOrNull()?.nightMode,
    environment = environmentDataList.lastOrNull()?.let { e ->
        CarEnvironment(if (e.hasTemperatureE3()) e.temperatureE3 / 1e3f else null, if (e.hasPressureE3()) e.pressureE3 / 1e3f else null,
            if (e.hasRain()) e.rain else null)
    },
    hvac = hvacDataList.lastOrNull()?.let { h ->
        CarHvac(if (h.hasTargetTemperatureE3()) h.targetTemperatureE3 / 1e3f else null, if (h.hasCurrentTemperatureE3()) h.currentTemperatureE3 / 1e3f else null)
    },
    drivingStatus = drivingStatusDataList.lastOrNull()?.status,
    deadReckoning = deadReckoningDataList.lastOrNull()?.let { d ->
        CarDeadReckoning(if (d.hasSteeringAngleE1()) d.steeringAngleE1 / 10f else null, d.wheelSpeedE3List.map { it / 1e3f })
    },
    passengerPresent = passengerDataList.lastOrNull()?.takeIf { it.hasPassengerPresent() }?.passengerPresent,
    doors = doorDataList.lastOrNull()?.let { d ->
        CarDoors(if (d.hasHoodOpen()) d.hoodOpen else null, if (d.hasTrunkOpen()) d.trunkOpen else null, d.doorOpenList.toList())
    },
    lights = lightDataList.lastOrNull()?.let { l ->
        CarLights(
            if (l.hasHeadLightState()) when (l.headLightState.number) { 2 -> HeadLights.ON; 3 -> HeadLights.HIGH; else -> HeadLights.OFF } else null,
            if (l.hasTurnIndicatorState()) when (l.turnIndicatorState.number) { 2 -> TurnSignal.LEFT; 3 -> TurnSignal.RIGHT; else -> TurnSignal.NONE } else null,
            if (l.hasHazardLightsOn()) l.hazardLightsOn else null,
        )
    },
    // tire_pressures_e2 names no unit: kPa is our reading of it.
    tirePressuresKpa = tirePressureDataList.lastOrNull()?.let { t -> t.tirePressuresE2List.map { it / 1e2f } },
    accelerometer = accelerometerDataList.lastOrNull()?.let { a ->
        CarVector(if (a.hasAccelerationXE3()) a.accelerationXE3 / 1e3f else null, if (a.hasAccelerationYE3()) a.accelerationYE3 / 1e3f else null,
            if (a.hasAccelerationZE3()) a.accelerationZE3 / 1e3f else null)
    },
    gyroscope = gyroscopeDataList.lastOrNull()?.let { g ->
        CarVector(if (g.hasRotationSpeedXE3()) g.rotationSpeedXE3 / 1e3f else null, if (g.hasRotationSpeedYE3()) g.rotationSpeedYE3 / 1e3f else null,
            if (g.hasRotationSpeedZE3()) g.rotationSpeedZE3 / 1e3f else null)
    },
    satellites = gpsSatelliteDataList.lastOrNull()?.let { g -> CarSatellites(g.numberInUse, if (g.hasNumberInView()) g.numberInView else null) },
    tollCardPresent = tollCardDataList.lastOrNull()?.isCardPresent,
    energyModel = vehicleEnergyModelDataList.lastOrNull()?.takeIf { it.hasVehicleInfo() }?.vehicleInfo?.toCarEnergyModel(),
    unused = buildMap {
        if (trailerDataCount > 0) put(CarSensor.TRAILER, 0)
        rawVehicleEnergyModelDataList.lastOrNull()?.let { put(CarSensor.RAW_ENERGY_MODEL, it.data.size()) }
        rawEvTripSettingsDataList.lastOrNull()?.let { put(CarSensor.RAW_EV_TRIP_SETTINGS, it.data.size()) }
    },
)

private fun VehicleInfo.toCarEnergyModel() = CarEnergyModel(
    // Without a value: the car doesn't know it yet.
    batteryLevelWh.value.takeIf { hasBatteryLevelWh() && it > 0 },
    batteryCapacityWh.value.takeIf { hasBatteryCapacityWh() && it > 0 },
    if (hasHvacStatus() && hvacStatus != HvacStatus.UNKNOWN_HVAC_STATUS) hvacStatus == HvacStatus.ON_HVAC_STATUS else null,
    if (hasExternalTempCelsius()) externalTempCelsius else null,
    if (hasBatteryTempCelsius()) batteryTempCelsius else null,
)
