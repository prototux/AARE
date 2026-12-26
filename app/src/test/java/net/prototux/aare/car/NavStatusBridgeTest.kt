package net.prototux.aare.car

import aap_protobuf.service.navigationstatus.message.NavigationLaneOuterClass.NavigationLane.LaneDirection.Shape
import aap_protobuf.service.navigationstatus.message.NavigationManeuverOuterClass.NavigationManeuver.NavigationType
import aap_protobuf.service.navigationstatus.message.NavigationNextTurnEventOuterClass.NavigationNextTurnEvent.NextTurnEnum
import aap_protobuf.service.navigationstatus.message.NavigationNextTurnEventOuterClass.NavigationNextTurnEvent.TurnSide
import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.navigationstatus.NavigationStatusServiceOuterClass.NavigationStatusService
import aap_protobuf.service.navigationstatus.message.NavigationCurrentPositionOuterClass.NavigationCurrentPosition
import aap_protobuf.service.navigationstatus.message.NavigationDistanceOuterClass.NavigationDistance
import aap_protobuf.service.navigationstatus.message.NavigationNextTurnDistanceEventOuterClass.NavigationNextTurnDistanceEvent
import aap_protobuf.service.navigationstatus.message.NavigationNextTurnEventOuterClass.NavigationNextTurnEvent
import aap_protobuf.service.navigationstatus.message.NavigationManeuverOuterClass.NavigationManeuver
import aap_protobuf.service.navigationstatus.message.NavigationStateOuterClass.NavigationState
import aap_protobuf.service.navigationstatus.message.NavigationStatusOuterClass.NavigationStatus
import androidx.car.app.navigation.model.Lane
import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Maneuver
import net.prototux.aare.aap.channels.NavigationStatusChannel
import net.prototux.aare.notify.PhoneGuidance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavStatusBridgeTest {

    @Test
    fun maneuverTypesPassThroughUnchanged() {
        // 0..29 and 32..46 are sent as they are.
        for (type in (0..29) + (32..46)) assertEquals(type, NavStatusBridge.protocolType(type)?.number)
        assertEquals(NavigationType.ROUNDABOUT_ENTER_CW, NavStatusBridge.protocolType(Maneuver.TYPE_ROUNDABOUT_ENTER_CW))
        assertEquals(NavigationType.ROUNDABOUT_EXIT_CCW, NavStatusBridge.protocolType(Maneuver.TYPE_ROUNDABOUT_EXIT_CCW))
    }

    @Test
    fun ferriesWithASideGoAsThePlainFerry() {
        assertEquals(NavigationType.FERRY_BOAT, NavStatusBridge.protocolType(Maneuver.TYPE_FERRY_BOAT_LEFT))
        assertEquals(NavigationType.FERRY_BOAT, NavStatusBridge.protocolType(Maneuver.TYPE_FERRY_BOAT_RIGHT))
        assertEquals(NavigationType.FERRY_TRAIN, NavStatusBridge.protocolType(Maneuver.TYPE_FERRY_TRAIN_LEFT))
        assertEquals(NavigationType.FERRY_TRAIN, NavStatusBridge.protocolType(Maneuver.TYPE_FERRY_TRAIN_RIGHT))
    }

    @Test
    fun numbersTheProtocolLacksHaveNoType() {
        assertNull(NavStatusBridge.protocolType(30))
        assertNull(NavStatusBridge.protocolType(31))
        assertNull(NavStatusBridge.protocolType(51))
        assertNull(NavStatusBridge.protocolType(-1))
    }

    @Test
    fun roundaboutEnterAndExitKeepTheirLegacyEvent() {
        assertEquals(NextTurnEnum.ROUNDABOUT_ENTER, NavStatusBridge.legacyEvent(Maneuver.TYPE_ROUNDABOUT_ENTER_CW))
        assertEquals(NextTurnEnum.ROUNDABOUT_ENTER, NavStatusBridge.legacyEvent(Maneuver.TYPE_ROUNDABOUT_ENTER_CCW))
        assertEquals(NextTurnEnum.ROUNDABOUT_EXIT, NavStatusBridge.legacyEvent(Maneuver.TYPE_ROUNDABOUT_EXIT_CW))
        assertEquals(NextTurnEnum.ROUNDABOUT_EXIT, NavStatusBridge.legacyEvent(Maneuver.TYPE_ROUNDABOUT_EXIT_CCW))
        assertEquals(NextTurnEnum.ROUNDABOUT_ENTER_AND_EXIT, NavStatusBridge.legacyEvent(Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE))
        assertEquals(NextTurnEnum.FERRY_BOAT, NavStatusBridge.legacyEvent(Maneuver.TYPE_FERRY_BOAT_RIGHT))
        assertEquals(NextTurnEnum.FERRY_TRAIN, NavStatusBridge.legacyEvent(Maneuver.TYPE_FERRY_TRAIN_LEFT))
        assertEquals(NextTurnEnum.DESTINATION, NavStatusBridge.legacyEvent(Maneuver.TYPE_DESTINATION_LEFT))
        assertEquals(NextTurnEnum.UNKNOWN, NavStatusBridge.legacyEvent(Maneuver.TYPE_UNKNOWN))
    }

    @Test
    fun sides() {
        assertEquals(TurnSide.LEFT, NavStatusBridge.sideOf(Maneuver.TYPE_TURN_NORMAL_LEFT))
        assertEquals(TurnSide.RIGHT, NavStatusBridge.sideOf(Maneuver.TYPE_OFF_RAMP_NORMAL_RIGHT))
        // Clockwise roundabouts are driven on the left.
        assertEquals(TurnSide.LEFT, NavStatusBridge.sideOf(Maneuver.TYPE_ROUNDABOUT_EXIT_CW))
        assertEquals(TurnSide.RIGHT, NavStatusBridge.sideOf(Maneuver.TYPE_ROUNDABOUT_ENTER_CCW))
        assertEquals(TurnSide.RIGHT, NavStatusBridge.sideOf(Maneuver.TYPE_FERRY_BOAT_RIGHT))
        assertEquals(TurnSide.UNSPECIFIED, NavStatusBridge.sideOf(Maneuver.TYPE_MERGE_SIDE_UNSPECIFIED))
        assertEquals(TurnSide.UNSPECIFIED, NavStatusBridge.sideOf(Maneuver.TYPE_STRAIGHT))
    }

    @Test
    fun keepingToASideIsASlightTurnToThatSide() {
        assertEquals(NextTurnEnum.SLIGHT_TURN, NavStatusBridge.legacyEvent(Maneuver.TYPE_KEEP_LEFT))
        assertEquals(TurnSide.LEFT, NavStatusBridge.sideOf(Maneuver.TYPE_KEEP_LEFT))
        assertEquals(NextTurnEnum.SLIGHT_TURN, NavStatusBridge.legacyEvent(Maneuver.TYPE_KEEP_RIGHT))
        assertEquals(TurnSide.RIGHT, NavStatusBridge.sideOf(Maneuver.TYPE_KEEP_RIGHT))
    }

    @Test
    fun legacyTurnLeavesOutWhatIsNotKnown() {
        val none = NavStatusBridge.legacyTurn("", null, 0, -1).build()
        assertTrue(none.hasRoad())
        assertEquals("", none.road)
        assertFalse(none.hasEvent() || none.hasTurnSide() || none.hasTurnNumber() || none.hasTurnAngle())

        val turn = NavStatusBridge.legacyTurn("Main St", Maneuver.TYPE_TURN_NORMAL_LEFT, 0, 0).build()
        assertEquals(NextTurnEnum.TURN, turn.event)
        assertEquals(TurnSide.LEFT, turn.turnSide)
        assertFalse(turn.hasTurnNumber() || turn.hasTurnAngle())

        val roundabout = NavStatusBridge.legacyTurn("Main St", Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE, 2, 135).build()
        assertEquals(TurnSide.RIGHT, roundabout.turnSide)
        assertEquals(2, roundabout.turnNumber)
        assertEquals(135, roundabout.turnAngle)
    }

    @Test
    fun lanesKeepShapeAndRecommendation() {
        val lane = Lane.Builder()
            .addDirection(LaneDirection.create(LaneDirection.SHAPE_NORMAL_LEFT, true))
            .addDirection(LaneDirection.create(LaneDirection.SHAPE_STRAIGHT, false))
            .addDirection(LaneDirection.create(LaneDirection.SHAPE_U_TURN_RIGHT, false))
            .build()
        val sent = NavStatusBridge.laneOf(lane).laneDirectionsList
        assertEquals(listOf(Shape.NORMAL_LEFT, Shape.STRAIGHT, Shape.U_TURN_RIGHT), sent.map { it.shape })
        assertTrue(sent[0].isHighlighted)
        assertFalse(sent[1].isHighlighted)
    }

    /** The car's side: what it would show now. */
    private class Car : NavigationStatusChannel(Service.newBuilder().setId(8).setNavigationStatusService(
        NavigationStatusService.newBuilder().setMinimumIntervalMs(500).setType(NavigationStatusService.InstrumentClusterType.ENUM)).build()) {
        val statuses = ArrayList<NavigationStatus.NavigationStatusEnum>()
        var state: NavigationState? = null
        var position: NavigationCurrentPosition? = null

        override fun status(s: NavigationStatus.NavigationStatusEnum) { statuses += s }
        override fun update(
            state: NavigationState?, position: NavigationCurrentPosition?,
            turn: NavigationNextTurnEvent?, distance: NavigationNextTurnDistanceEvent?, force: Boolean,
        ) { this.state = state; this.position = position }
    }

    private val car = Car()
    private val bridge = NavStatusBridge(car, { _, _, _ -> null }, { _, _, _ -> null }, { _, _, _, _ -> null })
    private val charger = NavStatusBridge.ChargingStop("Fast charger", "Warming up the battery", 60_000, 350_000,
        NavigationDistance.newBuilder().setMeters(20_000).setDisplayValue("20").setDisplayUnits(NavigationDistance.DistanceUnits.KILOMETERS).build(),
        900, "12:30")
    private val turnLeft = PhoneGuidance("key", "com.waze", "Waze", primary = "300 m", secondary = "Turn left", detail = "", arrow = null,
        distance = PhoneGuidance.Distance(300, "300", PhoneGuidance.DistanceUnit.METERS), instruction = "Turn left")

    @Test
    fun aChargingStopGoesAloneWhenNothingGuides() {
        bridge.chargingStop(charger)
        bridge.chargingStop(charger)
        assertEquals(listOf(NavigationStatus.NavigationStatusEnum.ACTIVE), car.statuses)
        val stop = car.state!!.destinationsList.single()
        assertEquals("Fast charger", stop.address)
        assertEquals(350_000, stop.chargingStationDetails.maxRatedPowerWatts)
        assertEquals(60_000, stop.chargingStationDetails.minDepartureEnergyWh)
        assertEquals(900, car.position!!.destinationDistancesList.single().timeToArrivalSeconds)
        // Field by field what Google Maps sent for a fast charger as the destination (docs/decisions.md).
        val step = car.state!!.stepsList.single()
        assertEquals("Warming up the battery", step.cue.getAlternateText(0))
        assertEquals("Warming up the battery", step.road.name)
        assertEquals(NavigationManeuver.NavigationType.DEPART, step.maneuver.type)
        assertEquals(-1, stop.chargingStationDetails.estimatedChargingTimeSeconds)
        assertEquals("0", car.position!!.stepDistance.distance.displayValue)
        assertEquals(20_000, car.position!!.destinationDistancesList.single().distance.meters)

        bridge.chargingStop(null)
        assertEquals(NavigationStatus.NavigationStatusEnum.INACTIVE, car.statuses.last())
    }

    @Test
    fun aChargingStopLeavesTheGuidanceItsTurns() {
        bridge.updatePhone(turnLeft)
        assertTrue(car.state!!.destinationsList.isEmpty())
        bridge.chargingStop(charger)
        assertEquals("Turn left", car.state!!.stepsList.single().cue.getAlternateText(0))
        assertEquals(300, car.position!!.stepDistance.distance.meters)
        assertEquals("Fast charger", car.state!!.destinationsList.single().address)

        // The route ends: the stop stays, and the turn doesn't.
        bridge.updatePhone(null)
        assertEquals("Warming up the battery", car.state!!.stepsList.single().cue.getAlternateText(0))
        bridge.updatePhone(turnLeft)
        bridge.chargingStop(null)
        assertEquals("Turn left", car.state!!.stepsList.single().cue.getAlternateText(0))
        assertTrue(car.state!!.destinationsList.isEmpty())
        assertEquals(listOf(NavigationStatus.NavigationStatusEnum.ACTIVE), car.statuses)
    }

    @Test
    fun takingBackAStopThatNeverWasSaysNothing() {
        bridge.chargingStop(null)
        assertTrue(car.statuses.isEmpty())
        assertNull(car.state)
    }
}
