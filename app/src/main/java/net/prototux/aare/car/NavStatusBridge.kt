package net.prototux.aare.car

import android.graphics.Bitmap
import android.util.Log
import androidx.car.app.model.Distance
import androidx.car.app.navigation.model.Lane
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.navigation.model.Trip
import net.prototux.aare.link.CarRouteDisplay
import net.prototux.aare.link.DistanceUnit
import net.prototux.aare.link.Guidance
import net.prototux.aare.link.LaneArrow
import net.prototux.aare.link.LaneShape
import net.prototux.aare.link.RouteDistance
import net.prototux.aare.link.RouteEstimate
import net.prototux.aare.link.RouteState
import net.prototux.aare.link.RouteStep
import net.prototux.aare.link.Turn
import net.prototux.aare.link.TurnKind
import net.prototux.aare.notify.PhoneGuidance

/**
 * Sends the navigation app's trip to the head unit (instrument cluster, head-up display, the
 * car's own widgets), or a phone app's guidance when no hosted one guides.
 */
class NavStatusBridge(
    private val display: CarRouteDisplay,
    private val turnImage: (Maneuver, Int, Int) -> ByteArray?,
    /** A bitmap (the phone navigation app's turn arrow) as a PNG of the given size. */
    private val png: (Bitmap, Int, Int) -> ByteArray?,
    /** AARE's own arrow for a maneuver type, as a PNG of the given size and colour depth. */
    private val typeIcon: (type: Int, width: Int, height: Int, colourDepthBits: Int) -> ByteArray?,
) {
    private var active = false
    /** REROUTING was sent: the next guidance sends ACTIVE again. */
    private var rerouting = false
    /** A hosted navigation app is guiding: it wins over [phone] guidance. */
    private var hosted = false
    /** The hosted app has sent steps: only then is a loading trip a reroute, not the first route. */
    private var hostedSteps = false
    private var phone: PhoneGuidance? = null

    /**
     * Never throws: this runs on the main thread from the navigation app's callbacks, and a bad
     * message (a missing required field) must not take the whole app down.
     */
    fun update(trip: Trip?) {
        runCatching { send(trip) }.onFailure { Log.w(TAG, "navigation status not sent", it) }
    }

    private fun send(trip: Trip?) {
        if (trip != null && trip.isLoading) {
            // The app is working out a route, and a loading trip can't carry steps (the library
            // forbids it): still the hosted app's guidance, not its end, so the cluster keeps it
            // and the phone app's guidance doesn't take over meanwhile. Before its first route
            // there is nothing to reroute: wait for the steps.
            hosted = true
            if (!hostedSteps) return
            if (!active) {
                active = true
                display.state(RouteState.GUIDING)
            }
            if (!rerouting) {
                rerouting = true
                display.state(RouteState.REROUTING)
            }
            return
        }
        if (trip == null || trip.steps.isEmpty()) {
            hosted = false
            hostedSteps = false
            if (phone != null) { sendPhone(phone!!); return }
            if (active) {
                active = false
                rerouting = false
                display.state(RouteState.ENDED)
            }
            return
        }
        hosted = true
        hostedSteps = true
        activate()
        val step = trip.steps.first()
        val currentRoad = trip.currentRoad?.toString()
        display.show(Guidance(
            title = step.road?.toString() ?: currentRoad ?: "",
            steps = trip.steps.take(3).map(::stepOf),
            toTurn = trip.stepTravelEstimates.firstOrNull()?.let(::estimateOf),
            destinations = trip.destinations.map { listOfNotNull(it.name, it.address).joinToString(", ") },
            toDestinations = listOfNotNull(trip.destinationTravelEstimates.firstOrNull()?.let(::estimateOf)),
            currentRoad = currentRoad,
            picture = picture(step.maneuver?.type ?: Maneuver.TYPE_UNKNOWN) { w, h -> step.maneuver?.let { turnImage(it, w, h) } },
        ))
    }

    /**
     * Guidance from a navigation app running on the phone (Google Maps, Waze…), read from its
     * notification: only text, a distance and the app's arrow image, no maneuver type.
     */
    fun updatePhone(g: PhoneGuidance?) {
        phone = g
        if (hosted) return
        runCatching {
            if (g != null) sendPhone(g)
            else if (active) {
                active = false
                rerouting = false
                display.state(RouteState.ENDED)
            }
        }.onFailure { Log.w(TAG, "phone guidance not sent", it) }
    }

    /** ACTIVE when guidance starts, and again when it comes back after a reroute. */
    private fun activate() {
        if (active && !rerouting) return
        active = true
        rerouting = false
        display.state(RouteState.GUIDING)
    }

    private fun sendPhone(g: PhoneGuidance) {
        activate()
        display.show(Guidance(
            title = g.instruction,
            steps = listOf(RouteStep(cue = g.instruction)),
            // The notification gives no time to the turn.
            toTurn = g.distance?.let { RouteEstimate(distanceOf(it), seconds = null) },
            picture = picture(Maneuver.TYPE_UNKNOWN) { w, h -> g.arrow?.let { png(it, w, h) } },
        ))
    }

    /**
     * The turn's picture for a car that wants one: the app's [own], else AARE's arrow for the maneuver
     * type, drawn by default when the app gives none.
     */
    private fun picture(type: Int, own: (Int, Int) -> ByteArray?): ByteArray? {
        val size = display.picture ?: return null
        return own(size.width, size.height) ?: typeIcon(type, size.width, size.height, size.colourDepthBits)
    }

    companion object {
        private const val TAG = "AareNavStatus"

        internal fun stepOf(s: Step) = RouteStep(
            turn = s.maneuver?.let { Turn(TurnKind.of(it.type), it.roundaboutExitNumber, it.roundaboutExitAngle) },
            road = s.road?.toString(),
            cue = s.cue?.toString(),
            lanes = s.lanes.map(::laneOf),
        )

        /** The library's shapes are ours plus one (its SHAPE_UNKNOWN is 1). */
        internal fun laneOf(lane: Lane): List<LaneArrow> =
            lane.directions.map { LaneArrow(LaneShape.entries.getOrNull(it.shape - 1) ?: LaneShape.UNKNOWN, it.isRecommended) }

        internal fun estimateOf(e: TravelEstimate) = RouteEstimate(
            distance = e.remainingDistance?.let(::distanceOf),
            seconds = e.remainingTimeSeconds.takeIf { it >= 0 },
            arrivalAtMillis = e.arrivalTimeAtDestination?.timeSinceEpochMillis,
        )

        internal fun distanceOf(d: Distance) = RouteDistance(
            meters = metersOf(d).toInt(),
            value = d.displayDistance,
            text = formatDisplay(d),
            unit = when (d.displayUnit) {
                Distance.UNIT_METERS -> DistanceUnit.METERS
                Distance.UNIT_KILOMETERS, Distance.UNIT_KILOMETERS_P1 -> DistanceUnit.KILOMETERS
                Distance.UNIT_MILES, Distance.UNIT_MILES_P1 -> DistanceUnit.MILES
                Distance.UNIT_FEET -> DistanceUnit.FEET
                Distance.UNIT_YARDS -> DistanceUnit.YARDS
                else -> DistanceUnit.UNKNOWN
            },
            tenths = d.displayUnit == Distance.UNIT_KILOMETERS_P1 || d.displayUnit == Distance.UNIT_MILES_P1,
        )

        internal fun distanceOf(d: PhoneGuidance.Distance) =
            RouteDistance(d.meters, d.display.toDoubleOrNull() ?: 0.0, d.display, d.unit, tenths = '.' in d.display)

        fun metersOf(d: Distance): Double = d.displayDistance * when (d.displayUnit) {
            Distance.UNIT_KILOMETERS, Distance.UNIT_KILOMETERS_P1 -> 1000.0
            Distance.UNIT_MILES, Distance.UNIT_MILES_P1 -> 1609.344
            Distance.UNIT_FEET -> 0.3048
            Distance.UNIT_YARDS -> 0.9144
            else -> 1.0
        }

        fun formatDisplay(d: Distance): String = when (d.displayUnit) {
            Distance.UNIT_KILOMETERS_P1, Distance.UNIT_MILES_P1 -> "%.1f".format(d.displayDistance)
            else -> d.displayDistance.toLong().toString()
        }
    }
}
