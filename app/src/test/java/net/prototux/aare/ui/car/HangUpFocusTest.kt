package net.prototux.aare.ui.car

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the knob's focus goes to Hang up: a press there ends the call. */
class HangUpFocusTest {
    private val state = CarUiState()

    @Test
    fun hangUpTakesTheFocusOncePerCall() {
        assertFalse(state.takeHangUpFocus(CarCall(ringing = true, name = "Jo", sinceMs = 1_000)))
        // Picked up: whichever shows the call first gets it.
        val call = CarCall(ringing = false, name = "Jo", sinceMs = 2_000)
        assertTrue(state.takeHangUpFocus(call))
        // The dashboard was left, and came back; the name arrived late.
        assertFalse(state.takeHangUpFocus(call))
        assertFalse(state.takeHangUpFocus(call.copy(name = "Jo Smith")))
        // The next call.
        assertTrue(state.takeHangUpFocus(CarCall(ringing = false, name = "Al", sinceMs = 9_000)))
    }
}
