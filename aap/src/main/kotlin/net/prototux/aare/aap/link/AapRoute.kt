package net.prototux.aare.aap.link

import aap_protobuf.service.navigationstatus.message.NavigationCueOuterClass.NavigationCue
import aap_protobuf.service.navigationstatus.message.NavigationCurrentPositionOuterClass.NavigationCurrentPosition
import aap_protobuf.service.navigationstatus.message.NavigationDestinationDistanceOuterClass.NavigationDestinationDistance
import aap_protobuf.service.navigationstatus.message.NavigationDestinationOuterClass.NavigationDestination
import aap_protobuf.service.navigationstatus.message.NavigationDistanceOuterClass.NavigationDistance
import aap_protobuf.service.navigationstatus.message.NavigationLaneOuterClass.NavigationLane
import aap_protobuf.service.navigationstatus.message.NavigationManeuverOuterClass.NavigationManeuver
import aap_protobuf.service.navigationstatus.message.NavigationNextTurnDistanceEventOuterClass.NavigationNextTurnDistanceEvent
import aap_protobuf.service.navigationstatus.message.NavigationNextTurnEventOuterClass.NavigationNextTurnEvent
import aap_protobuf.service.navigationstatus.message.NavigationRoadOuterClass.NavigationRoad
import aap_protobuf.service.navigationstatus.message.NavigationStateOuterClass.NavigationState
import aap_protobuf.service.navigationstatus.message.NavigationStatusOuterClass.NavigationStatus.NavigationStatusEnum
import aap_protobuf.service.navigationstatus.message.NavigationStepDistanceOuterClass.NavigationStepDistance
import aap_protobuf.service.navigationstatus.message.NavigationStepOuterClass.NavigationStep
import com.google.protobuf.ByteString
import net.prototux.aare.aap.channels.NavigationStatusChannel
import net.prototux.aare.link.CarRouteDisplay
import net.prototux.aare.link.DistanceUnit
import net.prototux.aare.link.Guidance
import net.prototux.aare.link.LaneArrow
import net.prototux.aare.link.RouteDistance
import net.prototux.aare.link.RouteState
import net.prototux.aare.link.RouteStep
import net.prototux.aare.link.Turn
import net.prototux.aare.link.TurnKind
import net.prototux.aare.link.TurnPicture
import net.prototux.aare.link.TurnSide
import java.text.DateFormat
import java.util.Date

/** The route on a navigation status [channel], which picks the messages this head unit reads. */
class AapRouteDisplay(private val channel: NavigationStatusChannel) : CarRouteDisplay {
    override val picture: TurnPicture? = if (!channel.wantsImages) null else channel.imageOptions.let { o ->
        TurnPicture(o.width.takeIf { it > 0 } ?: 64, o.height.takeIf { it > 0 } ?: 64, o.colourDepthBits)
    }

    override fun state(state: RouteState) = channel.status(state.toStatus())

    override fun show(guidance: Guidance) =
        channel.update(guidance.toNavigationState(), guidance.toCurrentPosition(), guidance.toTurnEvent(), guidance.toDistanceEvent())
}

internal fun RouteState.toStatus(): NavigationStatusEnum = when (this) {
    RouteState.GUIDING -> NavigationStatusEnum.ACTIVE
    RouteState.REROUTING -> NavigationStatusEnum.REROUTING
    RouteState.ENDED -> NavigationStatusEnum.INACTIVE
}

internal fun Guidance.toNavigationState(): NavigationState = NavigationState.newBuilder().also { state ->
    steps.forEach { state.addSteps(it.toNavigationStep()) }
    destinations.forEach { state.addDestinations(NavigationDestination.newBuilder().setAddress(it)) }
}.build()

private fun RouteStep.toNavigationStep(): NavigationStep = NavigationStep.newBuilder().also { step ->
    turn?.let { step.setManeuver(it.toManeuver()) }
    road?.let { step.setRoad(NavigationRoad.newBuilder().setName(it)) }
    lanes.forEach { step.addLanes(it.toNavigationLane()) }
    cue?.let { step.setCue(NavigationCue.newBuilder().addAlternateText(it)) }
}.build()

/** A kind of turn the protocol doesn't have leaves the maneuver empty. */
internal fun Turn.toManeuver(): NavigationManeuver {
    val type = kind?.toNavigationType() ?: return NavigationManeuver.getDefaultInstance()
    return NavigationManeuver.newBuilder().setType(type).also { m ->
        if (exitNumber > 0) m.setRoundaboutExitNumber(exitNumber)
        if (exitAngle > 0) m.setRoundaboutExitAngle(exitAngle)
    }.build()
}

/**
 * The same numbers, but ferries with a side (47..50) go as the plain ferry (37, 38), as AARE always sent
 * them: head units that work with that today keep showing a ferry.
 */
internal fun TurnKind.toNavigationType(): NavigationManeuver.NavigationType? = when (this) {
    TurnKind.FERRY_BOAT_LEFT, TurnKind.FERRY_BOAT_RIGHT -> NavigationManeuver.NavigationType.FERRY_BOAT
    TurnKind.FERRY_TRAIN_LEFT, TurnKind.FERRY_TRAIN_RIGHT -> NavigationManeuver.NavigationType.FERRY_TRAIN
    else -> NavigationManeuver.NavigationType.forNumber(number)
}

/** [net.prototux.aare.link.LaneShape] is in the order of the protocol's numbers. */
internal fun List<LaneArrow>.toNavigationLane(): NavigationLane = NavigationLane.newBuilder().also { lane ->
    forEach {
        lane.addLaneDirections(NavigationLane.LaneDirection.newBuilder()
            .setShape(NavigationLane.LaneDirection.Shape.forNumber(it.shape.ordinal) ?: NavigationLane.LaneDirection.Shape.UNKNOWN)
            .setIsHighlighted(it.recommended))
    }
}.build()

internal fun Guidance.toCurrentPosition(): NavigationCurrentPosition = NavigationCurrentPosition.newBuilder().also { position ->
    toTurn?.let { e ->
        position.setStepDistance(NavigationStepDistance.newBuilder().apply {
            e.distance?.let { setDistance(it.toNavigationDistance()) }
            // An unknown time is left out; 0 is sent, or the cluster keeps the last time it got.
            e.seconds?.let { setTimeToStepSeconds(it) }
        })
    }
    toDestinations.forEach { e ->
        position.addDestinationDistances(NavigationDestinationDistance.newBuilder()
            .apply { e.distance?.let { setDistance(it.toNavigationDistance()) } }
            .setTimeToArrivalSeconds(e.seconds ?: -1)
            .setEstimatedTimeAtArrival(e.arrivalAtMillis?.let { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)) } ?: ""))
    }
    currentRoad?.let { position.setCurrentRoad(NavigationRoad.newBuilder().setName(it)) }
}.build()

private fun RouteDistance.toNavigationDistance(): NavigationDistance = NavigationDistance.newBuilder()
    .setMeters(meters)
    .setDisplayValue(text)
    .setDisplayUnits(NavigationDistance.DistanceUnits.forNumber(unitNumber()) ?: NavigationDistance.DistanceUnits.UNKNOWN_DISTANCE_UNIT)
    .build()

/** The protocol's distance unit number (the same in both distance messages). */
private fun RouteDistance.unitNumber(): Int = when (unit) {
    DistanceUnit.UNKNOWN -> 0
    DistanceUnit.METERS -> 1
    DistanceUnit.KILOMETERS -> if (tenths) 3 else 2
    DistanceUnit.MILES -> if (tenths) 5 else 4
    DistanceUnit.FEET -> 6
    DistanceUnit.YARDS -> 7
}

// ------------------------------------------------------------------ the older events, below protocol 1.6

/**
 * Always the road ("" if unknown); the kind of turn and its side only with a turn; the exit number and
 * angle only when there is one.
 */
internal fun Guidance.toTurnEvent(): NavigationNextTurnEvent = NavigationNextTurnEvent.newBuilder().setRoad(title).also { event ->
    steps.firstOrNull()?.turn?.let { turn ->
        event.setEvent(turn.kind.toNextTurn()).setTurnSide(when (turn.kind?.side) {
            TurnSide.LEFT -> NavigationNextTurnEvent.TurnSide.LEFT
            TurnSide.RIGHT -> NavigationNextTurnEvent.TurnSide.RIGHT
            null -> NavigationNextTurnEvent.TurnSide.UNSPECIFIED
        })
        if (turn.exitNumber > 0) event.setTurnNumber(turn.exitNumber)
        if (turn.exitAngle > 0) event.setTurnAngle(turn.exitAngle)
    }
    picture?.let { event.setImage(ByteString.copyFrom(it)) }
}.build()

/** Null without a distance, which the message can't go without. */
internal fun Guidance.toDistanceEvent(): NavigationNextTurnDistanceEvent? {
    val distance = toTurn?.distance ?: return null
    return NavigationNextTurnDistanceEvent.newBuilder()
        .setDistanceMeters(distance.meters)
        .setTimeToTurnSeconds((toTurn?.seconds ?: 0).toInt().coerceAtLeast(0))
        .setDisplayDistanceE3((distance.value * 1000).toInt())
        .setDisplayDistanceUnit(NavigationNextTurnDistanceEvent.DistanceUnits.forNumber(distance.unitNumber())
            ?: NavigationNextTurnDistanceEvent.DistanceUnits.UNKNOWN_DISTANCE_UNIT)
        .build()
}

/** The coarser kind of turn (the side goes apart). */
internal fun TurnKind?.toNextTurn(): NavigationNextTurnEvent.NextTurnEnum = when (this) {
    TurnKind.DEPART -> NavigationNextTurnEvent.NextTurnEnum.DEPART
    TurnKind.NAME_CHANGE -> NavigationNextTurnEvent.NextTurnEnum.NAME_CHANGE
    TurnKind.KEEP_LEFT, TurnKind.KEEP_RIGHT, TurnKind.TURN_SLIGHT_LEFT, TurnKind.TURN_SLIGHT_RIGHT,
    -> NavigationNextTurnEvent.NextTurnEnum.SLIGHT_TURN
    TurnKind.TURN_NORMAL_LEFT, TurnKind.TURN_NORMAL_RIGHT -> NavigationNextTurnEvent.NextTurnEnum.TURN
    TurnKind.TURN_SHARP_LEFT, TurnKind.TURN_SHARP_RIGHT -> NavigationNextTurnEvent.NextTurnEnum.SHARP_TURN
    TurnKind.U_TURN_LEFT, TurnKind.U_TURN_RIGHT -> NavigationNextTurnEvent.NextTurnEnum.U_TURN
    TurnKind.ON_RAMP_SLIGHT_LEFT, TurnKind.ON_RAMP_SLIGHT_RIGHT, TurnKind.ON_RAMP_NORMAL_LEFT, TurnKind.ON_RAMP_NORMAL_RIGHT,
    TurnKind.ON_RAMP_SHARP_LEFT, TurnKind.ON_RAMP_SHARP_RIGHT, TurnKind.ON_RAMP_U_TURN_LEFT, TurnKind.ON_RAMP_U_TURN_RIGHT,
    -> NavigationNextTurnEvent.NextTurnEnum.ON_RAMP
    TurnKind.OFF_RAMP_SLIGHT_LEFT, TurnKind.OFF_RAMP_SLIGHT_RIGHT, TurnKind.OFF_RAMP_NORMAL_LEFT, TurnKind.OFF_RAMP_NORMAL_RIGHT,
    -> NavigationNextTurnEvent.NextTurnEnum.OFF_RAMP
    TurnKind.FORK_LEFT, TurnKind.FORK_RIGHT -> NavigationNextTurnEvent.NextTurnEnum.FORK
    TurnKind.MERGE_LEFT, TurnKind.MERGE_RIGHT, TurnKind.MERGE_SIDE_UNSPECIFIED -> NavigationNextTurnEvent.NextTurnEnum.MERGE
    TurnKind.ROUNDABOUT_ENTER_CW, TurnKind.ROUNDABOUT_ENTER_CCW -> NavigationNextTurnEvent.NextTurnEnum.ROUNDABOUT_ENTER
    TurnKind.ROUNDABOUT_EXIT_CW, TurnKind.ROUNDABOUT_EXIT_CCW -> NavigationNextTurnEvent.NextTurnEnum.ROUNDABOUT_EXIT
    TurnKind.ROUNDABOUT_ENTER_AND_EXIT_CW, TurnKind.ROUNDABOUT_ENTER_AND_EXIT_CW_WITH_ANGLE,
    TurnKind.ROUNDABOUT_ENTER_AND_EXIT_CCW, TurnKind.ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE,
    -> NavigationNextTurnEvent.NextTurnEnum.ROUNDABOUT_ENTER_AND_EXIT
    TurnKind.STRAIGHT -> NavigationNextTurnEvent.NextTurnEnum.STRAIGHT
    TurnKind.FERRY_BOAT, TurnKind.FERRY_BOAT_LEFT, TurnKind.FERRY_BOAT_RIGHT -> NavigationNextTurnEvent.NextTurnEnum.FERRY_BOAT
    TurnKind.FERRY_TRAIN, TurnKind.FERRY_TRAIN_LEFT, TurnKind.FERRY_TRAIN_RIGHT -> NavigationNextTurnEvent.NextTurnEnum.FERRY_TRAIN
    TurnKind.DESTINATION, TurnKind.DESTINATION_STRAIGHT, TurnKind.DESTINATION_LEFT, TurnKind.DESTINATION_RIGHT,
    -> NavigationNextTurnEvent.NextTurnEnum.DESTINATION
    TurnKind.UNKNOWN, null -> NavigationNextTurnEvent.NextTurnEnum.UNKNOWN
}
