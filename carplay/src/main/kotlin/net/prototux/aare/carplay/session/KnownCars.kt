package net.prototux.aare.carplay.session

/** Who begins the accessory link once more inside the session, see [AccessoryInside]. */
enum class AccessoryStart {
    /** The car, if it wants to. */
    CAR,
    /** The phone, as soon as the screen is set up: the car leaves after 10 s without the link. */
    PHONE,
    /** The phone, if the car hasn't by 2 s later. */
    PHONE_LATER,
    /** Only the car, and the phone says nothing of its own there: the car's receiver restarts over it. */
    CAR_ONLY,
}

/**
 * What the phone says it can do, to a receiver of this [version]. The car turns on what it can do too, and one that finds
 * nothing of its own in the list turns the phone's screen down. Another leaves when there is any list.
 */
internal fun featuresFor(version: String?): List<String> = if (version?.startsWith(NO_FEATURES) == true) emptyList() else listOf("viewAreas", "uiContext", CLUSTER_SCREEN)

private const val NO_FEATURES = "475."

/**
 * It stays black with H.264, and doesn't say that it wants something else: the screen of a motorcycle. It goes by its
 * [names], as a car's screen with the very same receiver shows H.264 and nobody knows whether it would show this.
 */
internal fun showsOnlyH265(receiver: String, vararg names: String): Boolean =
    receiver.startsWith(NO_FEATURES) && names.any { name -> MOTORCYCLES.any { name.contains(it, ignoreCase = true) } }

private val MOTORCYCLES = listOf("cfmoto", "motorcycle", "chuangrui")
/** On in both, the phone may draw on the instrument cluster too. */
internal const val CLUSTER_SCREEN = "altScreen"

/**
 * What the kinds of cars need that differ from most, by what they say about themselves. Only what
 * was seen in a real car belongs here. What AARE found out about one car itself is kept in the app.
 */
internal fun SessionHabits.of(car: CarInfo): SessionHabits {
    val who = "${car.manufacturer} ${car.model} ${car.name}".lowercase()
    fun isFrom(vararg makers: String) = makers.any { Regex("\\b$it").containsMatchIn(who) }
    return when {
        car.receiver.startsWith(NO_FEATURES) -> copy(accessory = AccessoryStart.CAR_ONLY, controlsAreOn = true)
        isFrom("audi") -> copy(accessory = AccessoryStart.PHONE)
        isFrom("volkswagen", "vw") -> copy(accessory = AccessoryStart.PHONE_LATER)
        isFrom("bmw", "mini\\b") && car.receiver.startsWith("280.") -> copy(beginsOnce = true)
        else -> this
    }
}
