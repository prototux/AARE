package net.prototux.aare.carplay.video

import java.nio.ByteBuffer
import java.nio.ByteOrder
import net.prototux.aare.carplay.crypto.SealedBox
import net.prototux.aare.carplay.crypto.derive
import net.prototux.aare.link.Sides
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class H265Test {
    private fun bytes(hex: String) = hex.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    // Made by x265, 800 x 1280.
    private val vps = "40010c01ffff016000000300900000030000030078928090"
    private val sps = "420101016000000300900000030000030078a00642005016592a4932bc05a02000000300200000030141"
    private val pps = "4401c172b46240"
    /** What ffmpeg writes into a file about that stream. */
    private val decoder = "01016000000090000000000078f000fcfdf8f800000f03" + "a000010018$vps" + "a10001002a$sps" + "a200010007$pps"
    private val codec = H265(800, 1280)

    @Test
    fun theWholeDescription() {
        val entry = codec.configuration(bytes("00000001 460110 00000001 $vps 000001 $sps 00000001 $pps"))!!
        val b = ByteBuffer.wrap(entry)
        assertEquals(entry.size, b.getInt(0)); assertEquals("hvc1", String(entry, 4, 4))
        assertEquals("ffff", hex(entry.copyOfRange(14, 16)))
        assertEquals(800, b.getShort(32).toInt()); assertEquals(1280, b.getShort(34).toInt())
        assertEquals("\u0004HEVC\u0000", String(entry, 50, 6)); assertEquals("0018ffff", hex(entry.copyOfRange(82, 86)))
        val size = b.getInt(86)
        assertEquals("hvcC", String(entry, 90, 4)); assertEquals(decoder, hex(entry.copyOfRange(94, 86 + size)))
        assertEquals("00000012" + "636f6c72" + "6e636c63" + "0001000d0001", hex(entry.copyOfRange(86 + size, entry.size)))
    }

    @Test
    fun withoutAllThreeThereIsNone() {
        assertNull(codec.configuration(bytes("00000001 $vps 00000001 $sps"))); assertNull(codec.configuration(ByteArray(0)))
        assertNull("cut short", codec.configuration(bytes("00000001 $vps 00000001 4201010160 00000001 $pps")))
    }

    @Test
    fun theyAreWholePicturesEvenIfTheEncoderDoesNotSay() {
        // The same with the two flags off, which takes other bytes to keep the zeros apart.
        fun silent(set: String, at: Int) = H265.unescaped(bytes(set)).also { assertEquals(0x90.toByte(), it[at]); it[at] = 0 }.let(H265::escaped)
        val made = bytes("00000001") + silent(vps, 11) + bytes("00000001") + silent(sps, 8) + bytes("00000001 $pps")
        assertArrayEquals(codec.configuration(bytes("00000001 $vps 00000001 $sps 00000001 $pps")), codec.configuration(made))
        for (unit in listOf(vps, sps, "00000001", "0000030000030001")) assertEquals(unit, hex(H265.unescaped(H265.escaped(bytes(unit)))).let { if (unit in listOf(vps, sps)) hex(H265.escaped(H265.unescaped(bytes(unit)))) else it })
    }

    @Test
    fun aFrameIsItsSlicesOnly() {
        assertArrayEquals(bytes("00000003 2801af"), codec.frame(bytes("00000001 460110 00000001 $vps 00000001 $sps 00000001 $pps 00000001 2801af")))
        assertArrayEquals(bytes("00000003 0201d0 00000003 0201d1"), codec.frame(bytes("00000001 460130 00000001 0201d0 00000001 0201d1 00000001 500105")))
        assertEquals(0, codec.frame(bytes("00000001 $vps")).size)
    }

    @Test
    fun theirHeads() {
        val secret = ByteArray(32) { it.toByte() }
        val phone = VideoMessages.encrypted(secret, 42)
        val box = SealedBox.of(derive(secret, "DataStream-Salt42", "DataStream-Output-Encryption-Key"))
        fun head(m: ByteArray) = ByteBuffer.wrap(m, 0, 128).order(ByteOrder.LITTLE_ENDIAN)

        val configuration = phone.configurationH265(byteArrayOf(1, 2), 800, 1280, Sides(0, 224, 0, 0), 500_000_000)
        assertEquals("01001e01", hex(configuration.copyOfRange(4, 8)))
        head(configuration).run {
            assertEquals(2, getInt(0)); assertEquals(0x8000_0000L, getLong(8)); assertEquals(800f, getFloat(16)); assertEquals(1280f, getFloat(20))
            for (at in listOf(32, 48)) assertEquals(listOf(0f, 224f, 800f, 1056f), List(4) { getFloat(at + 4 * it) })
        }
        assertEquals(listOf(0f, 0f, 800f, 1280f), head(phone.configurationH265(ByteArray(1), 800, 1280, null, 0)).let { h -> List(4) { h.getFloat(32 + 4 * it) } })

        for ((n, opens) in listOf(true, false).withIndex()) {
            val frame = phone.frameH265(byteArrayOf(7), 0, opens)
            assertEquals(if (opens) "00100000" else "00000000", hex(frame.copyOfRange(4, 8)))
            assertArrayEquals(byteArrayOf(7), box.open(SealedBox.nonce(n.toLong()), frame.copyOfRange(128, frame.size), frame.copyOf(128)))
        }
    }
}
