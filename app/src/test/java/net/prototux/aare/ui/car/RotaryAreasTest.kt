package net.prototux.aare.ui.car

import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where a knob tilt goes from one area: [rankAreas] on a rail, two cards and floating strips. */
class RotaryAreasTest {
    // A 1280 x 480 screen: the rail on the left, two cards side by side, a call strip over the top.
    private val rail = "rail" to AreaBox(Rect(0f, 0f, 100f, 480f))
    private val map = "map" to AreaBox(Rect(100f, 0f, 700f, 480f))
    private val media = "media" to AreaBox(Rect(700f, 0f, 1280f, 480f))
    private val call = "call" to AreaBox(Rect(500f, 10f, 900f, 70f), floating = true)
    private val banner = "banner" to AreaBox(Rect(300f, 16f, 1000f, 120f), floating = true, upFirst = true)

    private fun from(a: Pair<String, AreaBox>, dir: FocusDirection, vararg others: Pair<String, AreaBox>) =
        rankAreas(a.second, dir, others.toList()) { it.second }.map { it.first }

    @Test
    fun aTiltGoesToTheAreaBesideFirst() {
        assertEquals(listOf("map", "media"), from(rail, FocusDirection.Right, map, media))
        assertEquals(listOf("map", "rail"), from(media, FocusDirection.Left, rail, map))
        // Nothing that way: the tilt is left to move focus as usual.
        assertEquals(emptyList<String>(), from(rail, FocusDirection.Left, map, media))
    }

    @Test
    fun aFloatingStripComesAfterTheAreasBeside() {
        // Right from the map: the media card is beside it, the call strip only overlaps.
        assertEquals(listOf("media", "call"), from(map, FocusDirection.Right, media, call))
        // Up from the map: nothing is above but the strip, so the tilt lands on it.
        assertEquals(listOf("call"), from(map, FocusDirection.Up, call, media))
        // And from the strip, down goes back by the centres.
        assertEquals(listOf("map", "media").toSet(), from(call, FocusDirection.Down, map, media).toSet())
    }

    @Test
    fun aBannerTakesATiltUpFromAnywhere() {
        assertEquals("banner", from(rail, FocusDirection.Up, map, call, banner).first())
        assertEquals("banner", from(media, FocusDirection.Up, map, banner).first())
        // Only up: sideways it's an ordinary floating area.
        assertEquals(listOf("media", "banner"), from(map, FocusDirection.Right, banner, media))
    }

    @Test
    fun turnsStayInAnAreaOnlyOnAKnobThatAlsoTilts() {
        assertEquals(true, turnsStayInArea(rotary = true, tilt = true))
        // A knob that only turns and presses: turns walk the whole screen, or it'd be stuck in the rail.
        assertEquals(false, turnsStayInArea(rotary = true, tilt = false))
        // A D-pad alone.
        assertEquals(false, turnsStayInArea(rotary = false, tilt = true))
        assertEquals(false, turnsStayInArea(rotary = false, tilt = false))
    }

    @Test
    fun anAreaWithItsOwnWayOutLoopsForAKnobThatOnlyTurns() {
        assertEquals(true, turnsStayInArea(rotary = true, tilt = false, loops = true))
        assertEquals(false, turnsStayInArea(rotary = false, tilt = false, loops = true))
        // The app list has it exactly then.
        assertEquals(true, listNeedsBack(rotary = true, tilt = false))
        assertEquals(false, listNeedsBack(rotary = true, tilt = true))
        assertEquals(false, listNeedsBack(rotary = false, tilt = false))
    }

    @Test
    fun theHomeAppListHasNoWayBackToADashboard() {
        for (layout in CarLayout.entries) assertEquals(layout != CarLayout.CLASSIC, launcherHasBack(layout))
    }

    @Test
    fun onlyTheFourDirectionsAreTilts() {
        for (k in 19..22) assertEquals(true, CarFocusVisibility.isTilt(k))
        for (k in listOf(23, 66, 3, 4, 84, 65536)) assertEquals(false, CarFocusVisibility.isTilt(k))
    }
}
