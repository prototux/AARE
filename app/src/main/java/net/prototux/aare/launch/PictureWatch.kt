package net.prototux.aare.launch

import net.prototux.aare.DiagLog
import java.util.Locale

/**
 * Whether a launched app's picture reaches the car's screen, for the connection log: one line per
 * surface the app's display was given, with how long its first picture took, or that none came and
 * the driver looked at a black screen. An app that stands still (a parked map) draws nothing by
 * itself, so [askAgain] is called then, once per surface, to have the picture sent again. If that
 * brings none either, something is wrong with the display itself: [startOver] opens the app on a
 * new one, once until a picture is seen.
 *
 * Main thread. [frameArrived] and [drawn] come with every picture: they cost a check of a flag.
 */
internal class PictureWatch(
    /** The app and where its picture is, as the log says it. */
    private val name: String,
    private val clock: () -> Long,
    private val later: (delayMs: Long, () -> Unit) -> Unit,
    private val askAgain: () -> Unit,
    private val startOver: () -> Unit,
    private val log: (String) -> Unit = DiagLog::add,
    /** How long a running app's picture may take. */
    private val runningMs: Long = RUNNING_MS,
) {
    /** The surface given last whose picture has not been drawn yet. */
    private class Waiting(val size: String, val since: Long, val asked: String) {
        var arrived = false
        var black = false
    }

    private var waiting: Waiting? = null
    private var startedOver = false

    /** The app's display was given a surface of [width] x [height]; [starting] when the app is only being started on it. */
    fun handed(width: Int, height: Int, starting: Boolean) {
        val now = Waiting("${width}x$height", clock(), if (starting) "app starting" else "app running")
        waiting = now
        later(if (starting) STARTING_MS else runningMs) { check(now) }
    }

    /** The display sent a picture. */
    fun frameArrived() {
        waiting?.arrived = true
    }

    /** The view drew what it has: the picture, once one arrived (a view that only changed its size draws too). */
    fun drawn() {
        val w = waiting ?: return
        if (!w.arrived) return
        waiting = null
        startedOver = false
        log("app picture ($name, ${w.size}, ${w.asked}): ${if (w.black) "came at last, after" else "shown after"} ${seconds(w)}")
    }

    /** The view leaves the screen. */
    fun gone() {
        val w = waiting ?: return
        waiting = null
        log("app picture ($name, ${w.size}, ${w.asked}): left after ${seconds(w)} without a picture")
    }

    private fun check(w: Waiting) {
        if (waiting !== w || w.black) return
        w.black = true
        log("app picture ($name, ${w.size}, ${w.asked}): BLACK, ${if (w.arrived) "a picture came but was not drawn" else "no picture"} for ${seconds(w)}, asking for one again")
        askAgain()
        later(GIVE_UP_MS) {
            // One that came and was not drawn is not the display's fault.
            if (waiting !== w || w.arrived || startedOver) return@later
            startedOver = true
            log("app picture ($name, ${w.size}, ${w.asked}): still BLACK after ${seconds(w)}, opening the app on a new display")
            startOver()
        }
    }

    private fun seconds(w: Waiting) = String.format(Locale.US, "%.2f s", (clock() - w.since) / 1000.0)

    companion object {
        /** A running app's picture comes within a few frames; the driver sees black meanwhile. */
        const val RUNNING_MS = 400L
        /** An Android Auto screen is built anew for another size, about half a second: asked again meanwhile it would start over. */
        const val REBUILDING_MS = 1_500L
        /** An app being started draws when it is ready: Waze takes some seconds. */
        const val STARTING_MS = 10_000L
        /** How long the picture asked for again may take: a display that works sends it within a few frames. */
        const val GIVE_UP_MS = 3_000L
    }
}
