package net.prototux.aare.car

import net.prototux.aare.link.CarTouch
import net.prototux.aare.link.TouchAction
import net.prototux.aare.link.TouchAction.DOWN
import net.prototux.aare.link.TouchAction.MOVE
import net.prototux.aare.link.TouchAction.POINTER_DOWN
import net.prototux.aare.link.TouchAction.POINTER_UP
import net.prototux.aare.link.TouchAction.UP
import net.prototux.aare.link.TouchPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class TouchGestureTest {
    private val gesture = TouchGesture()

    /** One report on a 1280x810 panel; [fingers] are id, x, y. Returns the action and positions used. */
    private fun report(action: TouchAction, index: Int, vararg fingers: Triple<Int, Int, Int>): Pair<TouchAction, List<Pair<Int, Int>>> {
        val built = CarTouch(action, index, fingers.map { (id, x, y) -> TouchPoint(id, x, y) })
        val used = gesture.action(built)
        val at = fingers.map { (id, x, y) -> gesture.position(id, x, y, 2560, 1620) }
        gesture.done(built, used, at)
        return used to at
    }

    @Test
    fun ordinaryGesturesPassUnchanged() {
        assertEquals(DOWN to listOf(10 to 20), report(DOWN, 0, Triple(0, 10, 20)))
        assertEquals(POINTER_DOWN, report(POINTER_DOWN, 1, Triple(0, 10, 20), Triple(1, 300, 400)).first)
        assertEquals(MOVE to listOf(11 to 21, 310 to 410), report(MOVE, 0, Triple(0, 11, 21), Triple(1, 310, 410)))
        assertEquals(POINTER_UP, report(POINTER_UP, 1, Triple(0, 11, 21), Triple(1, 310, 410)).first)
        assertEquals(UP to listOf(12 to 22), report(UP, 0, Triple(0, 12, 22)))
    }

    @Test
    fun theOnlyFingerIsNoSecondOne() {
        repeat(2) {
            assertEquals(DOWN, report(POINTER_DOWN, 0, Triple(1, 10, 20)).first)
            assertEquals(MOVE, report(MOVE, 0, Triple(1, 15, 20)).first)
            assertEquals(UP, report(POINTER_UP, 0, Triple(1, 15, 20)).first)
        }
    }

    /** A head unit that lists only the finger that changed: the other one is still down. */
    @Test
    fun aSecondFingerListedAloneStaysTheSecond() {
        report(DOWN, 0, Triple(0, 10, 20))
        assertEquals(POINTER_DOWN, report(POINTER_DOWN, 0, Triple(1, 300, 400)).first)
        assertEquals(POINTER_UP, report(POINTER_UP, 0, Triple(1, 300, 400)).first)
        assertEquals(UP, report(UP, 0, Triple(0, 10, 20)).first)
    }

    /** A lift on its own, or a second one, must not become a tap. */
    @Test
    fun aLiftAloneIsLeftAlone() {
        assertEquals(UP, report(UP, 0, Triple(0, 10, 20)).first)
        assertEquals(UP, report(UP, 0, Triple(0, 10, 20)).first)
    }

    @Test
    fun garbageWithTheLiftKeepsTheLastPosition() {
        report(DOWN, 0, Triple(0, 640, 400))
        report(MOVE, 0, Triple(0, 642, 401))
        assertEquals(UP to listOf(642 to 401), report(UP, 0, Triple(0, 642, 6_206_557)))
    }

    /** Only the broken axis is held back: a drag along the edge goes on. */
    @Test
    fun aFingerSlidingOffTheEdgeIsBelieved() {
        report(DOWN, 0, Triple(0, 5, 100))
        assertEquals(listOf(-3 to 140), report(MOVE, 0, Triple(0, -3, 140)).second)
        assertEquals(listOf(-3 to 180), report(MOVE, 0, Triple(0, Int.MIN_VALUE, 180)).second)
    }

    /** Past the declared panel but not absurd: the panel may be declared too small. */
    @Test
    fun aLittlePastThePanelIsBelieved() {
        report(DOWN, 0, Triple(0, 640, 400))
        assertEquals(listOf(1900 to 1000), report(MOVE, 0, Triple(0, 1900, 1000)).second)
    }
}
