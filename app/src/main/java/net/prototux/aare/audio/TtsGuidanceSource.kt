package net.prototux.aare.audio

import kotlin.math.roundToInt

/**
 * A [PcmSource] that plays one synthesized navigation prompt and then stays silent.
 *
 * Unlike the capture sources this needs no screen-capture consent, Shizuku or root: the words come
 * from a WAV the AARE generated itself. [CarAudioOut] closes the car's guidance stream after a run
 * of silence, so leaving the source silent (instead of ending it) keeps the stream reusable for the
 * next instruction.
 */
internal class TtsGuidanceSource(
    private val targetRate: Int,
    private val targetChannels: Int,
) : PcmSource {
    /** Samples already resampled to [targetRate] and [targetChannels], interleaved 16-bit. */
    @Volatile private var samples = ShortArray(0)
    @Volatile private var position = 0

    /** Called on the audio thread; always true, since the first prompt may arrive later. */
    override fun start(): Boolean = synchronized(this) {
        position = 0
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
    }

    /** Replaces the pending prompt. Returns its length in ms, for the phone-side focus timeout. */
    @Synchronized
    fun feed(pcm: ShortArray, sourceRate: Int, sourceChannels: Int): Int {
        val frames = if (sourceChannels > 0) pcm.size / sourceChannels else 0
        if (frames == 0 || targetRate <= 0 || targetChannels <= 0) {
            samples = ShortArray(0)
            position = 0
            return 0
        }
        val outFrames = if (sourceRate == targetRate) frames
        else (frames.toLong() * targetRate / sourceRate).toInt().coerceAtLeast(1)
        val out = ShortArray(outFrames * targetChannels)
        for (i in 0 until outFrames) {
            val at = if (sourceRate == targetRate) i.toDouble() else i.toDouble() * sourceRate / targetRate
            val a = at.toInt().coerceAtMost(frames - 1)
            val b = (a + 1).coerceAtMost(frames - 1)
            val mix = at - a
            for (ch in 0 until targetChannels) {
                val sc = if (sourceChannels == 1) 0 else ch.coerceAtMost(sourceChannels - 1)
                val left = pcm[a * sourceChannels + sc].toInt()
                val right = pcm[b * sourceChannels + sc].toInt()
                out[i * targetChannels + ch] = (left + (right - left) * mix).roundToInt().toShort()
            }
        }
        samples = out
        position = 0
        return outFrames * 1000 / targetRate
    }
}
