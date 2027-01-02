package net.prototux.aare.car

import net.prototux.aare.link.CarLink
import net.prototux.aare.link.CarLinkListener

/** Opens the connection of a [CarSession], in one protocol: the only place a session's protocol shows. */
interface CarConnector {
    /** What the connection runs over, for the status line. */
    val name: String
    /** [rules] is asked once the [listener] knows which car this is. Nothing is sent before [CarLink.start]. */
    fun connect(listener: CarLinkListener, rules: () -> SessionRules): CarLink
}

/** What a session wants done its own way in this car. */
class SessionRules(val vehicle: VehicleOverride?, /** AARE's sound goes through the car. */ val soundThroughCar: Boolean)
