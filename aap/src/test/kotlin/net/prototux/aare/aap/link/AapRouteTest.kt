package net.prototux.aare.aap.link

import aap_protobuf.service.navigationstatus.message.NavigationDistanceOuterClass.NavigationDistance
import aap_protobuf.service.navigationstatus.message.NavigationLaneOuterClass.NavigationLane.LaneDirection.Shape
import aap_protobuf.service.navigationstatus.message.NavigationManeuverOuterClass.NavigationManeuver.NavigationType
import aap_protobuf.service.navigationstatus.message.NavigationNextTurnEventOuterClass.NavigationNextTurnEvent.NextTurnEnum
import aap_protobuf.service.navigationstatus.message.NavigationNextTurnEventOuterClass.NavigationNextTurnEvent.TurnSide
import net.prototux.aare.link.DistanceUnit
import net.prototux.aare.link.Guidance
import net.prototux.aare.link.LaneArrow
import net.prototux.aare.link.LaneShape
import net.prototux.aare.link.RouteDistance
import net.prototux.aare.link.RouteEstimate
import net.prototux.aare.link.RouteStep
import net.prototux.aare.link.Turn
import net.prototux.aare.link.TurnKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AapRouteTest {
    private fun to(kind: TurnKind?, exitNumber: Int = 0, exitAngle: Int = 0, road: String = "Main St") =
        Guidance(road, listOf(RouteStep(Turn(kind, exitNumber, exitAngle), road)))

    @Test
    fun turnsGoWithTheirOwnNumber() {
        for (kind in TurnKind.entries.filter { it.number <= 46 }) {
            assertEquals(kind.name, kind.toNavigationType()?.name)
            assertEquals(kind.number, kind.toNavigationType()?.number)
        }
    }

    @Test
    fun ferriesWithASideGoAsThePlainFerry() {
        assertEquals(NavigationType.FERRY_BOAT, TurnKind.FERRY_BOAT_LEFT.toNavigationType())
        assertEquals(NavigationType.FERRY_BOAT, TurnKind.FERRY_BOAT_RIGHT.toNavigationType())
        assertEquals(NavigationType.FERRY_TRAIN, TurnKind.FERRY_TRAIN_LEFT.toNavigationType())
        assertEquals(NavigationType.FERRY_TRAIN, TurnKind.FERRY_TRAIN_RIGHT.toNavigationType())
        assertEquals(TurnSide.RIGHT, to(TurnKind.FERRY_BOAT_RIGHT).toTurnEvent().turnSide)
    }

    @Test
    fun aTurnTheAppDoesNotKnowIsSentEmpty() {
        val step = to(null, exitNumber = 2).toNavigationState().getSteps(0)
        assertTrue(step.hasManeuver())
        assertFalse(step.maneuver.hasType() || step.maneuver.hasRoundaboutExitNumber())
        assertEquals(NextTurnEnum.UNKNOWN, to(null).toTurnEvent().event)
    }

    @Test
    fun olderCarsGetTheCoarserTurnAndItsSide() {
        fun sent(kind: TurnKind) = to(kind).toTurnEvent().let { it.event to it.turnSide }
        assertEquals(NextTurnEnum.ROUNDABOUT_ENTER to TurnSide.LEFT, sent(TurnKind.ROUNDABOUT_ENTER_CW)) // driven on the left
        assertEquals(NextTurnEnum.ROUNDABOUT_EXIT to TurnSide.RIGHT, sent(TurnKind.ROUNDABOUT_EXIT_CCW))
        assertEquals(NextTurnEnum.ROUNDABOUT_ENTER_AND_EXIT to TurnSide.RIGHT, sent(TurnKind.ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE))
        assertEquals(NextTurnEnum.SLIGHT_TURN to TurnSide.LEFT, sent(TurnKind.KEEP_LEFT))
        assertEquals(NextTurnEnum.TURN to TurnSide.LEFT, sent(TurnKind.TURN_NORMAL_LEFT))
        assertEquals(NextTurnEnum.OFF_RAMP to TurnSide.RIGHT, sent(TurnKind.OFF_RAMP_NORMAL_RIGHT))
        assertEquals(NextTurnEnum.MERGE to TurnSide.UNSPECIFIED, sent(TurnKind.MERGE_SIDE_UNSPECIFIED))
        assertEquals(NextTurnEnum.STRAIGHT to TurnSide.UNSPECIFIED, sent(TurnKind.STRAIGHT))
        assertEquals(NextTurnEnum.DESTINATION to TurnSide.LEFT, sent(TurnKind.DESTINATION_LEFT))
        assertEquals(NextTurnEnum.UNKNOWN to TurnSide.UNSPECIFIED, sent(TurnKind.UNKNOWN))
    }

    @Test
    fun olderCarsAreNotToldWhatIsNotKnown() {
        val none = Guidance("", listOf(RouteStep(cue = "On"))).toTurnEvent()
        assertTrue(none.hasRoad())
        assertFalse(none.hasEvent() || none.hasTurnSide() || none.hasTurnNumber() || none.hasTurnAngle() || none.hasImage())
        assertNull(Guidance("", emptyList()).toDistanceEvent())
        assertNull(Guidance("", emptyList(), toTurn = RouteEstimate(null, 5)).toDistanceEvent())
        val roundabout = to(TurnKind.ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE, 2, 135).toTurnEvent()
        assertEquals(2 to 135, roundabout.turnNumber to roundabout.turnAngle)
    }

    @Test
    fun lanesKeepShapeAndRecommendation() {
        assertEquals(Shape.entries.map { it.name }, LaneShape.entries.map { it.name })
        val lanes = listOf(listOf(LaneArrow(LaneShape.NORMAL_LEFT, true), LaneArrow(LaneShape.STRAIGHT, false)), listOf(LaneArrow(LaneShape.U_TURN_RIGHT, false)))
        val sent = Guidance("", listOf(RouteStep(lanes = lanes))).toNavigationState().getSteps(0).lanesList.map { lane -> lane.laneDirectionsList.map { it.shape to it.isHighlighted } }
        assertEquals(listOf(listOf(Shape.NORMAL_LEFT to true, Shape.STRAIGHT to false), listOf(Shape.U_TURN_RIGHT to false)), sent)
    }

    @Test
    fun distancesAndTimes() {
        val g = Guidance("", emptyList(),
            toTurn = RouteEstimate(RouteDistance(1_540, 1.54, "1.5", DistanceUnit.KILOMETERS, tenths = true), seconds = null),
            toDestinations = listOf(RouteEstimate(RouteDistance(3_218, 2.0, "2", DistanceUnit.MILES), seconds = null)))
        val position = g.toCurrentPosition()
        assertEquals(NavigationDistance.DistanceUnits.KILOMETERS_P1, position.stepDistance.distance.displayUnits)
        assertFalse("an unknown time is left out", position.stepDistance.hasTimeToStepSeconds())
        assertEquals(NavigationDistance.DistanceUnits.MILES, position.getDestinationDistances(0).distance.displayUnits)
        assertEquals(-1L to "", position.getDestinationDistances(0).let { it.timeToArrivalSeconds to it.estimatedTimeAtArrival })
        val event = g.toDistanceEvent()!!
        assertEquals(listOf(1_540, 1_540, 0), listOf(event.distanceMeters, event.displayDistanceE3, event.timeToTurnSeconds))
        // At the turn the time is 0, which must be sent: the cluster keeps the last one otherwise.
        assertTrue(Guidance("", emptyList(), toTurn = RouteEstimate(null, 0)).toCurrentPosition().stepDistance.hasTimeToStepSeconds())
    }
}
