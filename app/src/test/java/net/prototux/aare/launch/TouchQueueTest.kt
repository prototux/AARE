package net.prototux.aare.launch

import android.view.KeyEvent
import android.view.MotionEvent
import net.prototux.aare.launch.HelperCall.Key
import net.prototux.aare.launch.HelperCall.Touch
import org.junit.Assert.assertEquals
import org.junit.Test

/** What waits for a busy helper: a drag is thinned to its last point, and nothing else is touched. */
class TouchQueueTest {
    private fun queue(vararg calls: HelperCall) = calls.fold(emptyList<HelperCall>(), TouchQueue::add)

    private fun down(t: Long) = Touch(t, t, MotionEvent.ACTION_DOWN, listOf(Finger(0, 0f, 0f)))
    private fun move(t0: Long, t: Long, vararg fingers: Int = intArrayOf(0)) = Touch(t0, t, MotionEvent.ACTION_MOVE, fingers.map { Finger(it, t.toFloat(), t.toFloat()) })
    private fun up(t0: Long, t: Long) = Touch(t0, t, MotionEvent.ACTION_UP, listOf(Finger(0, t.toFloat(), t.toFloat())))

    @Test
    fun aDragBehindASlowCallKeepsItsDownItsLastMoveAndItsUp() {
        val moves = (1L..5L).map { move(100, 100 + it) }
        assertEquals(listOf(down(100), moves.last(), up(100, 110)), queue(down(100), *moves.toTypedArray(), up(100, 110)))
    }

    @Test
    fun everyDownAndUpIsKept() {
        val taps = listOf(down(1), up(1, 2), down(3), up(3, 4), down(5), up(5, 6))
        assertEquals(taps, queue(*taps.toTypedArray()))
    }

    @Test
    fun movesOfDifferentGesturesAreNotMerged() {
        val calls = listOf(move(100, 101), move(200, 201))
        assertEquals(calls, queue(*calls.toTypedArray()))
        val another = listOf(move(100, 101, 0), move(100, 102, 0, 1))
        assertEquals(another, queue(*another.toTypedArray()))
    }

    @Test
    fun aPinchIsThinnedToWhereBothFingersAreNow() {
        assertEquals(listOf(move(100, 103, 0, 1)), queue(move(100, 101, 0, 1), move(100, 102, 0, 1), move(100, 103, 0, 1)))
    }

    @Test
    fun orderIsKeptAcrossTouchAndKey() {
        val back = Key(103, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        // The key was pressed between the two points: neither may jump over it.
        val calls = listOf(down(100), move(100, 101), back, move(100, 104), up(100, 105))
        assertEquals(calls, queue(*calls.toTypedArray()))
    }

    @Test
    fun aMoveDoesNotJumpOverAnotherCall() {
        val step = HelperCall.Step {}
        val calls = listOf(move(100, 101), step, move(100, 102))
        assertEquals(calls, queue(*calls.toTypedArray()))
    }
}
