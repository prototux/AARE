package net.prototux.aare.audio

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * A [PcmSource] that plays navigation prompts and then stays silent.
 *
 * Used both for one synthesized prompt ([feed]) and for the patched Waze's streamed recorded voice
 * ([append]). Unlike the capture sources this needs no screen-capture consent, Shizuku or root.
 * [CarAudioOut] closes the car's guidance stream after a run of silence, so leaving the source
 * silent (instead of ending it) keeps the stream reusable for the next instruction.
 */
internal class TtsGuidanceSource(
    private val targetRate: Int,
    private val targetChannels: Int,
) : PcmSource {
    /** Samples already resampled to [targetRate] and [targetChannels], interleaved 16-bit. */
    @Volatile private var samples = ShortArray(0)
    @Volatile private var position = 0
    /** Absolute source-frame position of the next output frame; kept across streamed chunks. */
    private var sourceCursor = 0.0
    /** Absolute index of the next source frame received (chunk boundaries stay continuous). */
    private var nextFrame = 0

    /** Called on the audio thread; always true, since the first prompt may arrive later. */
    override fun start(): Boolean = synchronized(this) {
        position = 0
        sourceCursor = 0.0
        nextFrame = 0
        true
    }

    override fun read(buf: ByteArray, offset: Int, length: Int): Int {
        synchronized(this) {
            var i = 0
            while (i + 1 < length) {
                // Past the end: silence, which ends the stream in CarAudioOut and frees the focus.
                val s = if (position < samples.size) samples[position] else 0
                buf[offset + i] = (s.toInt() and 0xff).toByte()
                buf[offset + i + 1] = (s.toInt() ushr 8).toByte()
                position++
                i += 2
            }
            if (i < length) buf[offset + i] = 0
        }
        return length
    }

    override fun release() = synchronized(this) {
        samples = ShortArray(0)
        position = 0
        sourceCursor = 0.0
        nextFrame = 0
    }

    /** Replaces the pending prompt. Returns its length in ms, for the phone-side focus timeout. */
    @Synchronized
    fun feed(pcm: ShortArray, sourceRate: Int, sourceChannels: Int): Int {
        sourceCursor = 0.0
        nextFrame = 0
        samples = convert(pcm, sourceRate, sourceChannels)
        position = 0
        return samples.size / targetChannels * 1000 / targetRate
    }

    /**
     * Adds the next chunk of the patched Waze's recorded voice. [CarAudioOut] reads continuously,
     * so chunks must be appended rather than replacing the pending buffer, or the prompt breaks.
     */
    @Synchronized
    fun append(pcm: ShortArray, sourceRate: Int, sourceChannels: Int): Int {
        val converted = convert(pcm, sourceRate, sourceChannels)
        if (converted.isEmpty()) return 0
        val remaining = samples.size - position
        val merged = ShortArray(remaining + converted.size)
        if (remaining > 0) System.arraycopy(samples, position, merged, 0, remaining)
        System.arraycopy(converted, 0, merged, remaining, converted.size)
        samples = merged
        position = 0
        return converted.size / targetChannels * 1000 / targetRate
    }

    /** Resamples one chunk to the car's format, keeping the absolute index across chunks. */
    private fun convert(pcm: ShortArray, sourceRate: Int, sourceChannels: Int): ShortArray {
        val frames = if (sourceChannels > 0) pcm.size / sourceChannels else 0
        if (frames == 0 || sourceRate <= 0 || targetRate <= 0 || targetChannels <= 0) return ShortArray(0)
        val base = nextFrame
        nextFrame += frames
        val step = sourceRate.toDouble() / targetRate
        val outFrames = floor((nextFrame - sourceCursor) / step).toInt().coerceAtLeast(0)
        if (outFrames == 0) return ShortArray(0)
        val out = ShortArray(outFrames * targetChannels)
        for (i in 0 until outFrames) {
            val at = sourceCursor + i * step
            val aAbs = floor(at).toInt()
            val a = (aAbs - base).coerceIn(0, frames - 1)
            val b = (a + 1).coerceAtMost(frames - 1)
            val mix = (at - aAbs).coerceIn(0.0, 1.0)
            for (ch in 0 until targetChannels) {
                val sc = if (sourceChannels == 1) 0 else ch.coerceAtMost(sourceChannels - 1)
                val left = pcm[a * sourceChannels + sc].toInt()
                val right = pcm[b * sourceChannels + sc].toInt()
                out[i * targetChannels + ch] = (left + (right - left) * mix).roundToInt().toShort()
            }
        }
        sourceCursor += outFrames * step
        return out
    }
}
