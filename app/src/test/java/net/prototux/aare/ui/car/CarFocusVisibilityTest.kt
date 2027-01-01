package net.prototux.aare.ui.car

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarFocusVisibilityTest {
    @After fun reset() { CarFocusVisibility.rotary = false; CarFocusVisibility.tilt = false }

    @Test fun aKnobThatOnlyTurnsGetsNoCursor() {
        CarFocusVisibility.rotary = true
        assertFalse("turns keep walking the focus, as on main", CarFocusVisibility.cursor)
    }

    @Test fun aKnobThatTurnsAndTiltsGetsTheCursor() {
        CarFocusVisibility.rotary = true
        CarFocusVisibility.tilt = true
        assertTrue(CarFocusVisibility.cursor)
    }

    @Test fun aDpadWithoutAKnobGetsNoCursor() {
        CarFocusVisibility.tilt = true
        assertFalse(CarFocusVisibility.cursor)
    }

    @Test fun onlyTheFourDirectionsAreTilts() {
        for (k in 19..22) assertTrue(CarFocusVisibility.isTilt(k))
        for (k in listOf(23, 66, 3, 4, 84, 65536)) assertFalse(CarFocusVisibility.isTilt(k))
    }
}
