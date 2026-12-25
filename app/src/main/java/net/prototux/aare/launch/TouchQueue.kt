package net.prototux.aare.launch

import android.view.MotionEvent

/** A call waiting for a launched app's helper, which takes them one at a time. */
internal sealed interface HelperCall {
    /** One MotionEvent's: its action, with the finger it is about where there are several, and all of the fingers. */
    data class Touch(val downTime: Long, val eventTime: Long, val action: Int, val fingers: List<Finger>) : HelperCall {
        val isMove: Boolean get() = action == MotionEvent.ACTION_MOVE

        /** One gesture is the touches from a DOWN on, whose time they all carry; the same fingers are in both. */
        fun sameGesture(other: Touch) = downTime == other.downTime && fingers.map { it.id } == other.fingers.map { it.id }
    }

    data class Key(val eventTime: Long, val action: Int, val keyCode: Int) : HelperCall

    /** Any other call (connect and start, resize, view, release...): never merged, never dropped. */
    class Step(val run: () -> Unit) : HelperCall
}

/**
 * The calls waiting for a helper that is busy, thinned so a slow helper is not sent every point of
 * a drag it is already late for: a MOVE takes the place of the MOVE waiting just before it, when
 * both are of one gesture. Only then: a DOWN, an UP or a key is never dropped, and nothing changes
 * place, so a MOVE with any other call waiting behind it stays as it is.
 */
internal object TouchQueue {
    /** [queued] with [next] behind it. The same size as [queued] when [next] replaced its last call. */
    fun add(queued: List<HelperCall>, next: HelperCall): List<HelperCall> {
        val last = queued.lastOrNull()
        val merges = next is HelperCall.Touch && last is HelperCall.Touch && next.isMove && last.isMove && next.sameGesture(last)
        return if (merges) queued.dropLast(1) + next else queued + next
    }
}
