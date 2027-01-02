package net.prototux.aare.ui.home

import net.prototux.aare.permissions.SetupChecklist
import net.prototux.aare.permissions.SetupChecklist.Item
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.HeadUnitKey

/** What the home screen's big card is about: one thing at a time, with one button. */
internal sealed interface HomeState {
    /** No car yet, and something to allow: [next] is the one asked now, number [step] of [steps]. */
    data class SetUp(val next: Item, val step: Int, val steps: Int) : HomeState

    /** AARE knows a car, and something it had or needs is missing. */
    data class Fix(val missing: Item) : HomeState

    /** Everything is allowed: waiting for one of [cars] cars (none: the first drive is still to come). */
    data class Ready(val cars: Int) : HomeState

    /** In a car; [noSound]: nothing may carry the phone's sound to it yet. */
    data class InCar(val noSound: Boolean) : HomeState
}

/** The state from the setup checklist's [rows] (empty once all is allowed) and the number of known [cars]. */
internal fun homeState(connected: Boolean, cars: Int, rows: List<SetupChecklist.Row>): HomeState {
    // The Shizuku row is a shortcut to the others, not a step of its own. The certificate step is for setting up:
    // someone who already has a car (an update from an older AARE too) is not sent back to it.
    val steps = rows.filter { it.item != Item.SHIZUKU_GRANT && (cars == 0 || it.item != Item.CERTIFICATE) }
    val missing = steps.firstOrNull { !it.done }?.item
    return when {
        connected -> HomeState.InCar(noSound = steps.any { it.item == Item.AUDIO && !it.done })
        missing == null -> HomeState.Ready(cars)
        cars == 0 -> HomeState.SetUp(missing, step = steps.count { it.done } + 1, steps = steps.size)
        else -> HomeState.Fix(missing)
    }
}

/** A car on the home screen: its name, and its screen as last seen ([key]), null if AARE never drew on it. */
internal data class HomeCar(val name: String, val key: HeadUnitKey?)

/**
 * The cars to show, the last one driven first. [lastSeen] is each car's last connection by name, [layouts] has the
 * screens. A car seen with several screen sizes counts once, with the newest. The same cars as in My cars, so that one
 * forgotten there is gone here too.
 */
internal fun homeCars(lastSeen: Map<String, Long>, layouts: DashLayoutStore): List<HomeCar> {
    val screens = layouts.knownHeadUnits().filter { it.headUnitName.isNotBlank() }.associateBy { it.headUnitName.trim() }
    val names = lastSeen.entries.groupBy({ it.key.trim() }, { it.value }).mapValues { it.value.max() }
    return names.keys.filter { it.isNotEmpty() }.sortedByDescending { names.getValue(it) }.map { HomeCar(it, screens[it]) }
}

/** The car's own name as it stands in [cars], or a new entry for one that isn't there yet. */
internal fun connectedCar(name: String, cars: List<HomeCar>): HomeCar =
    cars.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } ?: HomeCar(name.trim(), null)

/** How the phone is connected, from the transport's name. */
internal fun isCable(transport: String): Boolean = transport.startsWith("usb") || transport == "adb"
