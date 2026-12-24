package net.prototux.aare.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import net.prototux.aare.DiagLog

/**
 * Samsung pauses apps that aren't on screen for about a second while it plays its unlock, app
 * launch and notification shade animations, AARE with them: nothing reaches the car for that second
 * and the sound skips. It spares apps that are playing sound, but only while they do (a short pulse
 * every 2 minutes didn't help), so while AARE feeds the car sound ([sounding]: music or a navigation
 * prompt), it plays near-silence the whole time, and stops as soon as the car's streams close.
 *
 * The track loops inside the audio server, so it keeps playing while AARE itself is paused. It asks
 * for no audio focus (the music app keeps playing) and can be captured, so [PhoneMute] doesn't take
 * it for an app refusing capture ([PhoneMute.blocksCapture]). Its samples are ±1 at the highest
 * frequency the track can carry: far below hearing, and under [CarAudioOut]'s silence threshold, so
 * it never opens a car stream by itself.
 *
 * It starts when a car stream does ([soundChanged]). While it plays, a check every [CHECK_MS] sees
 * that the audio server really plays it, and replaces it if not. All on one thread.
 *
 * On by itself on Samsung phones only ([byDefault]); the "Car quirks" page turns it on or off on
 * any phone ([net.prototux.aare.car.VehicleOverride.keepAwakeSound]).
 */
class UnlockFreezeGuard internal constructor(
    private val later: (Runnable, Long) -> Unit,
    private val cancel: (Runnable) -> Unit,
    private val clock: () -> Long,
    /** Starts a new track, or throws. */
    private val newTrack: () -> Track,
    private val sounding: () -> Boolean,
) {
    constructor(handler: Handler, sounding: () -> Boolean) : this(
        later = { r, ms -> handler.postDelayed(r, ms) },
        cancel = { handler.removeCallbacks(it) },
        clock = SystemClock::elapsedRealtime,
        newTrack = ::NearSilence,
        sounding = sounding,
    )

    /** A looping track that has started. */
    internal interface Track {
        /** Frames played so far: moves as long as the audio server plays it. */
        val position: Int
        fun release()
    }

    private var running = false
    private var track: Track? = null
    private var startedAt = 0L
    private var lastPosition = 0
    /** Checks in a row that found [track] where the one before left it. */
    private var stuck = 0
    /** Tracks in a row that didn't start or stopped playing, and when to try the next one. */
    private var failures = 0
    private var retryAt = 0L

    /** The near-silence is playing: one of the phone's active players is AARE's own. */
    internal val playing: Boolean get() = track != null

    private val check = Runnable {
        if (running) { checkTrack(); update() }
    }

    /** Starts watching the car's streams. */
    fun start() {
        if (running) return
        running = true
        failures = 0
        retryAt = 0L
        update()
    }

    fun stop() {
        if (!running) return
        running = false
        cancel(check)
        release()
    }

    /** A car stream opened or closed ([CarAudioOut.isPlaying]). */
    fun soundChanged() { if (running) update() }

    private fun update() {
        cancel(check)
        // The next stream tries at once: what refused the last track may be over.
        if (!sounding()) { release(); retryAt = 0L; return }
        if (track == null && clock() >= retryAt) play()
        later(check, CHECK_MS)
    }

    private fun play() {
        try {
            track = newTrack()
            startedAt = clock()
            lastPosition = 0
            stuck = 0
            DiagLog.add("car audio: near-silence on, so the phone doesn't pause AARE")
        } catch (e: Exception) {
            failed("can't play: ${e.message}")
        }
    }

    private fun checkTrack() {
        val t = track ?: return
        val position = runCatching { t.position }.getOrDefault(lastPosition)
        if (position != lastPosition) { lastPosition = position; stuck = 0; failures = 0; return }
        if (++stuck < STUCK_CHECKS) return
        release()
        failed("stopped playing")
    }

    /** Tries again after a wait that grows, and logs only the first of a row: a phone that refuses it keeps refusing it. */
    private fun failed(why: String) {
        retryAt = clock() + RETRY_MS[minOf(failures, RETRY_MS.size - 1)]
        if (failures++ == 0) DiagLog.add("car audio: the near-silence track $why; trying again")
    }

    private fun release() {
        val t = track ?: return
        track = null
        t.release()
        DiagLog.add("car audio: near-silence off after ${(clock() - startedAt) / 1000} s")
    }

    private class NearSilence : Track {
        private val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_UNKNOWN)
                .build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()

        init {
            try {
                // These report most errors by what they return.
                val written = track.write(samples, 0, samples.size)
                check(written == samples.size) { "write returned $written" }
                val looped = track.setLoopPoints(0, samples.size, -1)
                check(looped == AudioTrack.SUCCESS) { "setLoopPoints returned $looped" }
                track.play()
            } catch (e: Exception) { track.release(); throw e }
        }

        override val position: Int get() = track.playbackHeadPosition

        override fun release() {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    companion object {
        const val CHECK_MS = 1_000L
        /** A track that hasn't moved for this many checks is dead: one alone can be the sound changing outputs. */
        internal const val STUCK_CHECKS = 2
        /** Wait before each new try in a row of failures; the last one repeats. */
        internal val RETRY_MS = longArrayOf(0L, 5_000L, 30_000L)
        /** Length of the looped buffer. Each loop's end wakes AARE briefly, so not too short. */
        const val LOOP_MS = 2_000L
        private const val RATE = 48_000

        private val samples by lazy { loopSamples(RATE, LOOP_MS) }

        /** [ms] of ±1 alternating samples at [rate]: never louder than one step of 16-bit sound. */
        internal fun loopSamples(rate: Int, ms: Long): ShortArray =
            ShortArray((rate * ms / 1000).toInt()) { if (it % 2 == 0) 1 else -1 }

        /** Whether this phone is known to pause AARE: Samsung's are, no others so far. */
        internal fun byDefault(manufacturer: String = Build.MANUFACTURER): Boolean = manufacturer.equals("samsung", ignoreCase = true)
    }
}
