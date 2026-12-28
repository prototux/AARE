package net.prototux.aare.media

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import net.prototux.aare.DiagLog

/**
 * Play, asked for once more when the player took the press and stayed paused.
 *
 * YouTube Music did so after six hours without playing: it got its last song back, said "paused", and
 * only the driver's second press, 3.8 s later, made it play. Play is no toggle: a player that was about
 * to start anyway isn't stopped by the second one. Main thread.
 */
internal class PlayPress(
    private val scope: CoroutineScope,
    private val packageName: String,
    private val state: StateFlow<SourceState>,
    private val waitMs: Long = WAIT_MS,
    private val log: (String) -> Unit = DiagLog::add,
) {
    private var job: Job? = null

    /** [ask]s the player to play. */
    fun play(ask: () -> Unit) {
        job?.cancel()
        ask()
        job = scope.launch {
            val answered = withTimeoutOrNull(waitMs) { state.first { it.info?.playWanted == true } }
            val now = state.value
            // One that says what is wrong ("sign in") has answered as well, and one with nothing loaded has nothing to play.
            if (answered != null || now.info == null || now.error != null) return@launch
            log("music: $packageName took the press and stayed paused, asked to play once more")
            ask()
        }
    }

    /** It is to pause, or it is gone. */
    fun cancel() {
        job?.cancel()
    }

    private companion object {
        /** On the road a player that heard the press played, or said that it loads, within a second. */
        const val WAIT_MS = 1_500L
    }
}
