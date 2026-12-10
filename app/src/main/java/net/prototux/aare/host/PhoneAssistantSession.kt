package net.prototux.aare.host

import android.media.AudioAttributes

/**
 * When a phone assistant's session (one opened on the phone by the voice button, see
 * [PhoneAssistantController]) is over, from what the phone's audio says: the assistant records
 * while it listens and plays with the assistant usage while it speaks. Pure, so it is tested on the
 * JVM; the controller feeds it and acts on [end].
 *
 * It ends when:
 * - after it spoke, it has neither recorded nor spoken for [quietMs] (a moment's break, such as a
 *   recording moved to the car's microphone, doesn't count);
 * - after it listened without speaking yet, nothing came for [answerWaitMs] (the answer is being
 *   looked up, or the assistant answers on its screen only);
 * - nothing at all came for [idleMs] from the start (it never opened, or this phone can't tell);
 * - it has run for [maxMs] in all, whatever happens;
 * - the driver stopped it ([stop]) or the car went ([disconnect]).
 *
 * Speech counts only once it has listened: until then what plays is more likely the music or a
 * podcast still fading out as the focus is taken (some assistants speak with the media usage),
 * which would otherwise end the session before the assistant even opened.
 *
 * Not thread-safe: one thread drives it. Times are any monotonic clock, in ms.
 */
class PhoneAssistantSession(
    private val quietMs: Long = QUIET_MS,
    private val answerWaitMs: Long = ANSWER_WAIT_MS,
    private val idleMs: Long = IDLE_MS,
    private val maxMs: Long = MAX_MS,
) {
    enum class State {
        /** Opened, nothing heard from it yet. */
        OPENING,
        LISTENING,
        SPEAKING,
        /** Between the two (looking the answer up), or after an answer, before it ends. */
        WAITING,
        ENDED,
    }

    enum class End { QUIET, IDLE, MAX, STOPPED, DISCONNECTED }

    var state = State.ENDED
        private set
    /** Why it ended, or null while it runs (or before [start]). */
    var end: End? = null
        private set

    private var startedAt = 0L
    private var recording = false
    /** Speech plays, the assistant's or not ([speaking] says whether it counts). */
    private var speech = false
    /** It recorded since [start]: speech counts from then on. */
    private var listened = false
    private val speaking: Boolean get() = speech && listened
    /** It recorded or spoke at least once since [start]. */
    private var heardFrom = false
    /** It spoke since it last started listening: the answer came. */
    private var answered = false
    /** When it last stopped both recording and speaking, or -1 while it does either. */
    private var quietSince = -1L

    val running: Boolean get() = state != State.ENDED

    /** A session starts (or starts again: the voice button asked again), at [now]. */
    fun start(now: Long) {
        startedAt = now
        recording = false
        speech = false
        listened = false
        heardFrom = false
        answered = false
        quietSince = -1
        end = null
        state = State.OPENING
    }

    /** The assistant records (listens) or stopped. */
    fun onRecording(on: Boolean, now: Long): State {
        if (!running) return state
        if (on && !recording) answered = false
        if (on) listened = true
        recording = on
        return changed(now)
    }

    /** The assistant plays its voice or stopped. */
    fun onSpeaking(on: Boolean, now: Long): State {
        if (!running) return state
        speech = on
        if (speaking) answered = true
        return changed(now)
    }

    private fun changed(now: Long): State {
        if (recording || speaking) {
            heardFrom = true
            quietSince = -1
        } else if (heardFrom && quietSince < 0) {
            quietSince = now
        }
        state = when {
            speaking -> State.SPEAKING
            recording -> State.LISTENING
            heardFrom -> State.WAITING
            else -> State.OPENING
        }
        return onTick(now)
    }

    /** When [onTick] should run next, or -1 once ended. */
    fun nextTick(): Long {
        if (!running) return -1
        val max = startedAt + maxMs
        val due = when {
            recording || speaking -> max
            !heardFrom -> startedAt + idleMs
            else -> quietSince + if (answered) quietMs else answerWaitMs
        }
        return minOf(due, max)
    }

    /** Time passed: ends it when a limit is reached. */
    fun onTick(now: Long): State {
        if (!running) return state
        when {
            now - startedAt >= maxMs -> finish(End.MAX)
            recording || speaking -> Unit
            !heardFrom -> if (now - startedAt >= idleMs) finish(End.IDLE)
            now >= nextTick() -> finish(End.QUIET)
        }
        return state
    }

    /** The driver stopped it (the bar's stop, Back, or the voice button). */
    fun stop() { if (running) finish(End.STOPPED) }

    /** The car disconnected, or the car screen went. */
    fun disconnect() { if (running) finish(End.DISCONNECTED) }

    private fun finish(why: End) {
        end = why
        state = State.ENDED
    }

    companion object {
        const val QUIET_MS = 1_500L
        const val ANSWER_WAIT_MS = 6_000L
        const val IDLE_MS = 30_000L
        const val MAX_MS = 120_000L

        /**
         * A playing stream is the assistant's voice: the assistant usage, or speech that isn't
         * navigation voice or a call (some assistants speak through the plain text-to-speech
         * engine, as media with the speech content type). The music itself is paused meanwhile.
         */
        fun isAssistantSpeech(usage: Int, contentType: Int): Boolean = when (usage) {
            AudioAttributes.USAGE_ASSISTANT -> true
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE,
            AudioAttributes.USAGE_VOICE_COMMUNICATION,
            AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING,
            AudioAttributes.USAGE_NOTIFICATION_RINGTONE -> false
            else -> contentType == AudioAttributes.CONTENT_TYPE_SPEECH
        }
    }
}
