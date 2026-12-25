package net.prototux.aare.launch

import android.view.MotionEvent

/** A finger on a launched app's picture, where it is there in pixels. [id]: its own while it is down, from 0. */
data class Finger(val id: Int, val x: Float, val y: Float)

/**
 * Follows the fingers on a launched app's picture and tells the app of them as a phone's screen
 * would, all of them in each event, so that it can be pinched and turned and not only dragged:
 * [send] gets the first one's time, the event's, its MotionEvent action, and the fingers. One thread.
 */
internal class Fingers(private val send: (downTime: Long, eventTime: Long, action: Int, fingers: List<Finger>) -> Unit) {
    /** What the car's screen says of finger [id] (any number) now. [came]: it touched just now. */
    class Report(val id: Long, val x: Float, val y: Float, val pressed: Boolean, val came: Boolean)

    /** The fingers down, in the order they came. */
    private val down = LinkedHashMap<Long, Finger>()
    private var since = 0L

    /** Takes in what one event of the car's screen says; false when none of it was for the app. */
    fun take(time: Long, reports: List<Report>): Boolean {
        var moved = false
        for (r in reports) down[r.id]?.let { f ->
            if (f.x != r.x || f.y != r.y) { down[r.id] = f.copy(x = r.x, y = r.y); moved = true }
        }
        val gone = reports.filter { !it.pressed && it.id in down }
        // One that was down before it came here (from beside the picture) isn't the app's.
        val new = reports.filter { it.pressed && it.came && it.id !in down }.take(MAX - down.size)
        val ours = gone.isNotEmpty() || new.isNotEmpty() || reports.any { it.id in down }
        // Where the others are goes with the next event of a finger that comes or goes.
        if (moved && gone.isEmpty() && new.isEmpty()) send(since, time, MotionEvent.ACTION_MOVE, down.values.toList())
        for (r in gone) {
            say(time, r.id, MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP)
            down.remove(r.id)
        }
        for (r in new) {
            if (down.isEmpty()) since = time
            val used = down.values.map { it.id }
            down[r.id] = Finger((0..MAX).first { it !in used }, r.x, r.y)
            say(time, r.id, MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN)
        }
        return ours
    }

    /** The picture goes away with fingers on it: none of that was a tap. */
    fun cancel(time: Long) {
        if (down.isNotEmpty()) send(since, time, MotionEvent.ACTION_CANCEL, down.values.toList())
        down.clear()
    }

    /** Finger [id] comes or goes: [alone], or as one of several, and then the action says which. */
    private fun say(time: Long, id: Long, alone: Int, among: Int) {
        val action = if (down.size == 1) alone else among or (down.keys.indexOf(id) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        send(since, time, action, down.values.toList())
    }

    private companion object {
        /** As many as two hands have, and an event of AARE's helper takes ([net.prototux.aare.privileged.HelperInput]). */
        const val MAX = 10
    }
}
