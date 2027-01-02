package net.prototux.aare.car

import androidx.car.app.model.Distance
import androidx.car.app.navigation.model.Lane
import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.Trip
import net.prototux.aare.link.CarRouteDisplay
import net.prototux.aare.link.DistanceUnit
import net.prototux.aare.link.Guidance
import net.prototux.aare.link.LaneArrow
import net.prototux.aare.link.LaneShape
import net.prototux.aare.link.RouteDistance
import net.prototux.aare.link.RouteState
import net.prototux.aare.link.TurnKind
import net.prototux.aare.link.TurnPicture
import net.prototux.aare.notify.PhoneGuidance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavStatusBridgeTest {
    private class Display(override val picture: TurnPicture? = null) : CarRouteDisplay {
        val states = mutableListOf<RouteState>()
        val shown = mutableListOf<Guidance>()
        override fun state(state: RouteState) { states += state }
        override fun show(guidance: Guidance) { shown += guidance }
    }
    private fun bridge(display: Display) = NavStatusBridge(display, { _, _, _ -> null }, { _, _, _ -> null }, { type, w, h, _ -> byteArrayOf(type.toByte(), w.toByte(), h.toByte()) })
    private fun trip(vararg cues: String) = Trip.Builder().apply {
        cues.forEach { addStep(Step.Builder(it).build(), androidx.car.app.navigation.model.TravelEstimate.Builder(
            Distance.create(300.0, Distance.UNIT_METERS), androidx.car.app.model.DateTimeWithZone.create(0, 0, "UTC")).build()) }
    }.build()
    private val loading = Trip.Builder().setLoading(true).build()
    private fun phone(words: String) = PhoneGuidance("key", "app", "App", primary = "1.5 km", secondary = words, detail = "", arrow = null,
        distance = PhoneGuidance.Distance(1500, "1.5", DistanceUnit.KILOMETERS), instruction = words)

    /** Every maneuver of the library is ours with the same number and name, so a new library version shows here. */
    @Test
    fun turnsAreTheLibrarys() {
        val library = Maneuver::class.java.fields.filter { it.name.startsWith("TYPE_") }.associate { it.name.removePrefix("TYPE_") to it.getInt(null) }
        assertEquals(library.entries.sortedBy { it.value }.map { it.key to it.value }, TurnKind.entries.map { it.name to it.number })
        assertNull(TurnKind.of(30))
        assertNull(TurnKind.of(51))
        assertNull(TurnKind.of(-1))
    }

    @Test
    fun laneShapesAreTheLibrarys() {
        val library = LaneDirection::class.java.fields.filter { it.name.startsWith("SHAPE_") }.sortedBy { it.getInt(null) }
        assertEquals(library.map { it.name.removePrefix("SHAPE_") }, LaneShape.entries.map { it.name })
        val lane = Lane.Builder()
            .addDirection(LaneDirection.create(LaneDirection.SHAPE_NORMAL_LEFT, true))
            .addDirection(LaneDirection.create(LaneDirection.SHAPE_U_TURN_RIGHT, false))
            .build()
        assertEquals(listOf(LaneArrow(LaneShape.NORMAL_LEFT, true), LaneArrow(LaneShape.U_TURN_RIGHT, false)), NavStatusBridge.laneOf(lane))
    }

    @Test
    fun distancesKeepTheirUnitAndDecimal() {
        assertEquals(RouteDistance(1609, 1.0, "1", DistanceUnit.MILES), NavStatusBridge.distanceOf(Distance.create(1.0, Distance.UNIT_MILES)))
        assertEquals(RouteDistance(1500, 1.5, "1.5", DistanceUnit.KILOMETERS, tenths = true), NavStatusBridge.distanceOf(PhoneGuidance.Distance(1500, "1.5", DistanceUnit.KILOMETERS)))
        assertEquals(RouteDistance(200, 200.0, "200", DistanceUnit.METERS), NavStatusBridge.distanceOf(PhoneGuidance.Distance(200, "200", DistanceUnit.METERS)))
    }

    @Test
    fun aRouteBeingWorkedOutAgainIsNotItsEnd() {
        val display = Display()
        val bridge = bridge(display)
        bridge.update(loading) // the first route: nothing to show yet
        assertEquals(emptyList<RouteState>(), display.states)
        bridge.update(trip("Left"))
        bridge.update(loading)
        bridge.update(loading)
        bridge.update(trip("Right"))
        bridge.update(null)
        assertEquals(listOf(RouteState.GUIDING, RouteState.REROUTING, RouteState.GUIDING, RouteState.ENDED), display.states)
        assertEquals(listOf("Left", "Right"), display.shown.map { it.steps.single().cue })
    }

    @Test
    fun aHostedAppsRouteWinsOverThePhones() {
        val display = Display()
        val bridge = bridge(display)
        bridge.updatePhone(phone("Main St"))
        bridge.update(trip("Left"))
        bridge.updatePhone(phone("Elm St"))
        bridge.update(null)
        assertEquals(listOf("Main St", "Left", "Elm St"), display.shown.map { it.steps.single().cue })
        bridge.updatePhone(null)
        assertEquals(listOf(RouteState.GUIDING, RouteState.ENDED), display.states)
    }

    @Test
    fun aPictureOnlyForACarThatWantsOne() {
        val without = Display()
        bridge(without).updatePhone(phone("Main St"))
        assertNull(without.shown.single().picture)
        val with = Display(TurnPicture(64, 32, 16))
        bridge(with).updatePhone(phone("Main St"))
        assertEquals(listOf<Byte>(0, 64, 32), with.shown.single().picture!!.toList())
    }
}
