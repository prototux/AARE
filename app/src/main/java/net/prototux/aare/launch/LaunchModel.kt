package net.prototux.aare.launch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * A [LaunchState] the composition can read. Events come from the main thread and from the workers
 * that connect and start; only the main thread's change the state, a worker's just ask what to do.
 *
 * The composition sees [started], [phase] and [failure] alone: a surface coming or going changes
 * none of them, so it redraws nothing (but for the surface that comes after a failure).
 */
internal class LaunchModel {
    private var current = LaunchState()
    var started by mutableStateOf(current.started)
        private set
    var phase by mutableStateOf(current.phase)
        private set
    /** Why the app isn't there, while [phase] is [LaunchPhase.FAILED]. */
    var failure by mutableStateOf(current.failure)
        private set

    /** Takes [event] in, and gives what to do about it, in order. */
    @Synchronized
    fun send(event: LaunchEvent): List<LaunchEffect> {
        val (next, effects) = current.on(event)
        if (next != current) {
            current = next
            started = next.started
            phase = next.phase
            failure = next.failure
        }
        return effects
    }

    /** A surface comes on screen: its number, for the events about it. */
    @Synchronized
    fun show(): Int {
        send(LaunchEvent.SurfaceShown)
        return current.surface
    }

    /**
     * Whether surface [number] is the last one shown. Two screens of one app overlap while the car
     * fades from one to the other: what the outgoing one still says is not about the app any more.
     */
    @Synchronized
    fun isLatest(number: Int): Boolean = number == current.surface

    /** Surface [number] leaves the screen: nothing, when the next one has taken its place already. */
    @Synchronized
    fun hide(number: Int) {
        if (isLatest(number)) send(LaunchEvent.SurfaceGone)
    }
}
