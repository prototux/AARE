package net.prototux.aare.carplay.accessory

import java.io.Closeable
import java.util.concurrent.CopyOnWriteArrayList
import net.prototux.aare.link.CarMediaDisplay
import net.prototux.aare.link.CarRouteDisplay
import net.prototux.aare.link.Guidance
import net.prototux.aare.link.RouteState
import net.prototux.aare.link.RouteStep
import net.prototux.aare.link.Track

/**
 * What plays on the phone and where it guides, for cars that show it themselves. The app's threads
 * write it, and each accessory link reads it when its car asks: some ask over Bluetooth, others inside the session.
 */
class PhoneNews {
    /** [number] is another for each track. */
    internal class Song(val number: Long, val track: Track, val playing: Boolean, val positionMs: Long, val app: String)

    /** [steps] by their number, which a step keeps for as long as it's ahead. */
    internal class Route(val state: RouteState, val guidance: Guidance?, val steps: Map<Int, RouteStep>, val arrivalAtMs: Long?)

    @Volatile internal var song: Song? = null
        private set
    @Volatile internal var route: Route? = null
        private set
    private var lastStep = -1
    private val readers = CopyOnWriteArrayList<() -> Unit>()

    /** [onNews] is called on the app's threads, so it mustn't wait for anything. */
    internal fun listen(onNews: () -> Unit): Closeable { readers += onNews; return Closeable { readers -= onNews } }

    private fun tell() = readers.forEach { it() }

    val media = object : CarMediaDisplay {
        override fun track(track: Track) {
            val isFirst = song == null
            synchronized(readers) { song = song.let { Song((it?.number ?: 0) + 1, track, it?.playing ?: false, 0, it?.app.orEmpty()) } }
            // Whether it plays comes right after.
            if (!isFirst) tell()
        }

        override fun playback(playing: Boolean, positionMillis: Long, app: String) {
            synchronized(readers) { song = song?.run { Song(number, track, playing, positionMillis.coerceAtLeast(0), app) } }
            tell()
        }
    }

    val guidance = object : CarRouteDisplay {
        /** The car draws the turns itself. */
        override val picture get() = null

        override fun state(state: RouteState) {
            synchronized(readers) { route = route.let { if (state == RouteState.ENDED) Route(state, null, emptyMap(), null) else Route(state, it?.guidance, it?.steps.orEmpty(), it?.arrivalAtMs) } }
            tell()
        }

        override fun show(guidance: Guidance) {
            synchronized(readers) {
                val before = route?.steps.orEmpty().entries.toMutableList()
                val steps = guidance.steps.associateBy { step ->
                    before.indexOfFirst { it.value.turn == step.turn && it.value.road == step.road }.takeIf { it >= 0 }?.let { before.removeAt(it).key }
                        ?: ((lastStep + 1) and 0xFFFF).also { lastStep = it }
                }
                val left = guidance.toDestinations.lastOrNull()
                route = Route(route?.state?.takeIf { it != RouteState.ENDED } ?: RouteState.GUIDING, guidance, steps,
                    left?.arrivalAtMillis ?: left?.seconds?.let { System.currentTimeMillis() + it * 1000 })
            }
            tell()
        }
    }
}
