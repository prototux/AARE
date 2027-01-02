package net.prototux.aare.tts

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import net.prototux.aare.link.pcm.PcmFormat

/**
 * A soft chime on the car's voice channel when a car app (an assistant) starts and stops using
 * the car's mic: the driver hears when to speak and when it stopped listening without looking.
 * Rising for start, falling for stop. Nothing when no car is connected or the voice channel isn't
 * open.
 */
object ListenTones {
    /** Whether the last tone was the start one: a mic handed straight to a new listener doesn't chime again. */
    @Volatile private var listening = false

    @Synchronized
    fun play(start: Boolean) {
        if (start == listening) return
        listening = start
        val car = CarVoice.current ?: return
        car.push(tone(car.format, start))
    }

    /** Clears state on session teardown so a disconnect mid-listen doesn't skip the next session's start chime. */
    @Synchronized
    fun reset() {
        listening = false
    }

    /** Two short chimed notes, 16-bit little-endian PCM in [format]. */
    internal fun tone(format: PcmFormat, start: Boolean): ByteArray {
        val notes = if (start) listOf(LOW_HZ, HIGH_HZ) else listOf(HIGH_HZ, LOW_HZ)
        val noteFrames = format.rate * NOTE_MS / 1000
        val gapFrames = format.rate * GAP_MS / 1000
        val attackFrames = format.rate * ATTACK_MS / 1000
        val releaseFrames = format.rate * RELEASE_MS / 1000
        val frames = noteFrames * notes.size + gapFrames * (notes.size - 1)
        val out = ByteArray(frames * format.channels * 2)
        var at = 0
        notes.forEachIndexed { n, hz ->
            if (n > 0) at += gapFrames
            for (i in 0 until noteFrames) {
                val v = (sin(2 * PI * hz * i / format.rate) * AMPLITUDE * envelope(i, noteFrames, attackFrames, releaseFrames, format.rate)).toInt()
                repeat(format.channels) { c ->
                    val b = ((at + i) * format.channels + c) * 2
                    out[b] = v.toByte()
                    out[b + 1] = (v shr 8).toByte()
                }
            }
            at += noteFrames
        }
        return out
    }

    /**
     * A chime rather than a beep: a rounded rise, then a fade like a struck bell's, and a smooth
     * landing at silence (no click). Frame [i] of [frames].
     */
    private fun envelope(i: Int, frames: Int, attack: Int, release: Int, rate: Int): Double {
        val rise = if (i < attack) 0.5 - 0.5 * cos(PI * i / attack) else 1.0
        val decay = exp(-max(0, i - attack).toDouble() / (rate * DECAY_MS / 1000.0))
        val left = frames - 1 - i
        val land = if (left < release) 0.5 - 0.5 * cos(PI * left / release) else 1.0
        return rise * decay * land
    }

    /** C5 and E5: warm interval for start (rising) and stop (falling). */
    private const val LOW_HZ = 523.25
    private const val HIGH_HZ = 659.25
    internal const val NOTE_MS = 150
    internal const val GAP_MS = 20
    private const val ATTACK_MS = 18
    private const val RELEASE_MS = 25
    /** How fast each note fades after its rise: about two thirds gone 90 ms in. */
    private const val DECAY_MS = 90
    /** About a third of full scale: heard over the road, not startling. */
    private const val AMPLITUDE = 10_000.0
}
