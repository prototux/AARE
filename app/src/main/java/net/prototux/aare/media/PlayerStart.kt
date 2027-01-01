package net.prototux.aare.media

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import net.prototux.aare.DiagLog

/**
 * The driver's press on play with nothing loaded: a player whose process Android ended has no session to
 * press it on, and there is no connection either before its page was opened on this drive. The press did
 * nothing then. Now the app is started, which takes seconds, and plays only if that is still wanted
 * once it is there. Main thread.
 */
internal class PlayerStart(
    private val scope: CoroutineScope,
    private val playback: StateFlow<PlaybackInfo?>,
    private val startMs: Long = START_MS,
    private val log: (String) -> Unit = DiagLog::add,
) {
    private var job: Job? = null

    /** A player was asked for, and nothing plays yet. */
    val onItsWay: Boolean get() = job?.isActive == true

    /**
     * Has [packageName]'s app play once [connect] reached it. [mayPlay] is asked right before: it is still the
     * app wanted, and no call is on. Another press while it is on its way changes nothing.
     */
    fun start(packageName: String, connect: suspend () -> Boolean, mayPlay: () -> Boolean, play: () -> Unit) {
        if (onItsWay) return
        job = scope.launch {
            if (!connect()) {
                log("music: $packageName can't be reached, so it doesn't play")
                return@launch
            }
            if (playback.value?.playWanted == true || !mayPlay()) return@launch
            play()
            withTimeoutOrNull(startMs) { playback.first { it?.playWanted == true } }
        }
    }

    /** It is no longer wanted: the driver paused, or the car, a microphone or the end of the drive took the sound. */
    fun cancel() {
        job?.cancel()
    }

    private companion object {
        /** From the press to the first song: 1 to 2 s in YouTube Music on a Pixel. */
        const val START_MS = 8_000L
    }
}
