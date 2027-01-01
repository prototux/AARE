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

    /** The surfaces on screen, the latest last. */
    private val onScreen = ArrayList<Shown>()

    private class Shown(var number: Int, val onBack: (Int) -> Unit)

    /**
     * A surface comes on screen: its number, for the events about it. [onBack] is called with a new
     * one when the surface shown over it leaves first: the app's picture is this one's again.
     */
    @Synchronized
    fun show(onBack: (Int) -> Unit = {}): Int {
        send(LaunchEvent.SurfaceShown)
        onScreen += Shown(current.surface, onBack)
        return current.surface
    }

    /**
     * Whether surface [number] is the last one shown. Two screens of one app overlap while the car
     * fades from one to the other: what the outgoing one still says is not about the app any more.
     */
    @Synchronized
    fun isLatest(number: Int): Boolean = number == current.surface

    /**
     * Surface [number] leaves the screen: nothing, when the next one has taken its place already.
     * One that was still there under it takes the app over again (the driver went back before the
     * car's fade was over, which keeps the outgoing screen): the app would go on drawing into the
     * surface that left, and this one stay black.
     */
    fun hide(number: Int) {
        val under = synchronized(this) {
            val latest = isLatest(number)
            onScreen.removeAll { it.number == number }
            if (!latest) return
            val under = onScreen.lastOrNull()
            if (under == null) {
                send(LaunchEvent.SurfaceGone)
                return
            }
            send(LaunchEvent.SurfaceShown)
            under.number = current.surface
            under
        }
        under.onBack(under.number)
    }
}
