package net.prototux.aare.carplay.accessory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlMessageTest {
    private fun roundTrip(m: ControlMessage) = MessageReader().read(m.encode()).single()

    @Test
    fun theBytesOfAMessage() {
        assertEquals("40 40 00 06 1D 00", ControlMessage(0x1D00).encode().hex())
        assertEquals("40 40 00 0E 4E 09 00 08 00 00 43 61 72 00", ControlMessage.of(0x4E09) { string(0, "Car") }.encode().hex())
        assertEquals("40 40 00 13 43 00 00 0D 00 01 00 05 00 00 01 00 04 00 01",
            ControlMessage.of(0x4300) { group(1) { bool(0, true); flag(1) } }.encode().hex())
    }

    @Test
    fun whatIsWrittenIsRead() {
        val m = roundTrip(ControlMessage.of(0x1D01) {
            string(0, "Näme"); u8(1, 200); bool(2, true); u16(3, 60_000); u64(4, 1_700_000_000); flag(5)
            group(6) { string(0, "inner"); u8(1, 7) }; group(6) { string(0, "second") }
        })
        assertEquals("Näme", m.string(0)); assertEquals(200, m.u8(1)); assertEquals(true, m.bool(2)); assertEquals(60_000, m.u16(3))
        assertEquals(8, m.bytes(4)!!.size); assertTrue(m.has(5)); assertFalse(m.has(9))
        assertEquals(listOf("inner", "second"), m.groups(6).map { it.string(0) }); assertEquals(7, m.group(6)!!.u8(1))
        assertNull(m.string(9)); assertNull(m.u8(5)); assertNull(m.u16(1)); assertNull(m.u32(3))
    }

    @Test
    fun listsInOneFieldOrSeveral() {
        assertEquals(listOf(0x5702, 0x4300, 0x4E09), ControlMessage(1, listOf(Field(6, hex("57 02 43 00")), Field(6, hex("4E 09")))).u16s(6))
    }

    @Test
    fun textFilledUpWithZeros() {
        assertEquals("192.168.1.1", ControlMessage(1, listOf(Field(3, "192.168.1.1".toByteArray() + ByteArray(6)))).string(3))
        assertEquals("", ControlMessage(1, listOf(Field(3, ByteArray(17)))).string(3))
        assertEquals("open end", ControlMessage(1, listOf(Field(3, "open end".toByteArray()))).string(3))
    }

    @Test
    fun aFieldThatLiesAboutItsLengthEndsTheMessage() {
        val m = MessageReader().read(hex("40 40 00 12 1D 01 00 05 00 01 07 00 63 00 02 00 00 00")).single()
        assertEquals(7, m.u8(1)); assertFalse(m.has(2))
    }

    @Test
    fun messagesAcrossPackets() {
        val bytes = ControlMessage.of(0xAA01) { bytes(0, ByteArray(900)) }.encode() + ControlMessage(0xAA06).encode()
        val reader = MessageReader()
        assertEquals(listOf(0xAA01, 0xAA06), bytes.toList().chunked(117).flatMap { reader.read(it.toByteArray()) }.map { it.id })
    }
}
