package net.prototux.aare.car

import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.sensorsource.message.SensorBatchOuterClass.SensorBatch
import aap_protobuf.service.sensorsource.message.SensorTypeOuterClass.SensorType
import aap_protobuf.service.sensorsource.message.VehicleEnergyModelDataOuterClass.VehicleEnergyModelData
import android.util.Log
import net.prototux.aare.DiagLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.EnumMap
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Everything the car tells us about itself: who it is (service discovery) and the latest value
 * of each sensor, converted from AAP's fixed-point fields to plain units. One car at a time, so
 * this is process-wide; [discovered] starts a new car and [reset] forgets it.
 *
 * Fed from the session's reader thread; [state] and the listeners can be read from any thread.
 * Each value carries the wall-clock time it arrived ([Timed.atMillis]), since cars send some
 * sensors only when they change.
 */
object CarData {

    /** A sensor value and when it arrived (System.currentTimeMillis). */
    data class Timed<T>(val value: T, val atMillis: Long)

    data class Identity(val make: String, val model: String, val year: Int?)

    data class Speed(val metersPerSecond: Float, val cruiseEngaged: Boolean?, /** unit not documented by AAP */ val cruiseSetSpeed: Int?)
    data class Odometer(val km: Float, val tripKm: Float?)
    /** [rangeKm]: AAP's "range" has no unit suffix; the old car support library documents km. Null: the car doesn't know, or not yet. */
    data class Fuel(val levelPercent: Int?, val rangeKm: Int?, val low: Boolean?)
    data class Compass(val bearingDeg: Float, val pitchDeg: Float?, val rollDeg: Float?)
    data class Environment(val temperatureC: Float?, val pressureKpa: Float?, /** 0 = dry, higher = heavier rain */ val rain: Int?)
    data class Hvac(val targetC: Float?, val currentC: Float?)
    data class DeadReckoning(val steeringAngleDeg: Float?, val wheelSpeedsMps: List<Float>)
    data class Doors(val hoodOpen: Boolean?, val trunkOpen: Boolean?, val doorsOpen: List<Boolean>) {
        val anyOpen get() = hoodOpen == true || trunkOpen == true || doorsOpen.any { it }
    }
    enum class HeadLights { OFF, ON, HIGH }
    enum class Turn { NONE, LEFT, RIGHT }
    data class Lights(val headLights: HeadLights?, val turn: Turn?, val hazard: Boolean?)
    data class Vector3(val x: Float?, val y: Float?, val z: Float?)
    data class Satellites(val inUse: Int, val inView: Int?)
    /** An electric car's battery as the energy model reads it (sensor 23). */
    data class EnergyModel(
        val batteryWh: Int?, val capacityWh: Int?, val hvacOn: Boolean?,
        val outsideTemperatureC: Float?, val batteryTemperatureC: Float?,
        val massKg: Int? = null, val maxChargeW: Int? = null, val heatPump: Boolean? = null,
        /** While plugged in: seconds until the charge is done. */
        val chargeDoneInSeconds: Int? = null,
        val warmUp: WarmUpPlan? = null,
    ) {
        val batteryPercent: Float? get() =
            if (batteryWh != null && capacityWh != null && capacityWh > 0) 100f * batteryWh / capacityWh else null

        /** For the connection log: what the car gives, and what it leaves out. */
        fun summary(): String = "${kwh(batteryWh)} of ${kwh(capacityWh)} kWh, battery ${celsius(batteryTemperatureC)}, " +
            "outside ${celsius(outsideTemperatureC)}, climate ${hvacOn?.let { if (it) "on" else "off" } ?: "not given"}, " +
            "charges at up to ${kwh(maxChargeW)} kW, warm-up plan ${warmUp ?: "not given"}"

        private fun kwh(wh: Int?) = wh?.let { "%.1f".format(Locale.ROOT, it / 1000f) } ?: "?"
        private fun celsius(c: Float?) = c?.let { "%.1f °C".format(Locale.ROOT, it) } ?: "not given"
    }

    /** How the car says it warms its battery before fast charging. */
    data class WarmUpPlan(
        val powerW: Int?, /** Below this level it doesn't. */ val minimumWh: Int?,
        /** The battery temperature it aims for, by the charger's power in W. */
        val targetsC: List<Pair<Int, Float>>,
    )

    data class State(
        /** False until a car is connected; values below are then all null. */
        val connected: Boolean = false,
        val identity: Identity? = null,
        /** Sensors the car advertises (not all of them ever report). */
        val advertised: Set<SensorType> = emptySet(),
        /** AAP FuelType / EvConnectorType numbers (same numbering as the Car App Library's EnergyProfile). */
        val fuelTypes: List<Int> = emptyList(),
        val evConnectorTypes: List<Int> = emptyList(),

        val drivingStatus: Timed<Int>? = null,
        val nightMode: Timed<Boolean>? = null,
        val speed: Timed<Speed>? = null,
        val gear: Timed<Int>? = null,
        val parkingBrake: Timed<Boolean>? = null,
        val compass: Timed<Compass>? = null,
        val rpm: Timed<Float>? = null,
        val odometer: Timed<Odometer>? = null,
        val fuel: Timed<Fuel>? = null,
        val environment: Timed<Environment>? = null,
        val hvac: Timed<Hvac>? = null,
        val deadReckoning: Timed<DeadReckoning>? = null,
        val passengerPresent: Timed<Boolean>? = null,
        val doors: Timed<Doors>? = null,
        val lights: Timed<Lights>? = null,
        /** One per tyre, in kPa (AAP sends tire_pressures_e2; kPa is our reading of the unit). */
        val tirePressuresKpa: Timed<List<Float>>? = null,
        /** m/s² */
        val accelerometer: Timed<Vector3>? = null,
        /** rad/s */
        val gyroscope: Timed<Vector3>? = null,
        val satellites: Timed<Satellites>? = null,
        val tollCardPresent: Timed<Boolean>? = null,
        /** Raw OBD-II trouble codes, as the car sends them. */
        val diagnostics: Timed<ByteArray>? = null,
        val energyModel: Timed<EnergyModel>? = null,
        /** Worked out from the levels the energy model gave ([EnergyMeter]). */
        val energyUse: EnergyUse? = null,
    ) {
        fun has(type: SensorType) = type in advertised

        /** Runs on a battery it charges: says so, or describes that battery. */
        val electric: Boolean get() = FUEL_ELECTRIC in fuelTypes || has(SensorType.SENSOR_VEHICLE_ENERGY_MODEL_DATA)

        /** How full an electric car's battery is, as the car's own gauge has it where it sends that. */
        val batteryPercent: Float? get() = fuel?.value?.levelPercent?.takeIf { electric }?.toFloat() ?: energyModel?.value?.batteryPercent

        /** It reports its battery, but hasn't said yet how full it is: some take minutes to know after they are switched on. */
        val batteryAwaited: Boolean get() = electric && batteryPercent == null && (fuel != null || energyModel != null)

        /** GEAR_PARK is 101, GEAR_REVERSE 102, GEAR_DRIVE 100, numbers are manual gears. */
        val gearName: String? get() = gear?.value?.let {
            when (it) { 0 -> "neutral"; 100 -> "drive"; 101 -> "park"; 102 -> "reverse"; else -> "gear $it" }
        }
    }

    /** Which part of [State] a batch touched, so listeners only refresh what changed. */
    enum class Kind {
        LOCATION, COMPASS, SPEED, RPM, ODOMETER, FUEL, PARKING_BRAKE, GEAR, DIAGNOSTICS, NIGHT_MODE, ENVIRONMENT, HVAC,
        DRIVING_STATUS, DEAD_RECKONING, PASSENGER, DOORS, LIGHTS, TIRE_PRESSURE, ACCELEROMETER, GYROSCOPE, GPS_SATELLITES, TOLL_CARD,
        ENERGY_MODEL,
    }

    fun interface Listener {
        /** Called on the session's reader thread: post elsewhere for anything slow. */
        fun onCarData(state: State, changed: Set<Kind>)
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val listeners = CopyOnWriteArrayList<Listener>()
    private val lock = Any()
    /** Batch fields AARE has no use for that this car was already logged as sending. */
    private val loggedUnused = HashSet<String>()
    /** How many batches held each kind, for the connection log when the car goes. */
    private val received = EnumMap<Kind, Int>(Kind::class.java)
    private var meter = EnergyMeter()
    /** The first energy model, with a level nothing has borne out yet ([SETTLED_MS]). */
    private var unsettled: Timed<EnergyModel>? = null
    /** When [State.energyUse] was last worked out. */
    private var usedAt = 0L
    /** The connection log has the first level the car stands by. */
    private var levelLogged = false
    /** Whoever last called [discovered]: a quick reconnect's teardown must not [reset] a car the new session already found. */
    private var owner: Any? = null

    fun addListener(l: Listener) { listeners.addIfAbsent(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    /**
     * A new car: its identity and the sensors and fuels it advertises. Forgets the previous car's
     * values. [forceElectric]: see [fuelTypes].
     */
    fun discovered(response: ServiceDiscoveryResponse, owner: Any? = null, forceElectric: Boolean = false) {
        val hu = response.headunitInfo
        val sensors = response.channelsList.firstOrNull { it.hasSensorSourceService() }?.sensorSourceService
        synchronized(lock) {
            this.owner = owner
            loggedUnused.clear()
            received.clear()
            meter = EnergyMeter()
            unsettled = null
            levelLogged = false
            _state.value = State(
                connected = true,
                identity = Identity(hu.make.ifEmpty { response.make }, hu.model.ifEmpty { response.model },
                    hu.year.ifEmpty { response.year }.trim().toIntOrNull()),
                // sensor_type is optional: an unknown type parses as unset and would read as the default (location).
                advertised = sensors?.sensorsList?.filter { it.hasSensorType() }?.map { it.sensorType }?.toSet().orEmpty(),
                fuelTypes = fuelTypes(sensors?.supportedFuelTypesList?.map { it.number }.orEmpty(), forceElectric),
                evConnectorTypes = sensors?.supportedEvConnectorTypesList?.map { it.number }.orEmpty(),
            )
        }
        val now = _state.value
        DiagLog.add(summary(response, now.identity, now.advertised))
    }

    /** The car, its services and the sensors it advertises, as one connection log line. */
    internal fun summary(response: ServiceDiscoveryResponse, id: Identity?, advertised: Set<SensorType>): String =
        "car: " + listOfNotNull(id?.make?.ifBlank { null }, id?.model?.ifBlank { null }, id?.year?.toString()).joinToString(" ").ifEmpty { "unknown" } +
            "; services: ${response.channelsList.joinToString { serviceName(it) }}" +
            "; sensors: ${advertised.sortedBy { it.number }.joinToString { it.name.removePrefix("SENSOR_") }.ifEmpty { "none" }}"

    /** What a discovered service is, with its channel id; vendor extensions with their name. */
    internal fun serviceName(s: aap_protobuf.service.ServiceOuterClass.Service): String = when {
        s.hasSensorSourceService() -> "sensors"
        s.hasMediaSinkService() -> "media sink"
        s.hasInputSourceService() -> "input"
        s.hasMediaSourceService() -> "microphone"
        s.hasBluetoothService() -> "bluetooth"
        s.hasRadioService() -> "radio"
        s.hasNavigationStatusService() -> "navigation status"
        s.hasMediaPlaybackService() -> "media playback status"
        s.hasPhoneStatusService() -> "phone status"
        s.hasMediaBrowserService() -> "media browser"
        s.hasVendorExtensionService() -> "vendor extension '${s.vendorExtensionService.name}'"
        s.hasGenericNotificationService() -> "generic notification"
        s.hasWifiProjectionService() -> "wifi projection"
        else -> "unknown"
    } + "#${s.id}"

    /** AAP's FUEL_TYPE_UNKNOWN and FUEL_TYPE_ELECTRIC. */
    private const val FUEL_UNKNOWN = 0
    private const val FUEL_ELECTRIC = 10

    /**
     * The fuel types to tell apps. Some electric cars report none, or an unknown one (vehicles.json
     * `forceElectric`): those are made electric, so EV charging apps work.
     */
    fun fuelTypes(reported: List<Int>, forceElectric: Boolean): List<Int> =
        if (forceElectric && (reported.isEmpty() || FUEL_UNKNOWN in reported)) listOf(FUEL_ELECTRIC) else reported

    /** The car is gone, but only if [owner] still owns it: a session tearing down after a new one already reconnected must not wipe its data. */
    fun reset(owner: Any? = null) {
        synchronized(lock) {
            if (owner != null && this.owner !== owner) return
            this.owner = null
            if (received.isNotEmpty()) DiagLog.add("car data received: " + received.entries.joinToString { "${it.key} ${it.value}" })
            received.clear()
            _state.value = State()
        }
    }

    /** Folds a sensor batch, which came at [now], into [state] and tells the listeners what changed. Returns the changed kinds. */
    fun update(batch: SensorBatch, now: Long = System.currentTimeMillis()): Set<Kind> {
        val changed = HashSet<Kind>()
        val next = synchronized(lock) {
            var s = _state.value
            // A batch may hold several samples of a sensor: the last one is the newest.
            if (batch.locationDataCount > 0) changed += Kind.LOCATION // the Location itself lives in CarRuntime
            batch.compassDataList.lastOrNull()?.let { c ->
                s = s.copy(compass = Timed(Compass(c.bearingE6 / 1e6f, if (c.hasPitchE6()) c.pitchE6 / 1e6f else null,
                    if (c.hasRollE6()) c.rollE6 / 1e6f else null), now)); changed += Kind.COMPASS
            }
            batch.speedDataList.lastOrNull()?.let { v ->
                s = s.copy(speed = Timed(Speed(v.speedE3 / 1e3f, if (v.hasCruiseEngaged()) v.cruiseEngaged else null,
                    if (v.hasCruiseSetSpeed()) v.cruiseSetSpeed else null), now)); changed += Kind.SPEED
                meter.speed(v.speedE3 / 1e3f, now)
            }
            batch.rpmDataList.lastOrNull()?.let { s = s.copy(rpm = Timed(it.rpmE3 / 1e3f, now)); changed += Kind.RPM }
            batch.odometerDataList.lastOrNull()?.let { o ->
                s = s.copy(odometer = Timed(Odometer(o.kmsE1 / 10f, if (o.hasTripKmsE1()) o.tripKmsE1 / 10f else null), now)); changed += Kind.ODOMETER
            }
            batch.fuelDataList.lastOrNull()?.let { f ->
                // Nothing left, and no warning of it: that's no empty battery or tank, but a car that doesn't know yet.
                val unknown = f.hasLowFuelWarning() && !f.lowFuelWarning
                s = s.copy(fuel = Timed(Fuel(f.fuelLevel.takeIf { f.hasFuelLevel() && !(unknown && it <= 0) }, f.range.takeIf { f.hasRange() && !(unknown && it <= 0) },
                    if (f.hasLowFuelWarning()) f.lowFuelWarning else null), now)); changed += Kind.FUEL
            }
            batch.parkingBrakeDataList.lastOrNull()?.let { s = s.copy(parkingBrake = Timed(it.parkingBrake, now)); changed += Kind.PARKING_BRAKE }
            batch.gearDataList.lastOrNull()?.let { s = s.copy(gear = Timed(it.gear.number, now)); changed += Kind.GEAR }
            batch.diagnosticsDataList.lastOrNull()?.let { s = s.copy(diagnostics = Timed(it.dtc.toByteArray(), now)); changed += Kind.DIAGNOSTICS }
            batch.nightModeDataList.lastOrNull()?.let { s = s.copy(nightMode = Timed(it.nightMode, now)); changed += Kind.NIGHT_MODE }
            batch.environmentDataList.lastOrNull()?.let { e ->
                s = s.copy(environment = Timed(Environment(if (e.hasTemperatureE3()) e.temperatureE3 / 1e3f else null,
                    if (e.hasPressureE3()) e.pressureE3 / 1e3f else null, if (e.hasRain()) e.rain else null), now)); changed += Kind.ENVIRONMENT
            }
            batch.hvacDataList.lastOrNull()?.let { h ->
                s = s.copy(hvac = Timed(Hvac(if (h.hasTargetTemperatureE3()) h.targetTemperatureE3 / 1e3f else null,
                    if (h.hasCurrentTemperatureE3()) h.currentTemperatureE3 / 1e3f else null), now)); changed += Kind.HVAC
            }
            batch.drivingStatusDataList.lastOrNull()?.let { s = s.copy(drivingStatus = Timed(it.status, now)); changed += Kind.DRIVING_STATUS }
            batch.deadReckoningDataList.lastOrNull()?.let { d ->
                s = s.copy(deadReckoning = Timed(DeadReckoning(if (d.hasSteeringAngleE1()) d.steeringAngleE1 / 10f else null,
                    d.wheelSpeedE3List.map { it / 1e3f }), now)); changed += Kind.DEAD_RECKONING
            }
            batch.passengerDataList.lastOrNull()?.let { p ->
                if (p.hasPassengerPresent()) { s = s.copy(passengerPresent = Timed(p.passengerPresent, now)); changed += Kind.PASSENGER }
            }
            batch.doorDataList.lastOrNull()?.let { d ->
                s = s.copy(doors = Timed(Doors(if (d.hasHoodOpen()) d.hoodOpen else null, if (d.hasTrunkOpen()) d.trunkOpen else null,
                    d.doorOpenList.toList()), now)); changed += Kind.DOORS
            }
            batch.lightDataList.lastOrNull()?.let { l ->
                val head = if (l.hasHeadLightState()) when (l.headLightState.number) { 2 -> HeadLights.ON; 3 -> HeadLights.HIGH; else -> HeadLights.OFF } else null
                val turn = if (l.hasTurnIndicatorState()) when (l.turnIndicatorState.number) { 2 -> Turn.LEFT; 3 -> Turn.RIGHT; else -> Turn.NONE } else null
                s = s.copy(lights = Timed(Lights(head, turn, if (l.hasHazardLightsOn()) l.hazardLightsOn else null), now)); changed += Kind.LIGHTS
            }
            batch.tirePressureDataList.lastOrNull()?.let { t ->
                s = s.copy(tirePressuresKpa = Timed(t.tirePressuresE2List.map { it / 1e2f }, now)); changed += Kind.TIRE_PRESSURE
            }
            batch.accelerometerDataList.lastOrNull()?.let { a ->
                s = s.copy(accelerometer = Timed(Vector3(if (a.hasAccelerationXE3()) a.accelerationXE3 / 1e3f else null,
                    if (a.hasAccelerationYE3()) a.accelerationYE3 / 1e3f else null,
                    if (a.hasAccelerationZE3()) a.accelerationZE3 / 1e3f else null), now)); changed += Kind.ACCELEROMETER
            }
            batch.gyroscopeDataList.lastOrNull()?.let { g ->
                s = s.copy(gyroscope = Timed(Vector3(if (g.hasRotationSpeedXE3()) g.rotationSpeedXE3 / 1e3f else null,
                    if (g.hasRotationSpeedYE3()) g.rotationSpeedYE3 / 1e3f else null,
                    if (g.hasRotationSpeedZE3()) g.rotationSpeedZE3 / 1e3f else null), now)); changed += Kind.GYROSCOPE
            }
            batch.gpsSatelliteDataList.lastOrNull()?.let { g ->
                s = s.copy(satellites = Timed(Satellites(g.numberInUse, if (g.hasNumberInView()) g.numberInView else null), now)); changed += Kind.GPS_SATELLITES
            }
            batch.tollCardDataList.lastOrNull()?.let { s = s.copy(tollCardPresent = Timed(it.isCardPresent, now)); changed += Kind.TOLL_CARD }
            batch.vehicleEnergyModelDataList.lastOrNull()?.takeIf { it.hasVehicleInfo() }?.let { m ->
                val model = energyModel(m)
                if (s.energyModel == null) {
                    DiagLog.add("car battery: ${model.summary()}")
                    unsettled = Timed(model, now)
                    s = s.copy(energyModel = Timed(model.copy(batteryWh = null, capacityWh = null), now)); changed += Kind.ENERGY_MODEL
                } else if (unsettled?.value?.sameLevel(model) == true) {
                    // The same again bears nothing out: a stand-in may be repeated.
                    unsettled = Timed(model, unsettled!!.atMillis)
                    s = s.copy(energyModel = Timed(model.copy(batteryWh = null, capacityWh = null), now)); changed += Kind.ENERGY_MODEL
                } else {
                    unsettled = null
                    s = s.withEnergy(Timed(model, now), now); changed += Kind.ENERGY_MODEL
                }
            }
            unsettled?.takeIf { now - it.atMillis >= SETTLED_MS }?.let {
                unsettled = null
                s = s.withEnergy(it, now); changed += Kind.ENERGY_MODEL
            }
            // A car that uses little sends no new level for minutes, and less and less is right for that.
            if (s.energyUse != null && now - usedAt >= USE_MS) { usedAt = now; s = s.copy(energyUse = meter.use(now)) }
            // Nothing in AARE (nor in the Car App Library) takes these: say once that the car sends them.
            if (batch.trailerDataCount > 0) logUnused("trailer data")
            batch.rawVehicleEnergyModelDataList.lastOrNull()?.let { logUnused("raw energy model (${it.data.size()} bytes)", "raw energy model") }
            batch.rawEvTripSettingsDataList.lastOrNull()?.let { logUnused("raw EV trip settings (${it.data.size()} bytes)", "raw EV trip settings") }
            for (kind in changed) received[kind] = (received[kind] ?: 0) + 1
            _state.value = s
            s
        }
        if (changed.isNotEmpty()) for (l in listeners) runCatching { l.onCarData(next, changed) }
        return changed
    }

    private fun EnergyModel.sameLevel(other: EnergyModel) = batteryWh == other.batteryWh && capacityWh == other.capacityWh

    /** This with the battery as [model] has it. Called under [lock]. */
    private fun State.withEnergy(model: Timed<EnergyModel>, now: Long): State {
        val left = model.value.batteryWh
        if (left != null) {
            meter.level(left, now, model.value.capacityWh)
            if (!levelLogged) DiagLog.add("car battery: the first level is ${model.value.summary()}")
            levelLogged = true
        }
        usedAt = now
        return copy(energyModel = model, energyUse = meter.use(now))
    }

    private fun energyModel(m: VehicleEnergyModelData): EnergyModel {
        val v = m.vehicleInfo
        return EnergyModel(
            // Without a value: the car doesn't know it yet.
            v.batteryLevelWh.value.takeIf { v.hasBatteryLevelWh() && it > 0 },
            v.batteryCapacityWh.value.takeIf { v.hasBatteryCapacityWh() && it > 0 },
            if (v.hasHvacStatus() && v.hvacStatus != VehicleEnergyModelData.HvacStatus.UNKNOWN_HVAC_STATUS)
                v.hvacStatus == VehicleEnergyModelData.HvacStatus.ON_HVAC_STATUS else null,
            v.externalTempCelsius.takeIf { v.hasExternalTempCelsius() && it in POSSIBLE_C },
            v.batteryTempCelsius.takeIf { v.hasBatteryTempCelsius() && it in POSSIBLE_C },
            massKg = if (v.hasMassKg()) v.massKg.value else null,
            maxChargeW = if (v.hasMaxChargingRateWatts()) v.maxChargingRateWatts else null,
            heatPump = if (v.hasHeatPump()) v.heatPump else null,
            chargeDoneInSeconds = if (m.currentChargingTime.hasRemainingSeconds()) m.currentChargingTime.remainingSeconds.value else null,
            warmUp = if (m.hasBatteryPreconditioning()) m.batteryPreconditioning.let { p ->
                WarmUpPlan(if (p.hasPowerWatts()) p.powerWatts else null, if (p.hasMinimumLevelWh()) p.minimumLevelWh else null,
                    p.targetsList.map { it.chargerWatts to it.batteryTempCelsius })
            } else null,
        )
    }

    /** Called under [lock]. */
    private fun logUnused(what: String, key: String = what) {
        if (loggedUnused.add(key)) Log.i(TAG, "the car sends $what, which AARE doesn't use")
    }

    private const val TAG = "AareCarData"

    /**
     * The first energy model can be a stand-in: a Ford F-150 Lightning answers at once with a nearly full battery, whatever it
     * is, and takes that back 7 s later. A level counts once another one has come, or none in this time.
     */
    private const val SETTLED_MS = 15_000L

    /** How often the use is worked out while no new level comes: each time the picture may be drawn again. */
    private const val USE_MS = 10_000L

    /** What air and batteries can have. A Lightning that is switched off says 87 °C, the byte 254, which stands for "unknown". */
    private val POSSIBLE_C = -60f..80f
}
