package net.prototux.aare.link

/** What a car can measure or say about itself. The names show in the connection log and on the "Car data" page. */
enum class CarSensor {
    LOCATION, COMPASS, SPEED, RPM, ODOMETER, FUEL, PARKING_BRAKE, GEAR, DIAGNOSTICS, NIGHT_MODE, ENVIRONMENT, HVAC,
    DRIVING_STATUS, DEAD_RECKONING, PASSENGER, DOORS, LIGHTS, TIRE_PRESSURE, ACCELEROMETER, GYROSCOPE, GPS_SATELLITES, TOLL_CARD,
    ENERGY_MODEL, TRAILER, RAW_ENERGY_MODEL, RAW_EV_TRIP_SETTINGS,
}

/** The car as it introduces itself when it connects. */
data class CarAbout(
    val make: String = "",
    val model: String = "",
    val year: Int? = null,
    /** The sensors it says it has (not all of them ever report). */
    val sensors: Set<CarSensor> = emptySet(),
    /** Numbered like the Car App Library's EnergyProfile: fuels and charging connectors. */
    val fuelTypes: List<Int> = emptyList(),
    val evConnectorTypes: List<Int> = emptyList(),
    /** What it offers the phone, in words for the connection log. */
    val services: List<String> = emptyList(),
)

data class CarLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float? = null,
    val altitudeM: Double? = null,
    val speedMps: Float? = null,
    val bearingDeg: Float? = null,
)

data class CarSpeed(val metersPerSecond: Float, val cruiseEngaged: Boolean? = null, /** in the car's own unit, which it doesn't name */ val cruiseSetSpeed: Int? = null)
data class CarOdometer(val km: Float, val tripKm: Float? = null)
data class CarFuel(val levelPercent: Int?, val rangeKm: Int?, val low: Boolean?)
data class CarCompass(val bearingDeg: Float, val pitchDeg: Float? = null, val rollDeg: Float? = null)
data class CarEnvironment(val temperatureC: Float?, val pressureKpa: Float?, /** 0 = dry, higher = heavier rain */ val rain: Int?)
data class CarHvac(val targetC: Float?, val currentC: Float?)
data class CarDeadReckoning(val steeringAngleDeg: Float?, val wheelSpeedsMps: List<Float>)
data class CarDoors(val hoodOpen: Boolean?, val trunkOpen: Boolean?, val doorsOpen: List<Boolean>) {
    val anyOpen get() = hoodOpen == true || trunkOpen == true || doorsOpen.any { it }
}
enum class HeadLights { OFF, ON, HIGH }
enum class TurnSignal { NONE, LEFT, RIGHT }
data class CarLights(val headLights: HeadLights?, val turn: TurnSignal?, val hazard: Boolean?)
data class CarVector(val x: Float?, val y: Float?, val z: Float?)
data class CarSatellites(val inUse: Int, val inView: Int?)

/** An electric car's battery as it models it. */
data class CarEnergyModel(
    val batteryWh: Int?, val capacityWh: Int?, val hvacOn: Boolean?,
    val outsideTemperatureC: Float?, val batteryTemperatureC: Float?,
) {
    val batteryPercent: Float? get() =
        if (batteryWh != null && capacityWh != null && capacityWh > 0) 100f * batteryWh / capacityWh else null
}

/** The gears a car names with a number: [NEUTRAL], the manual ones from 1, and these. */
object CarGear {
    const val NEUTRAL = 0
    const val DRIVE = 100
    const val PARK = 101
    const val REVERSE = 102
}

/**
 * News from the car's sensors, in plain units. What isn't in it is null and stays as it was. The values are what the car
 * sent, even where that can't be true: making sense of them is the app's, once for every protocol.
 */
data class CarReadings(
    val location: CarLocation? = null,
    val compass: CarCompass? = null,
    val speed: CarSpeed? = null,
    val rpm: Float? = null,
    val odometer: CarOdometer? = null,
    val fuel: CarFuel? = null,
    val parkingBrake: Boolean? = null,
    /** See [CarGear]. */
    val gear: Int? = null,
    /** Raw OBD-II trouble codes. */
    val diagnostics: ByteArray? = null,
    val nightMode: Boolean? = null,
    val environment: CarEnvironment? = null,
    val hvac: CarHvac? = null,
    /** What the car forbids while driving, as flags; 0: nothing, it's parked. */
    val drivingStatus: Int? = null,
    val deadReckoning: CarDeadReckoning? = null,
    val passengerPresent: Boolean? = null,
    val doors: CarDoors? = null,
    val lights: CarLights? = null,
    /** One per tire. */
    val tirePressuresKpa: List<Float>? = null,
    /** m/s² */
    val accelerometer: CarVector? = null,
    /** rad/s */
    val gyroscope: CarVector? = null,
    val satellites: CarSatellites? = null,
    val tollCardPresent: Boolean? = null,
    val energyModel: CarEnergyModel? = null,
    /** What else came that has no place here, with its size in bytes (0: not known), for the log. */
    val unused: Map<CarSensor, Int> = emptyMap(),
)

fun interface CarReadingsListener {
    /** Called on the thread that reads from the car: post elsewhere for anything slow. */
    fun onReadings(readings: CarReadings)
}
