package net.prototux.aare.car

import aap_protobuf.service.inputsource.message.PointerActionOuterClass.PointerAction
import aap_protobuf.service.inputsource.message.PointerActionOuterClass.PointerAction.ACTION_DOWN
import aap_protobuf.service.inputsource.message.PointerActionOuterClass.PointerAction.ACTION_MOVED
import aap_protobuf.service.inputsource.message.PointerActionOuterClass.PointerAction.ACTION_POINTER_DOWN
import aap_protobuf.service.inputsource.message.PointerActionOuterClass.PointerAction.ACTION_POINTER_UP
import aap_protobuf.service.inputsource.message.PointerActionOuterClass.PointerAction.ACTION_UP
import aap_protobuf.service.inputsource.message.TouchEventOuterClass.TouchEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class TouchGestureTest {
    private val gesture = TouchGesture()

    /** One report on a 1280x810 panel; [fingers] are id, x, y. Returns the action and positions used. */
    private fun report(action: PointerAction, index: Int, vararg fingers: Triple<Int, Int, Int>): Pair<PointerAction, List<Pair<Int, Int>>> {
        val e = TouchEvent.newBuilder().setAction(action).setActionIndex(index)
        fingers.forEach { (id, x, y) -> e.addPointerData(TouchEvent.Pointer.newBuilder().setPointerId(id).setX(x).setY(y)) }
        val built = e.build()
        val used = gesture.action(built)
        val at = fingers.map { (id, x, y) -> gesture.position(id, x, y, 2560, 1620) }
        gesture.done(built, used, at)
        return used to at
    }

    @Test
    fun ordinaryGesturesPassUnchanged() {
        assertEquals(ACTION_DOWN to listOf(10 to 20), report(ACTION_DOWN, 0, Triple(0, 10, 20)))
        assertEquals(ACTION_POINTER_DOWN, report(ACTION_POINTER_DOWN, 1, Triple(0, 10, 20), Triple(1, 300, 400)).first)
        assertEquals(ACTION_MOVED to listOf(11 to 21, 310 to 410), report(ACTION_MOVED, 0, Triple(0, 11, 21), Triple(1, 310, 410)))
        assertEquals(ACTION_POINTER_UP, report(ACTION_POINTER_UP, 1, Triple(0, 11, 21), Triple(1, 310, 410)).first)
        assertEquals(ACTION_UP to listOf(12 to 22), report(ACTION_UP, 0, Triple(0, 12, 22)))
    }

    @Test
    fun theOnlyFingerIsNoSecondOne() {
        repeat(2) {
            assertEquals(ACTION_DOWN, report(ACTION_POINTER_DOWN, 0, Triple(1, 10, 20)).first)
            assertEquals(ACTION_MOVED, report(ACTION_MOVED, 0, Triple(1, 15, 20)).first)
            assertEquals(ACTION_UP, report(ACTION_POINTER_UP, 0, Triple(1, 15, 20)).first)
        }
    }

    /** A head unit that lists only the finger that changed: the other one is still down. */
    @Test
    fun aSecondFingerListedAloneStaysTheSecond() {
        report(ACTION_DOWN, 0, Triple(0, 10, 20))
        assertEquals(ACTION_POINTER_DOWN, report(ACTION_POINTER_DOWN, 0, Triple(1, 300, 400)).first)
        assertEquals(ACTION_POINTER_UP, report(ACTION_POINTER_UP, 0, Triple(1, 300, 400)).first)
        assertEquals(ACTION_UP, report(ACTION_UP, 0, Triple(0, 10, 20)).first)
    }

    /** A lift on its own, or a second one, must not become a tap. */
    @Test
    fun aLiftAloneIsLeftAlone() {
        assertEquals(ACTION_UP, report(ACTION_UP, 0, Triple(0, 10, 20)).first)
        assertEquals(ACTION_UP, report(ACTION_UP, 0, Triple(0, 10, 20)).first)
    }

    @Test
    fun garbageWithTheLiftKeepsTheLastPosition() {
        report(ACTION_DOWN, 0, Triple(0, 640, 400))
        report(ACTION_MOVED, 0, Triple(0, 642, 401))
        assertEquals(ACTION_UP to listOf(642 to 401), report(ACTION_UP, 0, Triple(0, 642, 6_206_557)))
    }

    /** Only the broken axis is held back: a drag along the edge goes on. */
    @Test
    fun aFingerSlidingOffTheEdgeIsBelieved() {
        report(ACTION_DOWN, 0, Triple(0, 5, 100))
        assertEquals(listOf(-3 to 140), report(ACTION_MOVED, 0, Triple(0, -3, 140)).second)
        assertEquals(listOf(-3 to 180), report(ACTION_MOVED, 0, Triple(0, Int.MIN_VALUE, 180)).second)
    }

    /** Past the declared panel but not absurd: the panel may be declared too small. */
    @Test
    fun aLittlePastThePanelIsBelieved() {
        report(ACTION_DOWN, 0, Triple(0, 640, 400))
        assertEquals(listOf(1900 to 1000), report(ACTION_MOVED, 0, Triple(0, 1900, 1000)).second)
    }
}
