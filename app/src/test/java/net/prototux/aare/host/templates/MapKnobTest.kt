package net.prototux.aare.host.templates

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapKnobTest {
    @Test
    fun tiltsScrollTheWayTheyPoint() {
        // A tilt right shows what is to the east: a positive x, as a drag to the left gives.
        assertEquals(1f to 0f, mapKnobScroll(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(-1f to 0f, mapKnobScroll(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(0f to -1f, mapKnobScroll(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(0f to 1f, mapKnobScroll(KeyEvent.KEYCODE_DPAD_DOWN))
    }

    @Test
    fun otherKeysDontScroll() {
        assertNull(mapKnobScroll(KeyEvent.KEYCODE_TAB))
        assertNull(mapKnobScroll(KeyEvent.KEYCODE_DPAD_CENTER))
        assertNull(mapKnobScroll(KeyEvent.KEYCODE_BACK))
    }

    @Test
    fun aHeldTiltSpeedsUpThenStaysAtFullSpeed() {
        assertEquals(PAN_MIN_DP_S, mapKnobPanSpeedDpS(0), 0.01f)
        assertEquals((PAN_MIN_DP_S + PAN_MAX_DP_S) / 2, mapKnobPanSpeedDpS((PAN_RAMP_MS / 2).toLong()), 0.5f)
        assertEquals(PAN_MAX_DP_S, mapKnobPanSpeedDpS(PAN_RAMP_MS.toLong()), 0.01f)
        assertEquals(PAN_MAX_DP_S, mapKnobPanSpeedDpS(60_000), 0.01f)
        // A clock that went back (it can't, but) doesn't reverse or slow the map below its start.
        assertEquals(PAN_MIN_DP_S, mapKnobPanSpeedDpS(-5), 0.01f)
    }
}
