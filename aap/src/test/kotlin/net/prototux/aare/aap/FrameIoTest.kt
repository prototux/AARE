package net.prototux.aare.aap

import net.prototux.aare.aap.cert.SelfSignedCertificate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class FrameIoTest {

    @Test
    fun plainSingleFrameRoundTrip() {
        val out = ByteArrayOutputStream()
        FrameWriter(out) { null }.write(0, false, false, AapMessage.plaintext(0x0001, byteArrayOf(0, 1, 0, 7)))
        // ch 0, FIRST|LAST, size 6, id 0x0001, body
        assertArrayEquals(byteArrayOf(0, 3, 0, 6, 0, 1, 0, 1, 0, 7), out.toByteArray())
        val msg = FrameReader(ByteArrayInputStream(out.toByteArray())) { null }.read()
        assertEquals(0, msg.channel)
        assertEquals(1, msg.id)
        assertArrayEquals(byteArrayOf(0, 1, 0, 7), msg.bodyBytes())
    }

    @Test
    fun fragmentedMessageCarriesTotalSizeAndReassembles() {
        val body = Random(1).nextBytes(Frame.MAX_PAYLOAD * 2 + 100)
        val out = ByteArrayOutputStream()
        FrameWriter(out) { null }.write(3, false, false, AapMessage.plaintext(0x0000, body))
        val bytes = out.toByteArray()
        assertEquals(Frame.FLAG_FIRST, bytes[1].toInt())
        val total = ((bytes[4].toInt() and 0xff) shl 24) or ((bytes[5].toInt() and 0xff) shl 16) or
            ((bytes[6].toInt() and 0xff) shl 8) or (bytes[7].toInt() and 0xff)
        assertEquals(body.size + 2, total)
        val msg = FrameReader(ByteArrayInputStream(bytes)) { null }.read()
        assertEquals(3, msg.channel)
        assertArrayEquals(body, msg.bodyBytes())
    }

    @Test
    fun interleavedChannelsReassembleSeparately() {
        // Hand-built: ch1 FIRST, ch2 BULK, ch1 LAST
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(1, 1, 0, 3, 0, 0, 0, 5, 0, 9, 1))
        out.write(byteArrayOf(2, 3, 0, 3, 0, 4, 2))
        out.write(byteArrayOf(1, 2, 0, 2, 3, 4))
        val reader = FrameReader(ByteArrayInputStream(out.toByteArray())) { null }
        val a = reader.read()
        assertEquals(2, a.channel); assertEquals(4, a.id); assertArrayEquals(byteArrayOf(2), a.bodyBytes())
        val b = reader.read()
        assertEquals(1, b.channel); assertEquals(9, b.id); assertArrayEquals(byteArrayOf(1, 3, 4), b.bodyBytes())
    }

    @Test
    fun tlsHandshakeAndEncryptedFrames() {
        val phoneCert = SelfSignedCertificate.generate("phone")
        val huCert = SelfSignedCertificate.generate("head unit")
        val phone = Cryptor(phoneCert.certificate, phoneCert.keyPair.private)
        val hu = Cryptor(huCert.certificate, huCert.keyPair.private, client = true)
        phone.beginHandshake(); hu.beginHandshake()

        var toPhone = hu.handshake(ByteArray(0))
        var rounds = 0
        while (!(phone.handshakeDone && hu.handshakeDone)) {
            val toHu = phone.handshake(toPhone)
            toPhone = hu.handshake(toHu)
            assertTrue("handshake did not converge", ++rounds < 10)
        }
        assertEquals("TLSv1.2", phone.protocol)
        assertEquals("head unit", hu.peerCertificates.let { phone.peerCertificates.first().subjectX500Principal.name.removePrefix("CN=") })

        val body = Random(2).nextBytes(40_000)
        val wire = ByteArrayOutputStream()
        FrameWriter(wire) { phone }.write(4, false, true, AapMessage.plaintext(0x8001, body))
        val msg = FrameReader(ByteArrayInputStream(wire.toByteArray())) { hu }.read()
        assertTrue(msg.encrypted)
        assertEquals(0x8001, msg.id)
        assertArrayEquals(body, msg.bodyBytes())
    }

    /** A head unit may cut its handshake into messages of a fixed size, not where a TLS record ends. */
    @Test
    fun tlsHandshakeCutInsideItsRecords() {
        val phoneCert = SelfSignedCertificate.generate("phone")
        val huCert = SelfSignedCertificate.generate("head unit")
        for (size in listOf(1, 7, 100, 600)) {
            val phone = Cryptor(phoneCert.certificate, phoneCert.keyPair.private)
            val hu = Cryptor(huCert.certificate, huCert.keyPair.private, client = true)
            phone.beginHandshake(); hu.beginHandshake()

            var toPhone = hu.handshake(ByteArray(0))
            var rounds = 0
            while (!(phone.handshakeDone && hu.handshakeDone)) {
                val toHu = ByteArrayOutputStream()
                for (piece in toPhone.asList().chunked(size)) toHu.write(phone.handshake(piece.toByteArray()))
                toPhone = hu.handshake(toHu.toByteArray())
                assertTrue("handshake did not converge in pieces of $size bytes", ++rounds < 10)
            }
            assertEquals("CN=head unit", phone.peerCertificates.first().subjectX500Principal.name)
        }
    }

    /** Padding behind a flight isn't the start of a record: it must not end up in front of the next one. */
    @Test
    fun strayBytesBehindAHandshakeFlightAreDropped() {
        val phoneCert = SelfSignedCertificate.generate("phone")
        val huCert = SelfSignedCertificate.generate("head unit")
        val phone = Cryptor(phoneCert.certificate, phoneCert.keyPair.private)
        val hu = Cryptor(huCert.certificate, huCert.keyPair.private, client = true)
        phone.beginHandshake(); hu.beginHandshake()

        var toPhone = hu.handshake(ByteArray(0))
        var rounds = 0
        while (!(phone.handshakeDone && hu.handshakeDone)) {
            toPhone = hu.handshake(phone.handshake(toPhone + ByteArray(3)))
            assertTrue("handshake did not converge", ++rounds < 10)
        }
    }

    @Test
    fun encryptedMessageBeforeTlsIsSkipped() {
        val out = ByteArrayOutputStream()
        // ch 3 ENCRYPTED|FIRST|LAST with junk, then ch 3 fragmented: ENCRYPTED|FIRST, plain LAST,
        // then a plain message that must come through.
        out.write(byteArrayOf(3, 0x0b, 0, 3, 1, 2, 3))
        out.write(byteArrayOf(3, 0x09, 0, 2, 0, 0, 0, 4, 9, 9))
        out.write(byteArrayOf(3, 0x02, 0, 2, 7, 7))
        out.write(byteArrayOf(3, 0x03, 0, 3, 0, 5, 1))
        val msg = FrameReader(ByteArrayInputStream(out.toByteArray())) { null }.read()
        assertEquals(3, msg.channel)
        assertEquals(5, msg.id)
        assertArrayEquals(byteArrayOf(1), msg.bodyBytes())
    }

    @Test
    fun continuationWithoutFirstFrameIsAFramingError() {
        val reader = FrameReader(ByteArrayInputStream(byteArrayOf(0, 0x02, 0, 2, 0, 1))) { null }
        assertThrows(FramingException::class.java) { reader.read() }
    }

    /** Records the size of each flushed write, as one USB bulk transfer each. */
    private class TransferRecorder : java.io.OutputStream() {
        val transfers = ArrayList<Int>()
        private var pending = 0
        override fun write(b: Int) { pending++ }
        override fun write(b: ByteArray, off: Int, len: Int) { pending += len }
        override fun flush() { if (pending > 0) transfers.add(pending); pending = 0 }
    }

    @Test
    fun everyEncryptedFrameIsItsOwnTransferWithinTheOfficialSize() {
        val phoneCert = SelfSignedCertificate.generate("phone")
        val huCert = SelfSignedCertificate.generate("head unit")
        val phone = Cryptor(phoneCert.certificate, phoneCert.keyPair.private)
        val hu = Cryptor(huCert.certificate, huCert.keyPair.private, client = true)
        phone.beginHandshake(); hu.beginHandshake()
        var toPhone = hu.handshake(ByteArray(0))
        while (!(phone.handshakeDone && hu.handshakeDone)) toPhone = hu.handshake(phone.handshake(toPhone))

        // A large video frame: several fragments.
        val body = Random(3).nextBytes(42_850)
        val rec = TransferRecorder()
        FrameWriter(rec) { phone }.write(1, false, true, AapMessage.plaintext(0x0000, body))
        val frames = (body.size + 2 + Frame.MAX_PAYLOAD - 1) / Frame.MAX_PAYLOAD
        assertEquals("one transfer per frame", frames, rec.transfers.size)
        for (t in rec.transfers) assertTrue("frame of $t bytes > ${Frame.MAX_FRAME}", t <= Frame.MAX_FRAME)
        // The full-size first fragment lands exactly on the official limit.
        assertEquals(Frame.MAX_FRAME, rec.transfers.first())
    }
}
