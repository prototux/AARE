package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Test

class EditorKnobTargetTest {
    private val cards = listOf(0, 1, 2)
    private val bar = listOf(ORDER_BAR, ORDER_BAR + 1, ORDER_BAR + 3)
    private val order = cards + bar

    @Test
    fun aTiltDownFromACardJumpsToTheBarsFirstButton() {
        assertEquals(ORDER_BAR, editorKnobTarget(order, 1, forward = true, tilt = 1, picking = false, barReturn = null))
        assertEquals(ORDER_BAR, editorKnobTarget(order, null, forward = true, tilt = 1, picking = false, barReturn = null))
    }

    @Test
    fun aTiltDownInTheBarStaysPut() {
        assertEquals(ORDER_BAR + 1, editorKnobTarget(order, ORDER_BAR + 1, forward = true, tilt = 1, picking = false, barReturn = 1))
    }

    @Test
    fun aTiltUpFromTheBarGoesBackToWhereItCameFrom() {
        assertEquals(2, editorKnobTarget(order, ORDER_BAR + 3, forward = false, tilt = -1, picking = false, barReturn = 2))
        // That control is gone (the card removed): a step back as before.
        assertEquals(ORDER_BAR + 1, editorKnobTarget(order, ORDER_BAR + 3, forward = false, tilt = -1, picking = false, barReturn = 7))
    }

    @Test
    fun turnsAndSideTiltsStillStepThroughEverything() {
        assertEquals(ORDER_BAR, editorKnobTarget(order, 2, forward = true, tilt = 0, picking = false, barReturn = null))
        assertEquals(0, editorKnobTarget(order, ORDER_BAR + 3, forward = true, tilt = 0, picking = false, barReturn = null))
        assertEquals(1, editorKnobTarget(order, 0, forward = true, tilt = 0, picking = false, barReturn = null))
    }

    @Test
    fun inADialogATiltDownSteps() {
        val dialog = listOf(ORDER_DIALOG, ORDER_DIALOG + 1, ORDER_DIALOG + 99)
        assertEquals(ORDER_DIALOG + 1, editorKnobTarget(dialog, ORDER_DIALOG, forward = true, tilt = 1, picking = true, barReturn = null))
    }

    @Test
    fun withNoBarATiltDownSteps() {
        assertEquals(2, editorKnobTarget(cards, 1, forward = true, tilt = 1, picking = false, barReturn = null))
        assertEquals(null, editorKnobTarget(emptyList(), 1, forward = true, tilt = 1, picking = false, barReturn = null))
    }
}
