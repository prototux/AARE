package net.prototux.aare.car

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardKnobPressTest {
    private var active = true
    private var switches = 0
    private val passed = mutableListOf<CarKey>()
    private val press = DashboardKnobPress({ active }, { switches++ }, { passed += it })

    private fun down(repeat: Int = 0, long: Boolean = false) = CarKey(KeyEvent.KEYCODE_DPAD_CENTER, true, repeat = repeat, longPress = long, downTime = 5)
    private val up = CarKey(KeyEvent.KEYCODE_DPAD_CENTER, false, downTime = 5)

    @Test
    fun aShortPressWorksTheCardAsBefore() {
        assertTrue(press.onKey(down())) // held back
        assertTrue(passed.isEmpty())
        assertFalse(press.onKey(up)) // the up goes on, after its down
        assertEquals(listOf(down()), passed)
        assertEquals(0, switches)
    }

    @Test
    fun aLongPressIsTheLayoutSwitchAndItsUpGoesNowhere() {
        press.onKey(down())
        assertTrue(press.onKey(down(repeat = 1, long = true)))
        assertTrue(press.onKey(down(repeat = 2))) // repeats while held: taken
        assertTrue(press.onKey(up))
        assertEquals(1, switches)
        assertTrue(passed.isEmpty())
    }

    @Test
    fun elsewhereOrOnADpadCarPressesGoThroughUntouched() {
        active = false
        assertFalse(press.onKey(down()))
        assertFalse(press.onKey(down(repeat = 1, long = true)))
        assertFalse(press.onKey(up))
        assertEquals(0, switches)
        assertTrue(passed.isEmpty())
    }

    @Test
    fun aPressWhileThingsMoveOnIsDroppedNotReplayed() {
        // Short press: an app opens (or the shelf takes the knob) before the up.
        press.onKey(down())
        active = false
        assertTrue(press.onKey(up))
        assertTrue(passed.isEmpty())
        // Long press: the dashboard is gone by the time it fires.
        active = true
        press.onKey(down())
        active = false
        assertTrue(press.onKey(down(repeat = 1, long = true)))
        assertTrue(press.onKey(up))
        assertEquals(0, switches)
        assertTrue(passed.isEmpty())
    }
}
