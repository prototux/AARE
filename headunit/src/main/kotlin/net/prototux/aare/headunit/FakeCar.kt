package net.prototux.aare.headunit

import aap_protobuf.service.sensorsource.message.AccelerometerDataOuterClass.AccelerometerData
import aap_protobuf.service.sensorsource.message.CompassDataOuterClass.CompassData
import aap_protobuf.service.sensorsource.message.DeadReckoningDataOuterClass.DeadReckoningData
import aap_protobuf.service.sensorsource.message.DoorDataOuterClass.DoorData
import aap_protobuf.service.sensorsource.message.EnvironmentDataOuterClass.EnvironmentData
import aap_protobuf.service.sensorsource.message.EvConnectorTypeOuterClass.EvConnectorType
import aap_protobuf.service.sensorsource.message.FuelDataOuterClass.FuelData
import aap_protobuf.service.sensorsource.message.FuelTypeOuterClass.FuelType
import aap_protobuf.service.sensorsource.message.GpsSatelliteOuterClass.GpsSatelliteData
import aap_protobuf.service.sensorsource.message.GyroscopeDataOuterClass.GyroscopeData
import aap_protobuf.service.sensorsource.message.HeadLightStateOuterClass.HeadLightState
import aap_protobuf.service.sensorsource.message.HvacDataOuterClass.HvacData
import aap_protobuf.service.sensorsource.message.LightDataOuterClass.LightData
import aap_protobuf.service.sensorsource.message.OdometerDataOuterClass.OdometerData
import aap_protobuf.service.sensorsource.message.PassengerDataOuterClass.PassengerData
import aap_protobuf.service.sensorsource.message.RpmDataOuterClass.RpmData
import aap_protobuf.service.sensorsource.message.SensorBatchOuterClass.SensorBatch
import aap_protobuf.service.sensorsource.message.SensorTypeOuterClass.SensorType
import aap_protobuf.service.sensorsource.message.TirePressureDataOuterClass.TirePressureData
import aap_protobuf.service.sensorsource.message.TollCardDataOuterClass.TollCardData
import aap_protobuf.service.sensorsource.message.TurnIndicatorStateOuterClass.TurnIndicatorState
import aap_protobuf.service.sensorsource.message.VehicleEnergyModelDataOuterClass.VehicleEnergyModelData
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A plausible car, petrol or [electric], behind the desktop head unit's sensors, so the phone side (car apps'
 * CarInfo/CarSensors, the assistant) can be tried without a car: engine speed, odometer and fuel
 * that follow the simulated drive, weather, climate, doors, lights, tyres, motion sensors.
 * One rear tyre is a little flat and the driver's door opens when parked, to exercise warnings.
 * The electric one has the sensors of a Ford F-150 Lightning, and a cold battery that it warms
 * (much faster than a real one) while the phone names a fast charger as the next stop.
 */
class FakeCar(
    private val electric: Boolean = false,
    /** A real car's energy model to send instead of the small one made up here. */
    private val energyModel: VehicleEnergyModelData? = null,
    /** 0, or how many seconds an electric car takes to learn its battery's level, as a Lightning does. */
    private val batteryAfterS: Int = 0,
) {
    /** Advertised on top of the head unit's basic sensors. */
    val sensors: List<SensorType> = if (electric) ELECTRIC_SENSORS else SENSORS
    val fuelTypes: List<FuelType> = listOf(if (electric) FuelType.FUEL_TYPE_ELECTRIC else FuelType.FUEL_TYPE_UNLEADED)
    /** What a US electric car takes: slow J1772, fast CCS1. Route planners look for chargers by it. */
    val connectors: List<EvConnectorType> = if (electric) listOf(EvConnectorType.EV_CONNECTOR_TYPE_J1772, EvConnectorType.EV_CONNECTOR_TYPE_COMBO_1) else emptyList()
    /** The phone's route has a fast charger next. */
    @Volatile var chargerAhead = false
    private var batteryC = -2.0
    private val started = AtomicBoolean(false)
    private var odometerKm = 48_213.4
    private var tripKm = 0.0
    private var fuelPercent = 64.0
    private var cabinC = 27.0
    private var lastTickMs = 0L
    private var seconds = 0.0
    private var lastSpeed = 0.0
    private var lastBearing: Double? = null

    /** Sends [tick] every second from the first request on (idempotent). */
    fun start(timer: ScheduledExecutorService, tick: () -> Unit) {
        if (started.compareAndSet(false, true)) runCatching { timer.scheduleAtFixedRate(tick, 1, 1, TimeUnit.SECONDS) }
    }

    /** The next sample of every wanted sensor this car fakes, or null if none is wanted. Timer thread only. */
    fun batch(wanted: Set<SensorType>, fix: Fix?, driving: Boolean, night: Boolean): SensorBatch.Builder? {
        val now = System.currentTimeMillis()
        val dt = if (lastTickMs == 0L) 1.0 else ((now - lastTickMs) / 1000.0).coerceIn(0.1, 5.0)
        lastTickMs = now
        seconds += dt
        val batteryKnown = !electric || seconds >= batteryAfterS
        val speed = if (driving) fix?.speed ?: 0.0 else 0.0
        val accel = (speed - lastSpeed) / dt
        lastSpeed = speed
        val bearing = fix?.bearing
        val yawRate = if (bearing != null && lastBearing != null) Math.toRadians(((bearing - lastBearing!! + 540) % 360) - 180) / dt else 0.0
        lastBearing = bearing
        val km = speed * dt / 1000
        odometerKm += km; tripKm += km
        // 6 l/100 km from a 50 l tank; 25 kWh/100 km from a battery, and the climate's 1.5 kW also while it stands.
        val used = if (electric) (km * 250 + dt * 1500 / 3600) / BATTERY_WH * 100 else km * 0.12
        fuelPercent = (fuelPercent - used).coerceAtLeast(3.0)
        cabinC += (21.0 - cabinC) * 0.02 * dt
        val wave = sin(now / 600_000.0 * 2 * PI) // slow drift over ten minutes

        val b = SensorBatch.newBuilder()
        fun want(t: SensorType) = t in wanted
        if (want(SensorType.SENSOR_RPM)) {
            val rpm = if (speed < 0.5) 780.0 else (900 + speed * 55).coerceAtMost(3200.0)
            b.addRpmData(RpmData.newBuilder().setRpmE3((rpm * 1e3).toInt()))
        }
        if (want(SensorType.SENSOR_ODOMETER)) b.addOdometerData(OdometerData.newBuilder().setKmsE1((odometerKm * 10).toInt()).setTripKmsE1((tripKm * 10).toInt()))
        if (want(SensorType.SENSOR_FUEL)) {
            // range: km (see CarData.Fuel on the phone side).
            // The range comes before the level.
            val range = if (batteryKnown || seconds >= batteryAfterS * 0.6) (fuelPercent * 50 / 100 / 6 * 100).toInt() else 0
            b.addFuelData(FuelData.newBuilder().setFuelLevel(if (batteryKnown) fuelPercent.toInt() else 0).setRange(range)
                .setLowFuelWarning(fuelPercent < 10))
        }
        if (want(SensorType.SENSOR_ENVIRONMENT_DATA)) {
            b.addEnvironmentData(EnvironmentData.newBuilder().setTemperatureE3(((18.5 + 1.5 * wave) * 1e3).toInt())
                .setPressureE3(101_300).setRain(0))
        }
        if (want(SensorType.SENSOR_HVAC_DATA)) {
            b.addHvacData(HvacData.newBuilder().setTargetTemperatureE3(21_000).setCurrentTemperatureE3((cabinC * 1e3).toInt()))
        }
        if (want(SensorType.SENSOR_DOOR_DATA)) {
            b.addDoorData(DoorData.newBuilder().setHoodOpen(false).setTrunkOpen(false)
                .addDoorOpen(!driving).addDoorOpen(false).addDoorOpen(false).addDoorOpen(false))
        }
        if (want(SensorType.SENSOR_LIGHT_DATA)) {
            val turn = when {
                yawRate > 0.05 -> TurnIndicatorState.TURN_INDICATOR_RIGHT
                yawRate < -0.05 -> TurnIndicatorState.TURN_INDICATOR_LEFT
                else -> TurnIndicatorState.TURN_INDICATOR_NONE
            }
            b.addLightData(LightData.newBuilder().setHeadLightState(if (night) HeadLightState.HEAD_LIGHT_STATE_ON else HeadLightState.HEAD_LIGHT_STATE_OFF)
                .setTurnIndicatorState(turn).setHazardLightsOn(false))
        }
        // kPa × 100: front left, front right, rear left, rear right (a bit flat).
        if (want(SensorType.SENSOR_TIRE_PRESSURE_DATA)) b.addTirePressureData(TirePressureData.newBuilder().addAllTirePressuresE2(listOf(23_000, 23_100, 22_000, 18_500)))
        if (want(SensorType.SENSOR_ACCELEROMETER_DATA)) {
            // x: lateral (centripetal), y: longitudinal, z: gravity; m/s² × 1000.
            b.addAccelerometerData(AccelerometerData.newBuilder().setAccelerationXE3((speed * yawRate * 1e3).toInt())
                .setAccelerationYE3((accel * 1e3).toInt()).setAccelerationZE3(9_810))
        }
        if (want(SensorType.SENSOR_GYROSCOPE_DATA)) {
            b.addGyroscopeData(GyroscopeData.newBuilder().setRotationSpeedXE3(0).setRotationSpeedYE3(0).setRotationSpeedZE3((yawRate * 1e3).toInt()))
        }
        if (want(SensorType.SENSOR_COMPASS) && bearing != null) b.addCompassData(CompassData.newBuilder().setBearingE6((bearing * 1e6).toInt()).setPitchE6(0).setRollE6(0))
        if (want(SensorType.SENSOR_DEAD_RECKONING_DATA)) {
            // Bicycle model, 2.7 m wheelbase: steering angle from the yaw rate.
            val steer = if (speed > 0.5) Math.toDegrees(kotlin.math.atan(2.7 * yawRate / speed)) * 15 else 0.0
            b.addDeadReckoningData(DeadReckoningData.newBuilder().setSteeringAngleE1((steer * 10).toInt())
                .addAllWheelSpeedE3(List(4) { (speed * 1e3).toInt() }))
        }
        if (want(SensorType.SENSOR_GPS_SATELLITE_DATA)) b.addGpsSatelliteData(GpsSatelliteData.newBuilder().setNumberInUse(9).setNumberInView(14))
        if (want(SensorType.SENSOR_VEHICLE_ENERGY_MODEL_DATA)) {
            if (chargerAhead) batteryC = (batteryC + 0.1 * dt).coerceAtMost(18.0)
            // To half a percent, and no value for one that isn't known.
            val level = when {
                batteryKnown -> int(((fuelPercent * 2).roundToInt() * BATTERY_WH / 200.0).roundToInt())
                seconds < 8 -> int(BATTERY_WH * 94 / 100)
                else -> VehicleEnergyModelData.Int32Value.newBuilder()
            }
            b.addVehicleEnergyModelData(energyModel ?: VehicleEnergyModelData.newBuilder().setVehicleInfo(VehicleEnergyModelData.VehicleInfo.newBuilder()
                .setMassKg(int(3175)).setBatteryLevelWh(level).setBatteryCapacityWh(int(BATTERY_WH))
                .setExternalTempCelsius(-5f).apply { if (batteryAfterS == 0) batteryTempCelsius = batteryC.toFloat() }).build())
        }
        if (want(SensorType.SENSOR_PASSENGER_DATA)) b.addPassengerData(PassengerData.newBuilder().setPassengerPresent(false))
        if (want(SensorType.SENSOR_TOLL_CARD)) b.addTollCardData(TollCardData.newBuilder().setIsCardPresent(true))
        return b.takeIf { it.build().serializedSize > 0 }
    }

    private fun int(value: Int) = VehicleEnergyModelData.Int32Value.newBuilder().setValue(value)

    private companion object {
        const val BATTERY_WH = 92_403
        val ELECTRIC_SENSORS = listOf(SensorType.SENSOR_FUEL, SensorType.SENSOR_GPS_SATELLITE_DATA,
            SensorType.SENSOR_VEHICLE_ENERGY_MODEL_DATA, SensorType.SENSOR_TRAILER_DATA)
        val SENSORS = listOf(
            SensorType.SENSOR_COMPASS, SensorType.SENSOR_RPM, SensorType.SENSOR_ODOMETER, SensorType.SENSOR_FUEL,
            SensorType.SENSOR_ENVIRONMENT_DATA, SensorType.SENSOR_HVAC_DATA, SensorType.SENSOR_DEAD_RECKONING_DATA,
            SensorType.SENSOR_PASSENGER_DATA, SensorType.SENSOR_DOOR_DATA, SensorType.SENSOR_LIGHT_DATA,
            SensorType.SENSOR_TIRE_PRESSURE_DATA, SensorType.SENSOR_ACCELEROMETER_DATA, SensorType.SENSOR_GYROSCOPE_DATA,
            SensorType.SENSOR_GPS_SATELLITE_DATA, SensorType.SENSOR_TOLL_CARD,
        )
    }
}
