package net.prototux.aare.media

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The song to show while a player goes from one to the next, so that the card changes once.
 *
 * Players tell the new one in parts: YouTube Music its name first, then who it is by, and its cover 0.3 s later. Shown
 * as they come, the old cover gave way to a gray note, and that to the new cover. So the song before stays until the new
 * one has what that one had, but no longer than [MAX_MS]. Not until its album is known: that is the last to come, up to
 * 1.3 s after the name, and only adds to the line of the artist.
 *
 * And it says that it paused, for a second, between the two: the button turned to "play" and back. After [skipped] the
 * music counts as playing on until it does, but no longer than [SKIP_MS].
 *
 * [again] is called when such a time is over, to ask once more. Main thread.
 */
internal class WholeSong(
    private val scope: CoroutineScope,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val again: () -> Unit,
) {
    private var shown: PlaybackInfo? = null
    /** Since when the song before is shown in the place of another; null: it isn't. */
    private var since: Long? = null
    /** Until when a pause is the player's own, between two songs; null: it is a pause. */
    private var skipping: Long? = null
    private var between = false
    private var timer: Job? = null

    /** The player was asked for another song. Paused, it may stay so. */
    fun skipped() {
        if (shown?.playWanted != true) return
        skipping = clock() + SKIP_MS
        between = false
    }

    /** The user paused, or let it play. */
    fun asked() { skipping = null }

    /** What to show now that the player says [told]. */
    fun of(told: PlaybackInfo?): PlaybackInfo? {
        timer?.cancel()
        val now = clock()
        val wanted = told != null && goesOn(told, now)
        val before = shown
        val began = since ?: now
        val waits = before != null && told != null && told.title != before.title && lacks(told, before) && now - began < MAX_MS
        // Counted from the first change on: skipping through several songs doesn't add up.
        since = if (waits) began else null
        val next = listOfNotNull(since?.let { it + MAX_MS }, skipping?.takeIf { between }).minOrNull()
        if (next != null) timer = scope.launch { delay(next - now); again() }
        shown = when {
            told == null -> null
            waits -> before!!.copy(playing = told.playing, playWanted = wanted)
            wanted != told.playWanted -> told.copy(playWanted = wanted)
            else -> told
        }
        return shown
    }

    /** Whether the music plays or will in a moment. */
    private fun goesOn(told: PlaybackInfo, now: Long): Boolean {
        val until = skipping ?: return told.playWanted
        if (now >= until || (told.playWanted && between)) skipping = null
        else if (!told.playWanted) between = true
        return told.playWanted || skipping != null
    }

    companion object {
        /** In two drives the last part came after 0.06 to 0.87 s, mostly 0.3. */
        const val MAX_MS = 1_000L

        /** From the press on: it paused after 0.3 s and played again after 1.3. */
        const val SKIP_MS = 3_000L

        /** Whether [told] still lacks something that the song [before] had. */
        private fun lacks(told: PlaybackInfo, before: PlaybackInfo): Boolean =
            (before.art != null && told.art == null) ||
                (before.artist.isNotBlank() && told.artist.isBlank()) ||
                (before.durationMs > 0 && told.durationMs <= 0)
    }
}
