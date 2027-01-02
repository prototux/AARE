package net.prototux.aare.car

import android.util.Log
import net.prototux.aare.DiagLog
import net.prototux.aare.audio.CarAudioOut
import net.prototux.aare.link.CarFocus
import net.prototux.aare.link.CarSoundFocus
import net.prototux.aare.link.FocusRequest
import net.prototux.aare.link.FocusState

/**
 * The car's audio focus for AARE's two streams: music, full focus while it plays and through a
 * silence ([media]), and navigation voice, a transient focus that ducks the car's other sound, then
 * back to the music ([guidance]), unless the music's own focus covers it. Takes the car's answers
 * ([onCarFocus]) and asks again when it gives none. The media pauses the car causes stay with the session.
 *
 * [car] takes the requests; [clock] is the [scheduler]'s (uptimeMillis on the main handler, in a session).
 */
internal class CarAudioFocus(
    private val car: CarSoundFocus,
    private val scheduler: Scheduler,
    /** How long the focus stays with the music once its stream has closed (see [keepMs]). 0: not at all. */
    private val keepMusicMs: () -> Long,
    /** The vehicles.json rule `askFocusForPrompts`: a prompt asks even while the music has the car's focus. */
    private val alwaysAskForPrompts: () -> Boolean,
    private val clock: () -> Long,
) {
    /** Runs a task at a time of [clock], or cancels it: the session's main handler. */
    interface Scheduler {
        fun at(timeMs: Long, task: Runnable)
        fun cancel(task: Runnable)
    }

    /** The car lets music play. */
    @Volatile var mediaFocus = false
        private set
    /** The car lets navigation voice play (but not music). */
    @Volatile private var guidanceFocusState = false
    /**
     * The car answered our own guidance request. Some head units (Ford SYNC) answer the transient
     * may-duck request with a plain LOSS: the music lost focus so the prompt can play. Taken as
     * a grant for the guidance channel, or the prompt waits for a GAIN that never comes.
     */
    @Volatile private var guidanceAnswered = false
    @Volatile private var mediaPlaying = false
    @Volatile private var guidancePlaying = false
    /** The prompt that plays asked the car for its focus: an answer is its own, and there is something to hand back at its end. */
    @Volatile private var promptAsked = false
    /** A prompt plays on the music's own focus: the car wasn't told, so it lowers nothing for it. */
    val promptOverMusic: Boolean get() = guidancePlaying && !promptAsked
    @Volatile private var closed = false

    /**
     * Without an answer, ask again: once the same way, like Android Auto (which asks again after
     * 500 ms, up to 3 times), then releasing first. Some head units (a Jancar one) drop the answer
     * to a request made before their session is ready, and never answer a request that doesn't
     * change their state.
     */
    private val mediaRetry = FocusRetry()
    /** The music asked for the focus and hasn't given it back since. */
    private var musicHeld = false
    /** The car's last word was a full GAIN: enough for a prompt too. */
    private var fullGain = false
    /** When the focus of music that went silent goes back to the car; null while it plays, or has none. */
    private var giveBackAtMs: Long? = null
    // Guards what is above: requests come from the capture threads, answers from the AAP reader, checks on main.
    private val lock = Any()
    private val check = Runnable { checkMedia() }
    private val keepOver = Runnable { synchronized(lock) { giveBackWhenDue() } }

    /** Music: full focus while it plays, kept through a silence for [keepMusicMs]. */
    val media = object : CarAudioOut.Focus {
        override fun request(playing: Boolean) {
            synchronized(lock) {
                // Under the lock: a refusal is judged against it (onCarFocus).
                mediaPlaying = playing
                if (playing) musicStarts() else musicEnds()
            }
        }
        override val granted: Boolean get() = mediaFocus
    }

    /** With [lock] held. */
    private fun musicStarts() {
        dropGiveBack()
        if (musicHeld && mediaFocus) {
            DiagLog.add("audio focus: kept since the last stream, not asked again")
            return
        }
        musicHeld = true
        mediaRetry.onRequested(clock())
        scheduleCheck()
        car.request(FocusRequest.MUSIC, afterSound = false)
    }

    /** With [lock] held. */
    private fun musicEnds() {
        mediaRetry.onWithdrawn()
        scheduleCheck()
        // Only what the car lets it have: after the car took the sound, or without an answer, it goes back at once.
        val keep = if (mediaFocus && !closed) keepMusicMs() else 0L
        // A prompt on the music's focus needs it to its end, whatever the time to keep it.
        if (keep > 0 || promptOverMusic) giveBackIn(keep)
        else if (!guidancePlaying) giveBack()
    }

    /**
     * Navigation voice: transient focus that ducks the car's other sound, then back to the music if it
     * plays. Nothing is asked while the music has the car's full focus: many cars answer with a word
     * that stops the music for the whole prompt, which the phone only lowers.
     */
    val guidance = object : CarAudioOut.Focus {
        override fun request(playing: Boolean) {
            synchronized(lock) {
                guidanceAnswered = false
                // Ahead of guidancePlaying: promptOverMusic is read on the music's thread.
                if (playing) promptAsked = alwaysAskForPrompts() || !(musicHeld && fullGain)
                guidancePlaying = playing
                if (playing) promptStarts() else promptEnds()
            }
        }
        override val granted: Boolean get() = mediaFocus || guidanceFocusState || guidanceAnswered
    }

    /** With [lock] held. */
    private fun promptStarts() {
        if (promptAsked) car.request(FocusRequest.PROMPT, afterSound = false)
        else DiagLog.add("guidance focus: not asked, the music has the car's")
    }

    /** With [lock] held. */
    private fun promptEnds() {
        when {
            !promptAsked -> giveBackWhenDue()
            mediaPlaying -> car.request(FocusRequest.MUSIC, afterSound = true)
            else -> giveBack()
        }
    }

    /** With [lock] held, like the next three. */
    private fun giveBackIn(ms: Long) {
        dropGiveBack()
        val at = clock() + ms
        giveBackAtMs = at
        scheduler.at(at, keepOver)
    }

    private fun dropGiveBack() {
        giveBackAtMs = null
        scheduler.cancel(keepOver)
    }

    /** Silent for long enough: the car can have its own sound back. Not during a prompt, whose end looks again. */
    private fun giveBackWhenDue() {
        val at = giveBackAtMs ?: return
        if (clock() < at || guidancePlaying) return
        DiagLog.add("audio focus: no music any more, given back to the car")
        giveBack()
    }

    /** Comes right after a stream's STOP: kept behind STOP and the last data. */
    private fun giveBack() {
        dropGiveBack()
        musicHeld = false
        car.request(FocusRequest.RELEASE, afterSound = true)
    }

    /** Nothing plays the phone's music to the car any more: a focus kept for the next song goes back now. */
    fun stopKeeping() {
        synchronized(lock) {
            if (giveBackAtMs == null) return
            giveBackIn(0)
            giveBackWhenDue()
        }
    }

    /**
     * The car's word on focus, an answer or its own decision (radio, a call). [mediaOnGainTransient]:
     * the vehicles.json rule that a GAIN_TRANSIENT means music too. [askAgainWhenRefused]: the
     * vehicles.json rule that a LOSS answering the music's own request is a refusal for now.
     */
    fun onCarFocus(word: CarFocus, mediaOnGainTransient: Boolean, askAgainWhenRefused: Boolean = false) {
        val state = word.state
        val answersGuidance = !word.unsolicited && guidancePlaying && promptAsked
        val musicAllowed = mediaAllowed(state, gainTransientIsMedia(answersGuidance, quirk = mediaOnGainTransient))
        var refused = false
        var askAgain = false
        // Any word from the car ends the asking. Before mediaFocus changes, which a check reads.
        val asked = synchronized(lock) {
            // A plain LOSS answering the music's own pending request, still wanted: the car said no
            // for now. Not a LOSS nobody asked for (a car that leaves out "unsolicited"), nor the
            // answer to a rearm's RELEASE.
            refused = askAgainWhenRefused && !word.unsolicited && !answersGuidance && mediaPlaying && mediaRetry.awaitingAnswer &&
                state == FocusState.LOSS && !mediaRetry.takeRearmRelease()
            mediaRetry.onAnswered().also {
                if (refused) askAgain = mediaRetry.onRefused(clock())
                if (musicAllowed) mediaRetry.onGranted()
                scheduleCheck()
            }
        }
        if (asked != null) DiagLog.add("audio focus: the car answered after $asked asks")
        if (refused) DiagLog.add(if (askAgain) "audio focus: the car refused the music, asking again shortly" else "audio focus: the car refused the music again, not asking any more")
        if (answersGuidance) {
            // A call or the car's own source taking over arrives as LOSS_TRANSIENT: not a grant.
            guidanceAnswered = state != FocusState.LOSS_TRANSIENT
            DiagLog.add("guidance focus: car answered $state")
        } else DiagLog.add("audio focus: car ${if (word.unsolicited) "says" else "answered"} $state")
        synchronized(lock) {
            mediaFocus = musicAllowed
            fullGain = state == FocusState.GAIN
            guidanceFocusState = guidanceAllowed(state)
            if (!musicAllowed && !answersGuidance) musicTaken()
        }
    }

    /**
     * The car has the sound for itself now: silent music keeps nothing of it, and a prompt that played
     * on the music's focus asks for its own, like any prompt without music. With [lock] held.
     */
    private fun musicTaken() {
        if (promptOverMusic) {
            promptAsked = true
            car.request(FocusRequest.PROMPT, afterSound = false)
        } else if (giveBackAtMs != null && !guidancePlaying) giveBack()
    }

    /**
     * The phone's call ended: the car took the media focus for it and doesn't hand it back by
     * itself, so it is asked again, releasing first as a retry does.
     */
    fun askAgainAfterCall() = synchronized(lock) {
        DiagLog.add("audio focus: asking again after the phone's call")
        mediaRetry.onRequested(clock(), withRelease = true)
        scheduleCheck()
        car.request(FocusRequest.RELEASE, afterSound = true)
        car.request(FocusRequest.MUSIC, afterSound = true)
    }

    /** The session ends: no more asking, and nothing is kept. */
    fun close() {
        closed = true
        scheduler.cancel(check)
        stopKeeping()
    }

    /** With [lock] held. */
    private fun scheduleCheck() {
        scheduler.cancel(check)
        mediaRetry.nextCheckAtMs()?.let { scheduler.at(it, check) }
    }

    private fun checkMedia() {
        if (closed) return
        val action = synchronized(lock) {
            val now = clock()
            // Kept from before: the request changed nothing, so the car may not answer it.
            if (mediaFocus) mediaRetry.onAnswered()
            // Not over a prompt: when it ends, guidance asks for the music's focus again itself.
            val step = if (guidancePlaying) {
                mediaRetry.postpone(now)
                FocusRetry.Action.None
            } else mediaRetry.due(now)
            // Gains behind the sound too, as the release: one that isn't could overtake a release still queued.
            when (step) {
                FocusRetry.Action.Ask -> car.request(FocusRequest.MUSIC, afterSound = true)
                FocusRetry.Action.Rearm -> {
                    car.request(FocusRequest.RELEASE, afterSound = true)
                    car.request(FocusRequest.MUSIC, afterSound = true)
                }
                else -> {}
            }
            scheduleCheck()
            step
        }
        if (action is FocusRetry.Action.GiveUp) {
            val line = "audio focus: the car never answered (asked ${action.asked} times)"
            Log.w(TAG, line)
            DiagLog.add(line)
        }
    }

    companion object {
        private const val TAG = "AareAudioFocus"

        /**
         * Seconds without music after which the car gets its focus back, for every car whose vehicles.json
         * rule doesn't say (`keepMusicFocusSeconds`). 0: at once, with the end of the music's stream.
         */
        const val KEEP_MUSIC_SECONDS = 30

        /** How long the focus outlives the music's stream, which itself closes after [silenceMs] without sound. */
        fun keepMs(seconds: Int?, silenceMs: Long): Long = ((seconds ?: KEEP_MUSIC_SECONDS) * 1_000L - silenceMs).coerceAtLeast(0L)

        /** Whether the car's focus [state] lets music play. */
        fun mediaAllowed(state: FocusState, gainTransientIsMedia: Boolean): Boolean = when (state) {
            FocusState.GAIN, FocusState.GAIN_MEDIA_ONLY,
            FocusState.LOSS_TRANSIENT_CAN_DUCK -> true
            FocusState.GAIN_TRANSIENT -> gainTransientIsMedia
            else -> false
        }

        /**
         * Whether a GAIN_TRANSIENT lets music play. Answering our music's own request, or said by
         * the car on its own, it does, as before. Answering a navigation prompt's request it is for
         * navigation voice: the music waits until the prompt is over, unless a vehicles.json rule
         * ([quirk]) says the head unit means music too.
         */
        fun gainTransientIsMedia(answersGuidance: Boolean, quirk: Boolean): Boolean = quirk || !answersGuidance

        /** Whether the car's focus [state] lets navigation voice play (besides [mediaAllowed]). */
        fun guidanceAllowed(state: FocusState): Boolean = when (state) {
            FocusState.GAIN_TRANSIENT_GUIDANCE_ONLY, FocusState.GAIN_TRANSIENT,
            FocusState.LOSS_TRANSIENT_CAN_DUCK -> true
            else -> false
        }
    }
}
