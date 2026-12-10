package net.prototux.aare.video

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class H264HeadersTest {
    @Test
    fun extractsOnlySpsAndPpsFromKeyFrame() {
        val frame = byteArrayOf(9, 0, 0, 0, 1, 0x67, 11, 12, 0, 0, 1, 0x68, 13, 0, 0, 0, 1, 0x65, 14)
        val expected = byteArrayOf(0, 0, 0, 1, 0x67, 11, 12, 0, 0, 1, 0x68, 13)
        assertArrayEquals(expected, h264ParameterSets(frame, 1, frame.size - 1))
    }

    @Test
    fun refusesIncompleteParameterSets() {
        val frame = byteArrayOf(0, 0, 0, 1, 0x67, 11, 0, 0, 1, 0x65, 14)
        assertNull(h264ParameterSets(frame, 0, frame.size))
    }
}
