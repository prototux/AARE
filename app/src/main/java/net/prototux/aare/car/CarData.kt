package net.prototux.aare.car

import android.util.Log
import net.prototux.aare.link.CarAbout
import net.prototux.aare.link.CarCompass
import net.prototux.aare.link.CarDeadReckoning
import net.prototux.aare.link.CarDoors
import net.prototux.aare.link.CarEnergyModel
import net.prototux.aare.link.CarEnvironment
import net.prototux.aare.link.CarFuel
import net.prototux.aare.link.CarGear
import net.prototux.aare.link.CarHvac
import net.prototux.aare.link.CarLights
import net.prototux.aare.link.CarOdometer
import net.prototux.aare.link.CarReadings
import net.prototux.aare.link.CarSatellites
import net.prototux.aare.link.CarSensor
import net.prototux.aare.link.CarSpeed
import net.prototux.aare.link.CarVector
import net.prototux.aare.DiagLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Everything the car tells us about itself: who it is (service discovery) and the latest value
 * of each sensor. One car at a time, so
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

    data class State(
        /** False until a car is connected; values below are then all null. */
        val connected: Boolean = false,
        val identity: Identity? = null,
        /** Sensors the car advertises (not all of them ever report). */
        val advertised: Set<CarSensor> = emptySet(),
        /** Numbered like the Car App Library's EnergyProfile. */
        val fuelTypes: List<Int> = emptyList(),
        val evConnectorTypes: List<Int> = emptyList(),

        val drivingStatus: Timed<Int>? = null,
        val nightMode: Timed<Boolean>? = null,
        val speed: Timed<CarSpeed>? = null,
        val gear: Timed<Int>? = null,
        val parkingBrake: Timed<Boolean>? = null,
        val compass: Timed<CarCompass>? = null,
        val rpm: Timed<Float>? = null,
        val odometer: Timed<CarOdometer>? = null,
        val fuel: Timed<CarFuel>? = null,
        val environment: Timed<CarEnvironment>? = null,
        val hvac: Timed<CarHvac>? = null,
        val deadReckoning: Timed<CarDeadReckoning>? = null,
        val passengerPresent: Timed<Boolean>? = null,
        val doors: Timed<CarDoors>? = null,
        val lights: Timed<CarLights>? = null,
        /** One per tyre. */
        val tirePressuresKpa: Timed<List<Float>>? = null,
        /** m/s² */
        val accelerometer: Timed<CarVector>? = null,
        /** rad/s */
        val gyroscope: Timed<CarVector>? = null,
        val satellites: Timed<CarSatellites>? = null,
        val tollCardPresent: Timed<Boolean>? = null,
        /** Raw OBD-II trouble codes, as the car sends them. */
        val diagnostics: Timed<ByteArray>? = null,
        val energyModel: Timed<CarEnergyModel>? = null,
    ) {
        fun has(sensor: CarSensor) = sensor in advertised

        /** Numbers other than [CarGear]'s are manual gears. */
        val gearName: String? get() = gear?.value?.let {
            when (it) {
                CarGear.NEUTRAL -> "neutral"
                CarGear.DRIVE -> "drive"
                CarGear.PARK -> "park"
                CarGear.REVERSE -> "reverse"
                else -> "gear $it"
            }
        }
    }

    fun interface Listener {
        /** [changed]: what the news was about. Called on the session's reader thread: post elsewhere for anything slow. */
        fun onCarData(state: State, changed: Set<CarSensor>)
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val listeners = CopyOnWriteArrayList<Listener>()
    private val lock = Any()
    /** What AARE has no use for that this car was already logged as sending. */
    private val loggedUnused = HashSet<CarSensor>()
    /** Whoever last called [discovered]: a quick reconnect's teardown must not [reset] a car the new session already found. */
    private var owner: Any? = null
    /** The first energy model, with a level nothing has borne out yet ([SETTLED_MS]). */
    private var unsettled: Timed<CarEnergyModel>? = null

    fun addListener(l: Listener) { listeners.addIfAbsent(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    /**
     * A new car: its identity and the sensors and fuels it advertises. Forgets the previous car's
     * values. [forceElectric]: see [fuelTypes].
     */
    fun discovered(about: CarAbout, owner: Any? = null, forceElectric: Boolean = false) {
        synchronized(lock) {
            this.owner = owner
            unsettled = null
            loggedUnused.clear()
            _state.value = State(
                connected = true,
                identity = Identity(about.make, about.model, about.year),
                advertised = about.sensors,
                fuelTypes = fuelTypes(about.fuelTypes, forceElectric),
                evConnectorTypes = about.evConnectorTypes,
            )
        }
        DiagLog.add(summary(about))
    }

    /** The car, its services and the sensors it advertises, as one connection log line. */
    internal fun summary(about: CarAbout): String =
        "car: " + listOfNotNull(about.make.ifBlank { null }, about.model.ifBlank { null }, about.year?.toString()).joinToString(" ").ifEmpty { "unknown" } +
            "; services: ${about.services.joinToString()}" +
            "; sensors: ${about.sensors.sorted().joinToString { it.name }.ifEmpty { "none" }}"

    /** EnergyProfile's unknown and electric. */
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
            unsettled = null
            _state.value = State()
        }
    }

    /** Folds the car's news into [state] and tells the listeners what changed. Returns what did. */
    fun update(news: CarReadings, now: Long = System.currentTimeMillis()): Set<CarSensor> {
        val changed = HashSet<CarSensor>()
        /** [value] with its time, or what was known ([old]) when there's no news. */
        fun <T : Any> fresh(sensor: CarSensor, value: T?, old: Timed<T>?): Timed<T>? =
            if (value == null) old else Timed(value, now).also { changed += sensor }
        val next = synchronized(lock) {
            val s = _state.value
            if (news.location != null) changed += CarSensor.LOCATION // the Location itself lives in CarRuntime
            val energy = news.energyModel?.let { energyModel(it, s, now) }
                ?: unsettled?.takeIf { now - it.atMillis >= SETTLED_MS }?.let { unsettled = null; it.value }
            _state.value = s.copy(
                compass = fresh(CarSensor.COMPASS, news.compass, s.compass),
                speed = fresh(CarSensor.SPEED, news.speed, s.speed),
                rpm = fresh(CarSensor.RPM, news.rpm, s.rpm),
                odometer = fresh(CarSensor.ODOMETER, news.odometer, s.odometer),
                fuel = fresh(CarSensor.FUEL, news.fuel?.let(::fuel), s.fuel),
                parkingBrake = fresh(CarSensor.PARKING_BRAKE, news.parkingBrake, s.parkingBrake),
                gear = fresh(CarSensor.GEAR, news.gear, s.gear),
                diagnostics = fresh(CarSensor.DIAGNOSTICS, news.diagnostics, s.diagnostics),
                nightMode = fresh(CarSensor.NIGHT_MODE, news.nightMode, s.nightMode),
                environment = fresh(CarSensor.ENVIRONMENT, news.environment, s.environment),
                hvac = fresh(CarSensor.HVAC, news.hvac, s.hvac),
                drivingStatus = fresh(CarSensor.DRIVING_STATUS, news.drivingStatus, s.drivingStatus),
                deadReckoning = fresh(CarSensor.DEAD_RECKONING, news.deadReckoning, s.deadReckoning),
                passengerPresent = fresh(CarSensor.PASSENGER, news.passengerPresent, s.passengerPresent),
                doors = fresh(CarSensor.DOORS, news.doors, s.doors),
                lights = fresh(CarSensor.LIGHTS, news.lights, s.lights),
                tirePressuresKpa = fresh(CarSensor.TIRE_PRESSURE, news.tirePressuresKpa, s.tirePressuresKpa),
                accelerometer = fresh(CarSensor.ACCELEROMETER, news.accelerometer, s.accelerometer),
                gyroscope = fresh(CarSensor.GYROSCOPE, news.gyroscope, s.gyroscope),
                satellites = fresh(CarSensor.GPS_SATELLITES, news.satellites, s.satellites),
                tollCardPresent = fresh(CarSensor.TOLL_CARD, news.tollCardPresent, s.tollCardPresent),
                energyModel = fresh(CarSensor.ENERGY_MODEL, energy, s.energyModel),
            )
            // Nothing in AARE (nor in the Car App Library) takes these: say once that the car sends them.
            for ((sensor, bytes) in news.unused) if (loggedUnused.add(sensor)) {
                Log.i(TAG, "the car sends ${sensor.name.lowercase().replace('_', ' ')}${if (bytes > 0) " ($bytes bytes)" else ""}, which AARE doesn't use")
            }
            _state.value
        }
        if (changed.isNotEmpty()) for (l in listeners) runCatching { l.onCarData(next, changed) }
        return changed
    }

    /** Nothing left, and no warning of it: that's no empty battery or tank, but a car that doesn't know yet. */
    private fun fuel(f: CarFuel): CarFuel {
        fun known(value: Int?) = value?.takeIf { f.low != false || it > 0 }
        return f.copy(levelPercent = known(f.levelPercent), rangeKm = known(f.rangeKm))
    }

    /** What to believe of the energy model [sent], see [SETTLED_MS] and [POSSIBLE_C]. Called under [lock]. */
    private fun energyModel(sent: CarEnergyModel, s: State, now: Long): CarEnergyModel {
        val model = sent.copy(outsideTemperatureC = sent.outsideTemperatureC?.takeIf { it in POSSIBLE_C },
            batteryTemperatureC = sent.batteryTemperatureC?.takeIf { it in POSSIBLE_C })
        val first = unsettled
        // The same level again bears nothing out: a stand-in may be repeated. The rest counts at once.
        val waits = s.energyModel == null || (first != null && first.value.sameLevel(model))
        unsettled = if (waits) Timed(model, first?.atMillis ?: now) else null
        // Waited long enough with this very news: it counts now.
        unsettled?.takeIf { now - it.atMillis >= SETTLED_MS }?.let { unsettled = null; return it.value }
        return if (waits) model.copy(batteryWh = null, capacityWh = null) else model
    }

    private fun CarEnergyModel.sameLevel(other: CarEnergyModel) = batteryWh == other.batteryWh && capacityWh == other.capacityWh

    private const val TAG = "AareCarData"

    /**
     * The first energy model can be a stand-in: a Ford F-150 Lightning answers at once with a nearly full battery, whatever it
     * is, and takes that back 7 s later. A level counts once another one has come, or none in this time.
     */
    private const val SETTLED_MS = 15_000L

    /** What air and batteries can have. A Lightning that is switched off says 87 °C, the byte 254, which stands for "unknown". */
    private val POSSIBLE_C = -60f..80f
}
