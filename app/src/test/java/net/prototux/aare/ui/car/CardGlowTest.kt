package net.prototux.aare.ui.car

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dashboard card glow, focus-ring handoff, and non-clickable focusability rules. */
class CardGlowTest {
    @Test
    fun glowsOnlyOnAKnobCarWhileFreshAndBeforeTheNextMove() {
        assertTrue(cardShouldGlow(rotary = true, keyInput = true, editing = false, fresh = true, landedOn = 5, knobMoves = 5))
        // Touch-only and D-pad-only head units never glow.
        assertFalse(cardShouldGlow(rotary = false, keyInput = true, editing = false, fresh = true, landedOn = 5, knobMoves = 5))
        // The automatic dashboard stays as on main: no glow.
        assertFalse(cardShouldGlow(rotary = true, keyInput = true, editing = false, fresh = true, landedOn = 5, knobMoves = 5, savedLayout = false))
        assertFalse(cardShouldGlow(rotary = true, keyInput = false, editing = false, fresh = true, landedOn = 5, knobMoves = 5))
        // Not in the layout editor, not after the glow window, not after the next turn or tilt, not when unfocused.
        assertFalse(cardShouldGlow(rotary = true, keyInput = true, editing = true, fresh = true, landedOn = 5, knobMoves = 5))
        assertFalse(cardShouldGlow(rotary = true, keyInput = true, editing = false, fresh = false, landedOn = 5, knobMoves = 5))
        assertFalse(cardShouldGlow(rotary = true, keyInput = true, editing = false, fresh = true, landedOn = 5, knobMoves = 6))
        assertFalse(cardShouldGlow(rotary = true, keyInput = true, editing = false, fresh = true, landedOn = -1, knobMoves = 5))
    }

    @Test
    fun focusRingWaitsForTheGlowThenStaysVisible() {
        // While the card glows, the item or single-item card waits before showing its focus ring.
        assertFalse(focusRingShown(focused = true, keyInput = true, cardGlowing = true))
        // Once the glow ends (or on D-pad cars where it never glows), the ring stays visible.
        assertTrue(focusRingShown(focused = true, keyInput = true, cardGlowing = false))
        assertFalse(focusRingShown(focused = false, keyInput = true, cardGlowing = false))
        assertFalse(focusRingShown(focused = true, keyInput = false, cardGlowing = false))
    }

    @Test
    fun enteringACardStartsGlowAndStayingInsideDoesNotRestartIt() {
        val entered = nextCardFocusState(CardFocusState(), hasFocus = true, knobMoves = 3, rotary = true, wrapping = false, editing = false)
        assertEquals(CardFocusState(focused = true, landedOn = 3, glowId = 1), entered)

        // Turning between buttons inside the same card keeps the original landedOn so knobMoves != landedOn ends the glow.
        val stayed = nextCardFocusState(entered, hasFocus = true, knobMoves = 4, rotary = true, wrapping = false, editing = false)
        assertEquals(entered, stayed)

        // Leaving and re-entering (even with the same knobMoves) gets a fresh glowId.
        val left = nextCardFocusState(stayed, hasFocus = false, knobMoves = 4, rotary = true, wrapping = false, editing = false)
        assertEquals(CardFocusState(focused = false, landedOn = -1, glowId = 1), left)
        val reentered = nextCardFocusState(left, hasFocus = true, knobMoves = 4, rotary = true, wrapping = false, editing = false)
        assertEquals(CardFocusState(focused = true, landedOn = 4, glowId = 2), reentered)
    }

    @Test
    fun rotaryWrapInsideACardDoesNotReTriggerGlow() {
        val entered = nextCardFocusState(CardFocusState(), hasFocus = true, knobMoves = 5, rotary = true, wrapping = false, editing = false)
        // Wrapping inside the card may momentarily leave and re-enter it with wrapping = true.
        val leftDuringWrap = nextCardFocusState(entered, hasFocus = false, knobMoves = 6, rotary = true, wrapping = true, editing = false)
        val backDuringWrap = nextCardFocusState(leftDuringWrap, hasFocus = true, knobMoves = 6, rotary = true, wrapping = true, editing = false)
        assertEquals(CardFocusState(focused = true, landedOn = -1, glowId = 1), backDuringWrap)
        assertFalse(cardShouldGlow(rotary = true, keyInput = true, editing = false, fresh = true, landedOn = backDuringWrap.landedOn, knobMoves = 6))

        // A later turn inside the same card (wrapping = false) still does not start a glow.
        val nextInside = nextCardFocusState(backDuringWrap, hasFocus = true, knobMoves = 7, rotary = true, wrapping = false, editing = false)
        assertEquals(backDuringWrap, nextInside)
    }

    @Test
    fun nonKnobAndEditingNeverStartAGlow() {
        val dpad = nextCardFocusState(CardFocusState(), hasFocus = true, knobMoves = 2, rotary = false, wrapping = false, editing = false)
        assertEquals(CardFocusState(focused = true, landedOn = -1, glowId = 0), dpad)

        val edited = nextCardFocusState(CardFocusState(), hasFocus = true, knobMoves = 2, rotary = true, wrapping = false, editing = true)
        assertEquals(CardFocusState(focused = true, landedOn = -1, glowId = 0), edited)
    }

    @Test
    fun moveKeysAreTurnsAndTiltsOnly() {
        // D-pad up/down/left/right (19..22) and Tab (61).
        for (k in listOf(19, 20, 21, 22, 61)) assertTrue("expected move key $k", CarFocusVisibility.isMoveKey(k))
        // Press (DPAD_CENTER 23, ENTER 66, NUMPAD_ENTER 160), Home (3), Back (4), Search (84).
        for (k in listOf(23, 66, 160, 3, 4, 84)) assertFalse("unexpected move key $k", CarFocusVisibility.isMoveKey(k))
    }

    @Test
    fun nonClickableCardAddsNoFocusableModifier() {
        // Weather, clock, speed, vehicle and empty cards pass onClick = null and must stay non-focusable.
        assertSame(Modifier, Modifier.carClickable(RectangleShape, onClick = null))
        assertNotSame(Modifier, Modifier.carClickable(RectangleShape, onClick = {}))
    }
}
