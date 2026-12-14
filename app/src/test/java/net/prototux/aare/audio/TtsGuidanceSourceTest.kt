package net.prototux.aare.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class TtsGuidanceSourceTest {
    @Test
    fun `appended chunks stay continuous`() {
        val src = TtsGuidanceSource(48_000, 1)
        src.append(shortArrayOf(0, 1_000, 2_000, 3_000), 48_000, 1)
        src.append(shortArrayOf(4_000, 5_000, 6_000, 7_000), 48_000, 1)

        val out = ByteArray(16)
        src.read(out, 0, out.size)
        val got = ShortArray(8) { (out[it * 2].toInt() and 0xff or (out[it * 2 + 1].toInt() shl 8)).toShort() }

        assertArrayEquals(shortArrayOf(0, 1_000, 2_000, 3_000, 4_000, 5_000, 6_000, 7_000), got)
    }

    @Test
    fun `a mono source fills both car channels`() {
        val src = TtsGuidanceSource(48_000, 2)
        src.feed(shortArrayOf(100, 200), 48_000, 1)

        val out = ByteArray(8)
        src.read(out, 0, out.size)
        val got = ShortArray(4) { (out[it * 2].toInt() and 0xff or (out[it * 2 + 1].toInt() shl 8)).toShort() }

        assertArrayEquals(shortArrayOf(100, 100, 200, 200), got)
    }
}
