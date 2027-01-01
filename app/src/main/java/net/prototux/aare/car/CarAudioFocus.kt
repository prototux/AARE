package net.prototux.aare.car

import android.util.Log
import net.prototux.aare.DiagLog
import net.prototux.aare.audio.CarAudioOut
import net.prototux.aare.link.CarFocus
import net.prototux.aare.link.CarSoundFocus
import net.prototux.aare.link.FocusRequest
import net.prototux.aare.link.FocusState

/**
 * The car's audio focus for AARE's two streams: music, full focus while it plays ([media]), and
 * navigation voice, a transient focus that ducks the car's other sound, then back to the music
 * ([guidance]). Takes the car's answers ([onCarFocus]) and asks again when it gives none. The media
 * pauses the car causes stay with the session.
 *
 * [car] takes the requests; [clock] is the [scheduler]'s (uptimeMillis on the main handler, in a session).
 */
internal class CarAudioFocus(
    private val car: CarSoundFocus,
    private val scheduler: Scheduler,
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
    @Volatile private var closed = false

    /**
     * Without an answer, ask again: once the same way, like Android Auto (which asks again after
     * 500 ms, up to 3 times), then releasing first. Some head units (a Jancar one) drop the answer
     * to a request made before their session is ready, and never answer a request that doesn't
     * change their state.
     */
    private val mediaRetry = FocusRetry()
    // Guards mediaRetry: requests come from the capture thread, answers from the AAP reader, checks on main.
    private val lock = Any()
    private val check = Runnable { checkMedia() }

    /** Music: full focus while it plays. */
    val media = object : CarAudioOut.Focus {
        override fun request(playing: Boolean) {
            synchronized(lock) {
                // Under the lock: a refusal is judged against it (onCarFocus).
                mediaPlaying = playing
                if (playing) mediaRetry.onRequested(clock()) else mediaRetry.onWithdrawn()
                scheduleCheck()
                if (playing) car.request(FocusRequest.MUSIC, afterSound = false)
                // Comes right after the stream's STOP: keep it behind STOP and the last data.
                else if (!guidancePlaying) car.request(FocusRequest.RELEASE, afterSound = true)
            }
        }
        override val granted: Boolean get() = mediaFocus
    }

    /** Navigation voice: transient focus that ducks the car's other sound, then back to the music if it plays. */
    val guidance = object : CarAudioOut.Focus {
        override fun request(playing: Boolean) {
            guidanceAnswered = false
            guidancePlaying = playing
            car.request(when {
                playing -> FocusRequest.PROMPT
                mediaPlaying -> FocusRequest.MUSIC
                else -> FocusRequest.RELEASE
            }, afterSound = !playing)
        }
        override val granted: Boolean get() = mediaFocus || guidanceFocusState || guidanceAnswered
    }

    /**
     * The car's word on focus, an answer or its own decision (radio, a call). [mediaOnGainTransient]:
     * the vehicles.json rule that a GAIN_TRANSIENT means music too. [askAgainWhenRefused]: the
     * vehicles.json rule that a LOSS answering the music's own request is a refusal for now.
     */
    fun onCarFocus(word: CarFocus, mediaOnGainTransient: Boolean, askAgainWhenRefused: Boolean = false) {
        val state = word.state
        val answersGuidance = !word.unsolicited && guidancePlaying
        val musicAllowed = mediaAllowed(state, gainTransientIsMedia(answersGuidance, quirk = mediaOnGainTransient))
        var refused = false
        var askAgain = false
        // Any word from the car ends the asking. Before mediaFocus changes, which a check reads.
        val asked = synchronized(lock) {
            // A plain LOSS answering the music's own pending request, still wanted: the car said no
            // for now. Not a LOSS nobody asked for (a car that leaves out "unsolicited"), nor the
            // answer to a rearm's RELEASE.
            refused = askAgainWhenRefused && !word.unsolicited && !guidancePlaying && mediaPlaying && mediaRetry.awaitingAnswer &&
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
        mediaFocus = musicAllowed
        guidanceFocusState = guidanceAllowed(state)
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

    /** The session ends: no more asking. */
    fun close() {
        closed = true
        scheduler.cancel(check)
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
