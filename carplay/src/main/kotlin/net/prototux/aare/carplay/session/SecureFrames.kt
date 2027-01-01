package net.prototux.aare.carplay.session

import java.io.ByteArrayOutputStream
import java.io.IOException
import net.prototux.aare.carplay.crypto.SealedBox
import net.prototux.aare.carplay.crypto.derive

/**
 * A connection's text, encrypted once both sides have a secret: pieces with their length in front,
 * counted in each direction. [secret] is what the pairing gave. One thread may write while another reads.
 */
internal class SecureFrames private constructor(writeKey: ByteArray, readKey: ByteArray) {
    private val writing = SealedBox.of(writeKey)
    private val reading = SealedBox.of(readKey)
    private var written = 0L
    private var read = 0L
    private val waiting = ByteArrayOutputStream()

    fun encrypt(plain: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(plain.size + 64)
        for (from in plain.indices step LONGEST) {
            val piece = plain.copyOfRange(from, minOf(plain.size, from + LONGEST))
            val length = byteArrayOf(piece.size.toByte(), (piece.size ushr 8).toByte())
            out.write(length)
            out.write(writing.seal(SealedBox.nonce(written++), piece, length))
        }
        return out.toByteArray()
    }

    /** What could be read of what arrived so far. Throws when it was changed on the way: nothing after that can be read either. */
    fun decrypt(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): ByteArray {
        waiting.write(bytes, offset, length)
        val b = waiting.toByteArray()
        val out = ByteArrayOutputStream()
        var at = 0
        while (b.size - at >= 2) {
            val size = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)
            val end = at + 2 + size + SealedBox.TAG
            if (b.size < end) break
            out.write(reading.open(SealedBox.nonce(read++), b.copyOfRange(at + 2, end), b.copyOfRange(at, at + 2)) ?: throw IOException("the car's message can't be decrypted"))
            at = end
        }
        waiting.reset()
        waiting.write(b, at, b.size - at)
        return out.toByteArray()
    }

    companion object {
        /** Every car takes pieces of this size. */
        private const val LONGEST = 1422

        /** The connection on which the phone asks and the car answers. */
        fun control(secret: ByteArray) = SecureFrames(
            writeKey = derive(secret, "Control-Salt", "Control-Write-Encryption-Key"),
            readKey = derive(secret, "Control-Salt", "Control-Read-Encryption-Key"),
        )

        /** The one on which the car asks. The names of the keys are the car's view here, so they are the other way round. */
        fun events(secret: ByteArray) = SecureFrames(
            writeKey = derive(secret, "Events-Salt", "Events-Read-Encryption-Key"),
            readKey = derive(secret, "Events-Salt", "Events-Write-Encryption-Key"),
        )
    }
}
