package net.prototux.aare.car

import android.view.KeyEvent
import net.prototux.aare.link.CarKeyCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyHoldsTest {
    private val events = ArrayList<String>()
    private var screen = "dashboard"
    private var action: CarKeyAction? = CarKeyAction.LAYOUT_PICKER
    private val holds = KeyHolds({ screen }, { events += if (it.down) "down" else "up" }, { events += it.id })

    /** As `CarSession` does: what isn't taken goes on. */
    private fun key(down: Boolean, long: Boolean = false, repeat: Int = 0, code: Int = KeyEvent.KEYCODE_DPAD_CENTER) {
        val k = CarKey(code, down, repeat = repeat, longPress = long)
        if (!holds.onKey(k, action)) events += if (down) "down" else "up"
    }

    @Test
    fun aShortPressComesWhenLetGo() {
        key(down = true)
        assertEquals(emptyList<String>(), events)
        key(down = false)
        assertEquals(listOf("down", "up"), events)
    }

    @Test
    fun aHoldActsOnceAndIsNotAPress() {
        key(down = true)
        key(down = true, long = true, repeat = 1)
        assertEquals("before letting go", listOf("layout_picker"), events)
        key(down = true, long = true, repeat = 2)
        key(down = true, repeat = 3)
        key(down = false, long = true)
        assertEquals(listOf("layout_picker"), events)
        key(down = true); key(down = false)
        assertEquals(listOf("layout_picker", "down", "up"), events)
    }

    @Test
    fun aHoldTheCarOnlyFlagsAtOneEnd() {
        key(down = true, long = true, repeat = 1)
        key(down = false)
        key(down = true)
        key(down = false, long = true)
        assertEquals(listOf("layout_picker", "layout_picker"), events)
    }

    @Test
    fun aButtonWithoutAHoldActionIsLeftAlone() {
        action = null
        key(down = true)
        key(down = true, long = true, repeat = 1)
        key(down = false)
        assertEquals(listOf("down", "down", "up"), events)
    }

    @Test
    fun theKnobsPressIsDroppedWhenTheScreenChangedUnderIt() {
        key(down = true)
        screen = "app"
        key(down = false)
        assertEquals(emptyList<String>(), events)
        // Another button does the same wherever it is.
        key(down = true, code = KeyEvent.KEYCODE_BACK)
        screen = "dashboard"
        key(down = false, code = KeyEvent.KEYCODE_BACK)
        assertEquals(listOf("down", "up"), events)
    }

    @Test
    fun turnsCantBeHeld() {
        assertTrue(KeyHolds.canHold(KeyEvent.KEYCODE_DPAD_CENTER))
        assertTrue(KeyHolds.canHold(KeyEvent.KEYCODE_DPAD_UP))
        assertFalse(KeyHolds.canHold(CarKeyCodes.KEYCODE_ROTARY_CONTROLLER))
    }
}
