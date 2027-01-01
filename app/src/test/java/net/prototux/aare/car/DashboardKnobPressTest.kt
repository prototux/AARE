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

    /** The knob's button with an action of its own for holding it ("Car buttons"), as CarSession chains the two. */
    @Test
    fun anActionForHoldingTheButtonWinsAndNoPressIsLostOrDoubled() {
        val dispatched = mutableListOf<CarKey>()
        val actions = mutableListOf<CarKeyAction>()
        val dashboard = DashboardKnobPress({ active }, { switches++ }, { dispatched += it })
        fun act(key: CarKey) { if (!dashboard.onKey(key)) dispatched += key }
        val holds = KeyHolds(place = { "dashboard" }, pass = ::act, onHold = { actions += it })
        fun key(key: CarKey, hold: CarKeyAction?) { if (!holds.onKey(key, hold)) act(key) }

        for (on in listOf(true, false)) for (hold in listOf(CarKeyAction.BACK, null)) {
            active = on; switches = 0; dispatched.clear(); actions.clear()
            key(down(), hold); key(up, hold)
            assertEquals("short, $on, $hold", listOf(down(), up), dispatched)
            assertEquals(0, switches + actions.size)

            dispatched.clear()
            val long = down(repeat = 1, long = true)
            key(down(), hold); key(long, hold); key(up, hold)
            assertEquals("held, $on, $hold", listOfNotNull(hold), actions)
            assertEquals("held, $on, $hold", if (on && hold == null) 1 else 0, switches)
            // Without either, the card gets its own long press.
            assertEquals("held, $on, $hold", if (!on && hold == null) listOf(down(), long, up) else emptyList<CarKey>(), dispatched)
        }
    }
}
