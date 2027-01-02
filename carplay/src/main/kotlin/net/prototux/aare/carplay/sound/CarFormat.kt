package net.prototux.aare.carplay.sound

import java.io.Closeable
import java.io.IOException
import net.prototux.aare.link.SoundFormat

/** How [sound] goes to the car: in which of its streams, as plain PCM or as AAC-LC. */
internal data class CarFormat(val sound: SoundFormat, val stream: Int, val compressed: Boolean = false) {
    /** In each packet. */
    val samples: Int get() = if (compressed) AAC_FRAME else PCM_PACKET

    /** The number the car knows the format by. */
    val bit: Int get() = if (compressed) AAC.getValue(sound) else MONO.getValue(sound.sampleRate) + sound.channels - 1

    companion object {
        private const val AAC_FRAME = 1024
        /** What fits into one packet on the way, in stereo. */
        private const val PCM_PACKET = 352

        private val MONO = mapOf(8_000 to 2, 16_000 to 4, 24_000 to 6, 32_000 to 8, 44_100 to 10, 48_000 to 14)
        /** The best first. */
        val AAC = linkedMapOf(SoundFormat(48_000, 2) to 23, SoundFormat(44_100, 2) to 22)
    }
}

/** Makes AAC-LC of PCM, 256 kbit/s or so, which the app can do and this module can't. One thread has it. */
interface SoundEncoder : Closeable {
    /**
     * The frames that are ready after 1024 samples more: usually one, and none at first. Without any header.
     * @throws IOException when these samples are lost; the next may work again
     */
    fun encode(pcm: ByteArray): List<ByteArray>
}
