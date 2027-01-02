package net.prototux.aare.carplay.video

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import net.prototux.aare.carplay.crypto.SealedBox
import net.prototux.aare.carplay.crypto.derive
import net.prototux.aare.carplay.session.PhoneClock
import net.prototux.aare.carplay.session.PropertyList
import net.prototux.aare.link.Sides

/**
 * The messages of a screen's own connection: a head of 128 bytes, then the picture.
 *
 * Pictures are encrypted in a row: one that was made here has to be sent, or the car can't read any
 * after it. So frames are dropped before they get here, not after. One thread.
 */
internal class VideoMessages private constructor(private val cipher: Cipher) {
    /** Encrypts a picture's [units] behind their [head], which already counts the [more] bytes this adds. */
    private abstract class Cipher(val more: Int) { abstract fun encrypt(units: ByteArray, head: ByteArray): ByteArray }

    /** What the decoder needs, ahead of every whole picture: some cars forget it when they show something else. */
    fun configuration(record: ByteArray, width: Int, height: Int): ByteArray =
        // A car stayed black without the size, and said nothing about it.
        head(CONFIGURATION, record.size) { putFloat(16, width.toFloat()); putFloat(20, height.toFloat()) } + record

    /** A picture made at [nanos] of the phone's clock. */
    fun frame(units: ByteArray, nanos: Long): ByteArray {
        val head = head(FRAME, units.size + cipher.more) { putLong(8, PhoneClock.time(nanos)) }
        return head + cipher.encrypt(units, head)
    }

    /**
     * The same two for H.265, as an iPhone sends them. The one car known to need it showed nothing until
     * all of it was alike, so this is kept apart from the above, which the others are happy with. The car
     * covers [covered] of the screen itself. [nanos]: when the picture that follows was made.
     */
    fun configurationH265(entry: ByteArray, width: Int, height: Int, covered: Sides?, nanos: Long): ByteArray =
        head(CONFIGURATION, entry.size) {
            put(6, H265_CONFIGURATION); put(7, STAY_AWAKE)
            putLong(8, PhoneClock.time(nanos))
            putFloat(16, width.toFloat()); putFloat(20, height.toFloat())
            val (left, top, right, bottom) = covered ?: Sides(0, 0, 0, 0)
            for (at in listOf(32, 48)) {
                putFloat(at, left.toFloat()); putFloat(at + 4, top.toFloat())
                putFloat(at + 8, (width - left - right).toFloat()); putFloat(at + 12, (height - top - bottom).toFloat())
            }
        } + entry

    /** [opens]: the first after a configuration. */
    fun frameH265(units: ByteArray, nanos: Long, opens: Boolean): ByteArray {
        val head = head(FRAME, units.size + cipher.more) { put(6, 0); if (opens) put(5, OPENS); putLong(8, PhoneClock.time(nanos)) }
        return head + cipher.encrypt(units, head)
    }

    /** A sign of life, once a second. With [stats] for a car that wants them, see [net.prototux.aare.carplay.session.CarInfo.wantsVideoStats]. */
    fun keepAlive(stats: Map<String, Any>? = null): ByteArray {
        val body = stats?.let(PropertyList::encode) ?: return head(KEEP_ALIVE, 0)
        return head(KEEP_ALIVE_WITH_STATS, body.size) { putFloat(124, body.size.toFloat()) } + body
    }

    private fun head(kind: Int, size: Int, more: ByteBuffer.() -> Unit = {}): ByteArray =
        ByteBuffer.allocate(HEAD).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0, size)
            put(4, kind.toByte())
            // Said of the configuration too, although only the frames are.
            if (kind == FRAME || kind == CONFIGURATION) put(6, ENCRYPTED)
            more()
        }.array()

    companion object {
        const val HEAD = 128
        private const val FRAME = 0
        private const val CONFIGURATION = 1
        private const val KEEP_ALIVE = 2
        private const val KEEP_ALIVE_WITH_STATS = 5
        private const val ENCRYPTED: Byte = 0x04
        /** Mind the times, encrypted, a whole description, and one that nobody has a name for. */
        private const val H265_CONFIGURATION: Byte = 0x1E
        private const val STAY_AWAKE: Byte = 0x01
        private const val OPENS: Byte = 0x10

        /** For a car the phone is paired with. [secret] is what the pairing gave, [stream] the number the stream was set up with. */
        fun encrypted(secret: ByteArray, stream: Long): VideoMessages {
            val box = SealedBox.of(derive(secret, "DataStream-Salt$stream", "DataStream-Output-Encryption-Key"))
            return VideoMessages(object : Cipher(SealedBox.TAG) {
                private var frames = 0L
                override fun encrypt(units: ByteArray, head: ByteArray) = box.seal(SealedBox.nonce(frames++), units, head)
            })
        }

        /**
         * For an old car, which can't be paired with. It wants its pictures encrypted all the same, in one row, but
         * with a key that anyone can work out: this hides nothing.
         */
        fun old(stream: Long): VideoMessages {
            fun part(name: String) = MessageDigest.getInstance("SHA-512").digest("$name$stream".toByteArray() + ByteArray(16)).copyOf(16)
            val aes = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding")
            aes.init(javax.crypto.Cipher.ENCRYPT_MODE, SecretKeySpec(part("AirPlayStreamKey"), "AES"), IvParameterSpec(part("AirPlayStreamIV")))
            return VideoMessages(object : Cipher(0) { override fun encrypt(units: ByteArray, head: ByteArray): ByteArray = aes.update(units) ?: units })
        }
    }
}
