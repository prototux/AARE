package net.prototux.aare.carplay.session

import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TextMessageTest {
    @Test
    fun aRequestAsItIsSent() {
        assertEquals("GET /info RTSP/1.0\r\nCSeq: 3\r\nContent-Length: 0\r\n\r\n", String(TextMessage("GET /info RTSP/1.0", listOf("CSeq" to "3")).encode()))
    }

    @Test
    fun theReadersGetWhatWasSent() {
        val stream = TextMessage("RTSP/1.0 200 OK", listOf("CSeq" to "1", "Content-Type" to TextMessage.PLIST), ByteArray(500) { it.toByte() }).encode() +
            "\r\n".toByteArray() + TextMessage("POST rtsp://[fe80::1]:7000/command?x=1 RTSP/1.0", listOf("cseq" to "9")).encode() + "RTSP/1.0 403 Forbidden\r\n\r\n".toByteArray()
        for (size in listOf(1, 2, 3, 7, 64, 511, stream.size)) {
            val reader = TextReader()
            val (a, b, c) = stream.toList().chunked(size).flatMap { reader.read(it.toByteArray()) }
            assertTrue(a.isAnswer); assertEquals(200, a.status); assertArrayEquals(ByteArray(500) { it.toByte() }, a.body)
            assertFalse(b.isAnswer); assertEquals("POST", b.method); assertEquals("/command", b.path); assertEquals("9", b.header("CSeq")); assertNull(b.status)
            assertEquals(403, c.status); assertEquals(0, c.body.size)
        }
    }

    @Test
    fun theAnswerToACar() {
        val ask = TextMessage("POST /command RTSP/1.0", listOf("CSeq" to "12"))
        assertEquals("RTSP/1.0 200 OK\r\nCSeq: 12\r\nContent-Length: 0\r\n\r\n", String(ask.answer().encode()))
        val answer = TextReader().read(ask.answer(mapOf("status" to 0)).encode()).single()
        assertEquals(TextMessage.PLIST, answer.header("content-type")); assertEquals(0, PropertyList.decode(answer.body)!!.int("status"))
    }

    @Test
    fun aStreamThatMakesNoSense() {
        for (size in listOf("-1", "99999999999", "many")) assertThrows(IOException::class.java) { TextReader().read("GET / RTSP/1.0\r\nContent-Length: $size\r\n\r\n".toByteArray()) }
        assertThrows(IOException::class.java) { TextReader().read(ByteArray(70_000) { 'a'.code.toByte() }) }
    }
}
