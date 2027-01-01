package net.prototux.aare.ui.car

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutKnobKeysTest {

    @Test
    fun strayKeyUpFromOpeningLongPressDoesNotConfirm() {
        var confirmed = 0
        val handler = LayoutKnobKeys(onStep = {}, onConfirm = { confirmed++ })

        // Releasing the knob right after the long press opened the shelf is consumed without closing it.
        assertTrue(handler.onKey(Key.DirectionCenter, down = false, shift = false) == true)
        assertTrue(handler.onKey(Key.Enter, down = false, shift = false) == true)
        assertEquals(0, confirmed)

        // A full press inside the shelf confirms once on release.
        assertTrue(handler.onKey(Key.DirectionCenter, down = true, shift = false) == true)
        assertEquals(0, confirmed)
        assertTrue(handler.onKey(Key.DirectionCenter, down = false, shift = false) == true)
        assertEquals(1, confirmed)
        // A second stray up does not double-confirm.
        assertTrue(handler.onKey(Key.DirectionCenter, down = false, shift = false) == true)
        assertEquals(1, confirmed)
    }

    @Test
    fun turnsAndTiltsStepOnDownAndUnrelatedKeysPassThrough() {
        val steps = mutableListOf<Int>()
        val handler = LayoutKnobKeys(onStep = { steps += it }, onConfirm = {})

        assertTrue(handler.onKey(Key.Tab, down = true, shift = false) == true)
        assertTrue(handler.onKey(Key.Tab, down = false, shift = false) == true)
        assertTrue(handler.onKey(Key.Tab, down = true, shift = true) == true)
        assertTrue(handler.onKey(Key.DirectionRight, down = true, shift = false) == true)
        assertTrue(handler.onKey(Key.DirectionLeft, down = true, shift = false) == true)
        assertEquals(listOf(1, -1, 1, -1), steps)

        assertNull(handler.onKey(Key.Back, down = true, shift = false))
        assertNull(handler.onKey(Key.Back, down = false, shift = false))
    }
}
