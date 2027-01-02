package net.prototux.aare.ui.theme

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import net.prototux.aare.faces.decodeBase64

class PictureSizeTest {
    @Test
    fun theSizeIsReadFromTheHeader() {
        assertEquals(320 to 200, pictureSize(png(320, 200)))
        // A start, a comment segment to step over, then the frame: height before width.
        assertEquals(640 to 480, pictureSize(bytes(0xff, 0xd8, 0xff, 0xfe, 0, 4, 1, 2, 0xff, 0xc0, 0, 17, 8, 480 shr 8, 480 and 255, 640 shr 8, 640 and 255, 3)))
        assertEquals(1920 to 1080, pictureSize(webp("VP8X", 10, 0, 0, 0, 0, 0, 0, 0, 0x7f, 0x07, 0, 0x37, 0x04, 0)))
        assertEquals(100 to 50, pictureSize(webp("VP8L", 10, 0, 0, 0, 0x2f, 99, 0x40, 12, 0, 0, 0, 0, 0, 0)))
        assertEquals(100 to 50, pictureSize(webp("VP8 ", 10, 0, 0, 0, 0, 0, 0, 0x9d, 0x01, 0x2a, 100, 0, 50, 0)))
    }

    @Test
    fun anythingElseIsNoPicture() {
        assertNull(pictureSize(ByteArray(0)))
        assertNull(pictureSize("GIF89a, and then some more of it".toByteArray()))
        assertNull("cut off", pictureSize(png(1, 1).copyOf(20)))
        assertNull("no frame", pictureSize(bytes(0xff, 0xd8, 0xff, 0xda, 0, 2, 0, 0, 0, 0, 0, 0, 0)))
    }

    @Test
    fun base64IsWhatTheReaderReads() {
        for (size in 0..7) ByteArray(size) { (it * 77 - 100).toByte() }.let { assertArrayEquals(it, decodeBase64(encodeBase64(it))) }
        assertEquals("aGk=", encodeBase64("hi".toByteArray()))
    }

    private fun webp(kind: String, vararg rest: Int) = "RIFF".toByteArray() + ByteArray(4) + "WEBP$kind".toByteArray() + bytes(*rest)

    companion object {
        private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

        /** The first bytes of one: enough for its size. */
        fun png(width: Int, height: Int) = bytes(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 13) + "IHDR".toByteArray() +
            listOf(width, height).flatMap { n -> listOf(n shr 24, n shr 16, n shr 8, n) }.map { it.toByte() }.toByteArray() + bytes(8, 2, 0, 0, 0)
    }
}
