package net.prototux.aare.carplay.accessory

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun hex(s: String): ByteArray = s.filterNot { it.isWhitespace() }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
internal fun ByteArray.hex(): String = joinToString(" ") { "%02X".format(it) }

class LinkPacketTest {
    @Test
    fun aBareConfirmation() {
        assertEquals("FF 5A 00 09 40 05 07 00 52", LinkPacket(LinkPacket.ACK, seq = 5, ack = 7).encode().hex())
    }

    @Test
    fun aPacketWithAMessage() {
        // 40 40 00 06 1D 00 adds up to A3, so its checksum is 5D.
        assertEquals("FF 5A 00 10 40 2C 2B 0A F6 40 40 00 06 1D 00 5D",
            LinkPacket(LinkPacket.ACK, seq = 0x2C, ack = 0x2B, session = 10, payload = ControlMessage(0x1D00).encode()).encode().hex())
    }

    @Test
    fun theTermsInASyn() {
        val ours = LinkTerms()
        assertEquals("01 7F FF FF 0F A0 01 F4 04 03 0A 00 02 0B 02 01 0C 01 02", ours.encode().hex())
        assertEquals(ours, LinkTerms.decode(ours.encode()))
        assertEquals(1, LinkTerms.decode(hex("01 05 08 00 03 E8 00 64 04 03 01 00 01 02 02 01"))!!.session(LinkTerms.CONTROL))
        assertNull(LinkTerms.decode(hex("01 05 08")))
        assertTrue(LinkTerms.decode(hex("01 7F FF FF 00 00 00 00 00 00 0A 00 02"))!!.confirmsNothing)
    }

    @Test
    fun everythingIsFoundHoweverItIsCut() {
        val stream = hex("00 FF") + Marker.BYTES + LinkPacket(LinkPacket.ACK, 1, 2, 10, ByteArray(300) { it.toByte() }).encode() + hex("FF 55 01") +
            LinkPacket(LinkPacket.ACK, 2, 2).encode() + Marker.BYTES
        for (size in 1..stream.size) {
            val reader = LinkReader()
            val found = stream.toList().chunked(size).flatMap { reader.read(it.toByteArray()) }
            assertEquals("pieces of $size", listOf("marker", "1", "2", "marker"), found.map { if (it is LinkPacket) "${it.seq}" else "marker" })
            assertArrayEquals(ByteArray(300) { it.toByte() }, (found[1] as LinkPacket).payload)
            assertEquals(5, reader.skipped)
        }
    }

    @Test
    fun aDamagedPacketIsLeftOut() {
        val reader = LinkReader()
        val broken = LinkPacket(LinkPacket.ACK, 1, 2, 10, hex("01 02 03")).encode().also { it[10] = 9 }
        val headless = LinkPacket(LinkPacket.ACK, 3, 2, 10, hex("01 02 03")).encode().also { it[3] = 99 }
        val found = reader.read(broken + headless + LinkPacket(LinkPacket.ACK, 4, 2).encode())
        assertEquals(listOf(4), found.map { (it as LinkPacket).seq })
    }
}
