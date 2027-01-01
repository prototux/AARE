package net.prototux.aare.media

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import net.prototux.aare.DiagLog

/**
 * The driver's press on play, made once more when the player took it and stayed paused.
 *
 * YouTube Music did so after six hours without playing: it got its last song back, said "paused", and
 * only the driver's second press, 3.8 s later, made it play. Play is no toggle: a player that was about
 * to start anyway isn't stopped by the second one. Main thread.
 *
 * Only for a press: what AARE plays again by itself, after a call or a prompt, is asked for once. And
 * not when something else has the sound by then ([mayAsk]), or wanted it meanwhile ([cancel]).
 */
internal class PlayPress(
    private val scope: CoroutineScope,
    /** Asked right before the second time: nothing else plays, and no call is on. */
    private val mayAsk: () -> Boolean,
    private val waitMs: Long = WAIT_MS,
    private val log: (String) -> Unit = DiagLog::add,
) {
    private var job: Job? = null

    /** [packageName]'s player was asked to play, and tells its [state]: [again] asks it once more, should it stay paused. */
    fun pressed(packageName: String, state: StateFlow<SourceState>, again: () -> Unit) {
        job?.cancel()
        job = scope.launch {
            val answered = withTimeoutOrNull(waitMs) { state.first { it.info?.playWanted == true } }
            val now = state.value
            // One that says what is wrong ("sign in") has answered as well, and one with nothing loaded has nothing to play.
            if (answered != null || now.info == null || now.error != null || !mayAsk()) return@launch
            log("music: $packageName took the press and stayed paused, asked to play once more")
            again()
        }
    }

    /** The press no longer counts: the driver paused, or the car, a microphone or the end of the drive took the sound. */
    fun cancel() {
        job?.cancel()
    }

    private companion object {
        /** On the road a player that heard the press played, or said that it loads, within a second. */
        const val WAIT_MS = 1_500L
    }
}
