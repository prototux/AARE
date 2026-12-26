package net.prototux.aare.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The beat of the music the car plays, by its low notes: a drum, a bass, a pianist's left hand. How strong they are is
 * told from how strong they usually are in this song, so that a quiet one has as much of a beat as a loud one, and a
 * steady hum has none. No spectrum and no tempo: a few thousand additions each time, which take microseconds.
 *
 * Not thread-safe; one per visual. [hear] doesn't allocate, except when the sound's format changes.
 */
class MusicBeat {
    /** From 0, between two beats, to 1 on a strong one. */
    var push = 0f
        private set
    /** From 0, no music for a second, to 1. */
    var playing = 0f
        private set
    private var part = FloatArray(0)
    private var rate = 0
    /** How far the low notes' filter goes with each [STEP] samples, and its two stages. */
    private var ease = 0f
    private var low = 0f
    private var lower = 0f
    /** How strong the low notes have been lately; 0: not known yet. */
    private var usual = 0f
    private var sounds = false

    /** Listens to the last [seconds] of what the car plays [now] (elapsedRealtime, by the model of [ring]), [delayMs] late; null: it plays nothing. */
    fun hear(ring: TapRing?, now: Long, delayMs: Int, seconds: Float) {
        var strongest = 0f
        sounds = false
        if (ring != null) {
            if (ring.sampleRate != rate) begin(ring.sampleRate)
            for (back in ceil(seconds * 1000 / PART_MS).toInt().coerceIn(1, MOST_PARTS) - 1 downTo 0) {
                if (ring.read(now, delayMs + back * PART_MS, Mix.MONO, part)) strongest = max(strongest, strength())
            }
        }
        follow(strongest, seconds)
    }

    private fun begin(newRate: Int) {
        rate = newRate
        part = FloatArray(max(1, rate * PART_MS / 1000 / STEP) * STEP)
        ease = 1f - exp(-2 * PI.toFloat() * LOW_HZ * STEP / rate)
        low = 0f
        lower = 0f
        usual = 0f
    }

    /** How strong the low notes of [part] are. */
    private fun strength(): Float {
        var sum = 0f
        var i = 0
        while (i < part.size) {
            var s = 0f
            for (k in i until i + STEP) s += part[k]
            s /= STEP
            if (abs(s) > SILENCE) sounds = true
            low += ease * (s - low)
            lower += ease * (low - lower)
            sum += lower * lower
            i += STEP
        }
        return sqrt(sum * STEP / part.size)
    }

    private fun follow(strength: Float, seconds: Float) {
        var beat = 0f
        if (sounds) {
            if (usual == 0f) usual = strength
            usual += (strength - usual) * (seconds / USUAL_S).coerceAtMost(1f)
            beat = ((strength / max(usual, FAINT) - MORE) / MUCH_MORE).coerceIn(0f, 1f)
        }
        push += (beat - push) * (seconds / if (beat > push) RISE_S else FALL_S).coerceAtMost(1f)
        playing = (playing + if (sounds) seconds else -seconds).coerceIn(0f, 1f)
    }

    private companion object {
        /** One wave of the lowest notes of a bass guitar and a drum. */
        const val PART_MS = 20
        /** As long as the colors' longest step ([net.prototux.aare.ui.theme.FlowPace]). */
        const val MOST_PARTS = 5
        /** So many samples are taken as one: what is low stays. */
        const val STEP = 16
        const val LOW_HZ = 140f
        const val SILENCE = 0.002f
        /** Low notes fainter than this are none, whatever is usual. */
        const val FAINT = 0.001f
        const val USUAL_S = 2f
        /** So many times the usual is the beginning of a beat, and so much more a strong one. */
        const val MORE = 1.15f
        const val MUCH_MORE = 1.2f
        const val RISE_S = 0.08f
        const val FALL_S = 0.35f
    }
}
