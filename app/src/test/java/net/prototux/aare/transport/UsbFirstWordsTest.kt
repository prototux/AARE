package net.prototux.aare.transport

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream

/** The log's two times of a new USB link: AARE listening, and the head unit's version request. */
class UsbFirstWordsTest {
    private var now = 50_000L
    private val notes = mutableListOf<String>()

    /** A head unit whose every word takes it three seconds. */
    private fun slow(bytes: ByteArray) = object : ByteArrayInputStream(bytes) {
        override fun read(b: ByteArray, off: Int, len: Int): Int { now += 3_000; return super.read(b, off, len) }
    }

    @Test fun timesCountFromTheAnnouncement() {
        val input = UsbFirstWords(slow(ByteArray(8) { it.toByte() }), announcedAt = 49_880, now = { now }, note = { notes += it })
        val b = ByteArray(4)
        assertEquals(4, input.read(b, 0, 4))
        assertArrayEquals("nothing is lost on the way", byteArrayOf(0, 1, 2, 3), b)
        input.read(b, 0, 4)
        assertArrayEquals(byteArrayOf(4, 5, 6, 7), b)
        assertEquals("once each", listOf("USB: AARE listens 120 ms after Android announced the head unit",
            "USB: the head unit's first word came 3120 ms after Android announced the head unit"), notes)
    }

    @Test fun withoutAnAnnouncementTheyCountFromTheOpening() {
        val input = UsbFirstWords(slow(ByteArray(4)), announcedAt = null, now = { now }, note = { notes += it })
        now += 5
        input.read(ByteArray(4), 0, 4)
        assertEquals(listOf("USB: AARE listens 5 ms after AARE opened the link", "USB: the head unit's first word came 3005 ms after AARE opened the link"), notes)
    }

    @Test fun aLinkThatEndsWithoutAWordSaysSo() {
        val input = UsbFirstWords(slow(ByteArray(0)), announcedAt = 50_000, now = { now }, note = { notes += it })
        assertEquals(-1, input.read(ByteArray(4), 0, 4))
        assertEquals(listOf("USB: AARE listens 0 ms after Android announced the head unit"), notes)
    }
}
