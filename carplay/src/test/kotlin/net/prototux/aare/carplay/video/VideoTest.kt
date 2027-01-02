package net.prototux.aare.carplay.video

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import net.prototux.aare.carplay.crypto.SealedBox
import net.prototux.aare.carplay.crypto.derive
import net.prototux.aare.carplay.session.PropertyList
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoTest {
    private fun bytes(hex: String) = hex.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    // ------------------------------------------------------------------ the encoder's output

    @Test
    fun theDecodersConfiguration() {
        val made = bytes("00000001 67640028ACB2 00 00000001 68EE3C80")
        assertArrayEquals(bytes("01 640028 FF E1 0006 67640028ACB2 01 0004 68EE3C80"), H264.configuration(made))
        // With other bytes around it, as in an encoder's buffer.
        assertArrayEquals(H264.configuration(made), H264.configuration(bytes("FFFF") + made + bytes("000001"), 2, made.size))
        assertNull(H264.configuration(bytes("00000001 6588")))
        assertNull(H264.configuration(ByteArray(0)))
    }

    @Test
    fun aFramesUnitsHaveTheirLengthInFront() {
        // A mark of three bytes, one of four, and something that only looks like one.
        assertArrayEquals(bytes("00000004 65000003 00000003 410102"), H264.frame(bytes("000001 65000003 00000001 410102")))
        // The parameters in front of a whole picture go ahead of it on their own.
        assertArrayEquals(bytes("00000002 6588"), H264.frame(bytes("00000001 0910 00000001 67640028AC 00000001 68EE 00000001 6588")))
        assertEquals(0, H264.frame(bytes("00000001 67640028AC")).size)
        assertEquals(0, H264.frame(bytes("0102030405")).size)
    }

    // ------------------------------------------------------------------ what the car reads

    /** The car's end of a stream: it knows the secret, and counts the frames by itself. */
    private class Car(secret: ByteArray?, stream: Long) {
        private val box = secret?.let { SealedBox.of(derive(it, "DataStream-Salt$stream", "DataStream-Output-Encryption-Key")) }
        private var frames = 0L

        fun read(message: ByteArray): Triple<Int, ByteBuffer, ByteArray?> {
            val head = ByteBuffer.wrap(message, 0, 128).order(ByteOrder.LITTLE_ENDIAN)
            val body = message.copyOfRange(128, message.size)
            assertEquals(body.size, head.getInt(0))
            val kind = head.get(4).toInt()
            val open = if (kind == 0 && box != null) box.open(SealedBox.nonce(frames++), body, message.copyOf(128)) else body
            return Triple(kind, head, open)
        }
    }

    @Test
    fun anOldCarsStream() {
        fun part(name: String) = MessageDigest.getInstance("SHA-512").digest(name.toByteArray() + ByteArray(16)).copyOf(16)
        val car = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(part("AirPlayStreamKey42"), "AES"), IvParameterSpec(part("AirPlayStreamIV42"))) }
        val phone = VideoMessages.old(42)
        assertEquals("the flag is there, although anyone could read it", 4, phone.configuration(byteArrayOf(1), 800, 480)[6].toInt())
        // Of odd lengths, as the row goes on from one picture to the next.
        for (size in listOf(5, 1, 100, 33)) {
            val picture = ByteArray(size) { (it + size).toByte() }
            val message = phone.frame(picture, 0)
            assertEquals(size, ByteBuffer.wrap(message).order(ByteOrder.LITTLE_ENDIAN).getInt(0))
            assertArrayEquals(picture, car.update(message.copyOfRange(128, message.size)))
        }
    }

    @Test
    fun anEncryptedStream() {
        val secret = ByteArray(32) { it.toByte() }
        val phone = VideoMessages.encrypted(secret, 42)
        val car = Car(secret, 42)
        val (kind, head, record) = car.read(phone.configuration(byteArrayOf(1, 2, 3), 1920, 720))
        assertEquals(1, kind); assertEquals(4, head.get(6).toInt()); assertEquals(1920f, head.getFloat(16)); assertEquals(720f, head.getFloat(20)); assertEquals(0L, head.getLong(8))
        assertArrayEquals(byteArrayOf(1, 2, 3), record)
        for (n in 1..3) {
            val (frame, about, picture) = car.read(phone.frame(ByteArray(n * 1000) { n.toByte() }, n * 500_000_000L))
            assertEquals(0, frame); assertEquals(4, about.get(6).toInt()); assertEquals(n * 0x8000_0000L, about.getLong(8))
            assertArrayEquals(ByteArray(n * 1000) { n.toByte() }, picture)
            // What isn't a picture doesn't count.
            assertEquals(2, car.read(phone.keepAlive()).first)
        }
        assertNull("another stream's key", Car(secret, 43).read(VideoMessages.encrypted(secret, 42).frame(ByteArray(9), 0)).third)
    }

    @Test
    fun howThePictureIsDoing() {
        val (kind, head, body) = Car(null, 1).read(VideoMessages.old(1).keepAlive(mapOf("encoderCurrentFPS" to 30)))
        assertEquals(5, kind); assertEquals(body!!.size.toFloat(), head.getFloat(124)); assertEquals(30, PropertyList.decode(body)!!.int("encoderCurrentFPS"))
    }
}
