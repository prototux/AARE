package net.prototux.aare.transport.carplay

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import java.io.IOException
import net.prototux.aare.carplay.sound.SoundEncoder
import net.prototux.aare.link.SoundFormat

/** Android's own AAC encoder, for cars that take their music that way. Every phone has one. */
internal class AacEncoder(private val format: SoundFormat) : SoundEncoder {
    private val codec = try { started() } catch (e: Exception) { throw IOException("the phone's AAC encoder doesn't work: $e", e) }
    private val info = MediaCodec.BufferInfo()
    private var samples = 0L

    private fun started(): MediaCodec {
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, format.sampleRate, format.channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, BITS_PER_SECOND)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
        } catch (e: Exception) { codec.release(); throw e }
        return codec
    }

    override fun encode(pcm: ByteArray): List<ByteArray> = try {
        val at = codec.dequeueInputBuffer(PATIENCE_US)
        if (at < 0) throw IOException("the encoder is busy")
        codec.getInputBuffer(at)!!.apply { clear(); put(pcm) }
        codec.queueInputBuffer(at, 0, pcm.size, samples * 1_000_000 / format.sampleRate, 0)
        samples += pcm.size / (2 * format.channels)
        ready()
    } catch (e: IllegalStateException) { throw IOException("the encoder failed: $e", e) }

    /** What is there by now. Waiting for the frame just begun would make the next packet late. */
    private fun ready(): List<ByteArray> {
        val frames = ArrayList<ByteArray>(2)
        while (true) {
            val at = codec.dequeueOutputBuffer(info, 0)
            if (at == MediaCodec.INFO_TRY_AGAIN_LATER) return frames
            if (at < 0) continue
            // The car knows the encoder's settings from the format it chose.
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                val from = codec.getOutputBuffer(at)!!.apply { position(info.offset) }
                frames += ByteArray(info.size).also(from::get)
            }
            codec.releaseOutputBuffer(at, false)
        }
    }

    override fun close() = codec.release()

    private companion object {
        const val BITS_PER_SECOND = 256_000
        /** Long for an encoder, and short enough for the packets to stay in time. */
        const val PATIENCE_US = 5_000L
    }
}
