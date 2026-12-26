package net.prototux.aare.audio

import android.os.SystemClock
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * How loud the voice is in the microphone that AARE passes on ([MicRouter]), for what moves with it on the
 * car's screen. Only this one number: no sound is kept.
 */
object VoiceLevel {
    private val meter = VoiceMeter()
    @Volatile private var level = 0f
    @Volatile private var heardAt = 0L

    /** 16-bit PCM on its way to an app, on the thread it comes on (one microphone at a time). */
    fun hear(pcm: ByteArray, offset: Int, length: Int) {
        val now = SystemClock.elapsedRealtime()
        level = meter.level(decibels(pcm, offset, length), now - heardAt)
        heardAt = now
    }

    /** 0 to 1, or null while there is nothing to go by: the assistant listens to the phone's own microphone. */
    fun now(): Float? = level.takeIf { SystemClock.elapsedRealtime() - heardAt < STALE_MS }

    private const val STALE_MS = 400L
}

/** The loudness of a sound in 0 to 1, over the noise of the car around it: at 130 km/h that is as loud as a voice in a parked one. */
internal class VoiceMeter {
    private var noise = Float.NaN

    /** [db] of the sound that came [sinceMs] after the one before. */
    fun level(db: Float, sinceMs: Long): Float {
        // Another recording, after a while: it starts before anyone speaks.
        if (noise.isNaN() || sinceMs > NEW_MS) noise = db.coerceIn(QUIETEST, LOUDEST_NOISE)
        // Down to it at once and only slowly up, so that a sentence doesn't become the noise.
        noise = if (db < noise) db.coerceAtLeast(QUIETEST) else (noise + sinceMs * RISE).coerceAtMost(minOf(db, LOUDEST_NOISE))
        return ((db - noise - OVER) / RANGE).coerceIn(0f, 1f)
    }

    private companion object {
        const val NEW_MS = 1000L
        const val QUIETEST = -62f
        const val LOUDEST_NOISE = -28f
        /** Decibels a millisecond. */
        const val RISE = 0.0006f
        const val OVER = 6f
        const val RANGE = 24f
    }
}

/** How loud 16-bit PCM is, in decibels under the loudest there can be; -96 for silence. */
internal fun decibels(pcm: ByteArray, offset: Int, length: Int): Float {
    var sum = 0.0
    var n = 0
    // Every other sample will do.
    for (i in offset until offset + length - 1 step 4) {
        val s = (pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)
        sum += s.toDouble() * s
        n++
    }
    return if (n == 0 || sum == 0.0) -96f else (20 * log10(sqrt(sum / n) / 32768)).toFloat().coerceAtLeast(-96f)
}
