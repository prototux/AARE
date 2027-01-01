package net.prototux.aare.carplay.meeting

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** With a real server, asked the way a car does. */
class CarMeetingTest {
    private val heard = LinkedBlockingQueue<String>()
    private val announced = LinkedBlockingQueue<String>()
    private lateinit var found: (CarRecord) -> Unit
    private val loopback = InetAddress.getLoopbackAddress()
    private val server = ServerSocket(0, 5, loopback)

    private val records = object : ServiceRecords {
        override fun announce(type: String, port: Int, text: Map<String, String>) { announced += "$type $port ${text["id"]}" }
        override fun find(type: String, onFound: (CarRecord) -> Unit) { found = onFound }
        override fun close() { announced += "closed" }
    }
    private val meeting: CarMeeting = CarMeeting(records, server, "aa:bb:cc:dd:ee:ff", object : MeetingListener {
        // As a session that ends at once: it must be allowed from here. Heard last, as another invitation before that is dropped.
        override fun onConnect(to: Receiver) { if (to.port == 1) meeting.failed() else meeting.connected(); heard += "connect ${to.port}" }
        override fun onNewSession() { heard += "new session" }
        override fun onGaveUp(why: String) { heard += why }
        override fun onNote(line: String) {}
    })

    @After
    fun close() = meeting.close()

    private fun ask(request: String): String = Socket(loopback, server.localPort).use { s ->
        s.soTimeout = 5000
        s.getOutputStream().write(request.toByteArray()); s.shutdownOutput()
        s.getInputStream().readBytes().decodeToString().lines().first()
    }
    private fun invite(id: String = "42") = ask("GET /ctrl-int/1/connect HTTP/1.1\r\nHost: phone\r\nairplay-receiver-device-id: $id\r\n\r\n")
    private fun expect(what: String) = assertEquals(what, heard.poll(5, TimeUnit.SECONDS))

    @Test
    fun anInvitation() {
        meeting.told(Receiver(listOf(loopback), 1), "00:00:00:00:00:2A"); meeting.start()
        assertEquals("_carplay-ctrl._tcp ${server.localPort} AA:BB:CC:DD:EE:FF", announced.poll())
        assertEquals("HTTP/1.1 200 OK", invite()); expect("connect 1")
        found(CarRecord(Receiver(listOf(loopback), 2), mapOf("deviceid" to "00:00:00:00:00:2A")))
        invite(); expect("connect 2")
        invite(); expect("new session")
        meeting.close()
        assertEquals("closed", announced.poll())
    }

    @Test
    fun anythingElse() {
        meeting.told(Receiver(listOf(loopback), 1), "00:00:00:00:00:2A"); meeting.start()
        assertEquals("HTTP/1.1 404 Not Found", ask("GET / HTTP/1.1\r\n\r\n"))
        assertEquals("HTTP/1.1 404 Not Found", ask("\r\n\r\n"))
        assertEquals("", ask("GET /ctrl-int/1/connect HTTP/1.1\r\n"))
        assertEquals("", ask("x".repeat(4096)))
        assertEquals("another car's", "HTTP/1.1 200 OK", invite("43"))
        assertNull(heard.poll(100, TimeUnit.MILLISECONDS))
        assertEquals("it still works after all that", "HTTP/1.1 200 OK", invite()); expect("connect 1")
    }
}
