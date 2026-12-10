package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the car screen's bar hides behind its button, where the button goes, and when it hides again. */
class HiddenBarTest {
    @Test
    fun offByDefault() {
        val state = CarUiState()
        assertFalse(state.hideBar)
        assertFalse(state.barHideable)
        assertFalse(state.barTucked)
    }

    @Test
    fun hidesOnlyWithTheSettingOnAndNoDrivingRestrictions() {
        assertTrue(barHideable(hideBar = true, drivingRestricted = false))
        // Driving: the bar stays, home and the voice button one tap away.
        assertFalse(barHideable(hideBar = true, drivingRestricted = true))
        assertFalse(barHideable(hideBar = false, drivingRestricted = false))
    }

    @Test
    fun tuckedUntilRevealedAndNeverWhileDriving() {
        val state = CarUiState().apply { hideBar = true }
        assertTrue(state.barTucked)
        state.barRevealed = true
        assertFalse(state.barTucked)
        state.barRevealed = false
        state.drivingRestricted = true
        assertFalse(state.barTucked)
    }

    @Test
    fun theButtonSitsNextToWhereTheBarWas() {
        assertEquals(0f, barButtonDefaultX(bottom = false, onRight = false))
        assertEquals(1f, barButtonDefaultX(bottom = false, onRight = true))
        assertEquals(0.5f, barButtonDefaultX(bottom = true, onRight = false))
        assertEquals(0.5f, barButtonDefaultX(bottom = true, onRight = true))
    }

    @Test
    fun theRevealedBarStaysWhileTheKnobIsInIt() {
        assertTrue(barHidesAgain(revealed = true, focusInBar = false))
        assertFalse(barHidesAgain(revealed = true, focusInBar = true))
        assertFalse(barHidesAgain(revealed = false, focusInBar = false))
    }
}
