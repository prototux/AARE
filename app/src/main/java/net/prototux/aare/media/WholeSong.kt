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
 * one has what that one had, but no longer than [ASKED_MS] after a press, and [MAX_MS] when it came by itself: nobody
 * waits for that one. Not until its album is known: that is the last to come, up to 1.3 s after the name, and only adds
 * to the line of the artist. With the album the cover may go once more, for a moment: that one stays too.
 *
 * And it says that it paused, for a second, between the two: the button turned to "play" and back. After [skipped] the
 * music counts as playing on until it does, but no longer than [SKIP_MS]. Where one song ends and the next begins by
 * itself it is paused for some milliseconds only: a pause nobody asked for here is shown once it lasted [BLINK_MS].
 *
 * [again] is called when such a time is over, to ask once more. Main thread.
 */
internal class WholeSong(
    private val scope: CoroutineScope,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val again: () -> Unit,
) {
    private var shown: PlaybackInfo? = null
    /** Until when the song before, or its cover, is shown in the place of what is told; null: it isn't. */
    private var waiting: Long? = null
    /** Until when a pause is the player's own, between two songs; null: it is a pause. */
    private var skipping: Long? = null
    private var between = false
    /** When another song was last asked for, and when a pause or to play. */
    private var skippedAt: Long? = null
    private var askedAt: Long? = null
    private var timer: Job? = null

    /** The player was asked for another song. Paused, it may stay so. */
    fun skipped() {
        val now = clock()
        // One that came by itself is still on its way: the press is what counts now.
        if (!recent(skippedAt, now)) waiting = waiting?.coerceAtMost(now + ASKED_MS)
        skippedAt = now
        if (shown?.playWanted != true) return
        skipping = now + SKIP_MS
        between = false
    }

    /** The user paused, or let it play. */
    fun asked() {
        skipping = null
        askedAt = clock()
    }

    /** What to show now that the player says [told]. */
    fun of(told: PlaybackInfo?): PlaybackInfo? {
        timer?.cancel()
        val now = clock()
        val before = shown
        // A player that is gone has no pause to cover any more.
        if (told == null) skipping = null
        val wanted = told != null && goesOn(told, before, now)
        val another = before != null && told != null && told.title != before.title
        val lacks = before != null && told != null && if (another) lacks(told, before) else lostCover(told, before)
        // Counted from the first change on: skipping through several songs doesn't add up.
        val until = waiting ?: (now + if (recent(skippedAt, now)) ASKED_MS else MAX_MS)
        val waits = lacks && now < until
        waiting = if (waits) until else null
        // Only a time still to come: asked about one that is over, the answer would be the same, again and again.
        val next = listOfNotNull(waiting, skipping?.takeIf { between }).filter { it > now }.minOrNull()
        if (next != null) timer = scope.launch { delay(next - now); again() }
        val song = when {
            told == null -> null
            !waits -> told
            another -> before!!.copy(playing = told.playing)
            else -> told.copy(art = before!!.art)
        }
        shown = if (song == null || song.playWanted == wanted) song else song.copy(playWanted = wanted)
        return shown
    }

    /** Whether the music plays or will in a moment. */
    private fun goesOn(told: PlaybackInfo, before: PlaybackInfo?, now: Long): Boolean {
        if (skipping == null && !told.playWanted && before?.playWanted == true && !recent(askedAt, now)) {
            skipping = now + BLINK_MS
            between = true
        }
        val until = skipping ?: return told.playWanted
        if (now >= until || (told.playWanted && between)) skipping = null
        else if (!told.playWanted) between = true
        return told.playWanted || skipping != null
    }

    companion object {
        /** After a press the last part came after 0.06 to 0.87 s in two drives, mostly 0.3. */
        const val ASKED_MS = 1_000L

        /** By itself, with the phone locked, the cover took up to 2.9 s. */
        const val MAX_MS = 3_500L

        /** From the press on: it paused after 0.3 s and played again after 1.3. */
        const val SKIP_MS = 3_000L

        /** Between two songs it was paused for 2 to 13 ms. */
        const val BLINK_MS = 300L

        /** Whether a press [at] some time is still what the player answers to. */
        private fun recent(at: Long?, now: Long) = at != null && now - at < SKIP_MS

        /** Whether [told] still lacks something that the song [before] had. */
        private fun lacks(told: PlaybackInfo, before: PlaybackInfo): Boolean =
            (before.art != null && told.art == null) ||
                (before.artist.isNotBlank() && told.artist.isBlank()) ||
                (before.durationMs > 0 && told.durationMs <= 0)

        /** Whether [told], of the same name as [before], is without its cover. */
        private fun lostCover(told: PlaybackInfo, before: PlaybackInfo): Boolean =
            before.art != null && told.art == null && told.artist == before.artist
    }
}
