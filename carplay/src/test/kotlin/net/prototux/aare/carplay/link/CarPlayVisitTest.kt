package net.prototux.aare.carplay.link

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import net.prototux.aare.carplay.meeting.CarRecord
import net.prototux.aare.carplay.meeting.Receiver
import net.prototux.aare.carplay.meeting.ServiceRecords
import net.prototux.aare.link.CarFocus
import net.prototux.aare.link.CarIntroduction
import net.prototux.aare.link.CarLink
import net.prototux.aare.link.CarLinkListener
import net.prototux.aare.link.CarNotices
import net.prototux.aare.link.CarParts
import net.prototux.aare.link.CarSoundFocus
import net.prototux.aare.link.LinkEnd
import net.prototux.aare.link.LinkStage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Real invitations, and connections that do as the test says. */
class CarPlayVisitTest {
    private val loopback = InetAddress.getLoopbackAddress()
    private val server = ServerSocket(0, 5, loopback)
    private val made = LinkedBlockingQueue<Connection>()
    private val heard = LinkedBlockingQueue<String>()
    private lateinit var end: LinkEnd
    private val told = Receiver(listOf(loopback), 7000)

    private val records = object : ServiceRecords {
        override fun announce(type: String, port: Int, text: Map<String, String>) {}
        override fun find(type: String, onFound: (CarRecord) -> Unit) {}
        override fun close() {}
    }
    private val visit = CarPlayVisit(records, server, "AA:BB:CC:DD:EE:FF", connect = { to, listener -> Connection(to, listener).also { made += it } },
        onNote = {}, onOver = { heard += "left" })

    private class Connection(val to: Receiver, val listener: CarLinkListener) : CarLink {
        val asked = LinkedBlockingQueue<String>()
        override var stage = LinkStage.ANSWERING
        override val answered get() = stage > LinkStage.ANSWERING
        override var introduced = false
        override val roundTripMs = -1L
        override val soundFocus = CarSoundFocus { request, _ -> asked += request.name }
        override val notices = object : CarNotices {
            override fun guiding(byPhone: Boolean) { asked += "guiding $byPhone" }
            override fun battery(percent: Int, critical: Boolean, secondsLeft: Int?) {}
            override fun listening(on: Boolean) {}
        }
        override fun start() { asked += "start" }
        override fun stop() { asked += "stop"; ends("closed", null) }
        override fun stopForWirelessOff() = stop()
        fun ends(why: String, error: Throwable? = IOException(why)) { val during = stage; stage = LinkStage.ENDED; listener.onEnded(LinkEnd(why, error, during)) }
        fun runs() { introduced = true; stage = LinkStage.RUNNING; listener.onRunning() }
    }

    private val listener = object : CarLinkListener {
        override fun onNote(line: String) {}
        override fun onCar(car: CarIntroduction): CarParts = error("not here")
        override fun onRunning() { heard += "running" }
        override fun onSoundFocus(focus: CarFocus) {}
        override fun onEnded(end: LinkEnd) { this@CarPlayVisitTest.end = end; heard += "ended" }
    }

    @After
    fun close() = visit.close()

    private fun invite() = Socket(loopback, server.localPort).use { s ->
        s.getOutputStream().write("GET /ctrl-int/1/connect HTTP/1.1\r\n\r\n".toByteArray()); assertEquals(0, s.getInputStream().readBytes().size - OK)
    }
    private val OK = "HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".length
    private fun expect(vararg what: String) = what.forEach { assertEquals(it, heard.poll(5, TimeUnit.SECONDS)) }
    private fun next() = made.poll(5, TimeUnit.SECONDS)!!.also { assertEquals("start", it.asked.poll(5, TimeUnit.SECONDS)) }

    private fun arrive(): CarLink {
        thread { Thread.sleep(20); invite() }
        return visit.link(visit.also { it.told(told, null) }.arrive(), listener).also { it.start() }
    }

    @Test
    fun theSecondTryHolds() {
        val link = arrive()
        val one = next()
        one.stage = LinkStage.SECURING
        one.ends("refused on purpose")
        assertEquals(LinkStage.ANSWERING, link.stage); assertTrue(link.answered); assertFalse(link.introduced)
        assertNull("only when invited again", made.poll(100, TimeUnit.MILLISECONDS))
        invite()
        val two = next()
        two.runs(); expect("running")
        assertEquals(LinkStage.RUNNING, link.stage); assertTrue(link.introduced)
        link.notices.guiding(true); assertEquals("guiding true", two.asked.poll())

        two.ends("the car closed the connection")
        expect("ended", "left")
        assertEquals("the car closed the connection", end.reason); assertEquals(LinkStage.RUNNING, end.during); assertEquals(LinkStage.ENDED, link.stage)
    }

    @Test
    fun stoppedBetweenTwoTries() {
        val link = arrive()
        next().ends("refused on purpose")
        link.stop()
        expect("ended", "left")
        assertNull(end.error)
        link.stop()
        assertNull("only once", heard.poll(50, TimeUnit.MILLISECONDS))
    }

    @Test
    fun stoppedWhileItRuns() {
        val link = arrive()
        next().runs(); expect("running")
        link.stop()
        expect("ended", "left"); assertNull(end.error)
    }

    @Test
    fun theCarWantsANewSession() {
        arrive()
        next().runs(); expect("running")
        invite()
        expect("ended", "left")
        assertEquals("the car asked for a new session", end.error!!.message); assertEquals(LinkStage.RUNNING, end.during)
    }

    @Test
    fun calledOffBeforeTheInvitation() {
        thread { Thread.sleep(50); visit.close() }
        assertEquals("cancelled", assertThrows(IOException::class.java) { visit.arrive() }.message)
        expect("left")
    }
}
