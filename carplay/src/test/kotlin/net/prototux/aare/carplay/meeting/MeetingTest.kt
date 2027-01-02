package net.prototux.aare.carplay.meeting

import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeetingTest {
    private val heard = ArrayList<String>()
    private val meeting = Meeting(object : Meeting.Listener {
        override fun onConnect(to: Receiver) { heard += "connect ${to.port}" }
        override fun onNewSession() { heard += "new session" }
        override fun onGaveUp(why: String) { heard += why }
        override fun onNote(line: String) {}
    })
    private val told = receiver(7000)
    private fun receiver(port: Int) = Receiver(listOf(InetAddress.getLoopbackAddress()), port)
    private fun record(port: Int, features: String? = "0x0,0x21", id: String = "00:00:00:00:00:2A") =
        CarRecord(receiver(port), listOfNotNull("deviceid" to id, features?.let { "features" to it }).toMap())
    private fun heard(vararg what: String) { assertEquals(what.toList(), heard); heard.clear() }

    @Test
    fun theCarInvites() {
        meeting.begin(0); meeting.told(told, 42, 0)
        assertEquals(4000, meeting.tick(0))
        meeting.invited(42, 500); heard("connect 7000")
        meeting.connected()
        assertEquals("nothing more to wait for", Long.MAX_VALUE, meeting.tick(100_000)); heard()
        meeting.invited(42, 100_000); heard("new session")
    }

    @Test
    fun itNeverInvites() {
        meeting.begin(0); meeting.told(told, 42, 0)
        meeting.tick(3999); heard()
        meeting.tick(4000); heard("connect 7000")
        meeting.failed(5000)
        // Not again by itself, only when invited.
        assertEquals(35_000, meeting.tick(5000)); heard()
        meeting.seen(record(7001), 6000); meeting.tick(34_999); heard()
        meeting.tick(35_000); heard("the car took no connection (1 tried, never invited)")
        meeting.invited(42, 36_000); heard()
    }

    @Test
    fun itRefusesTheFirstOnPurpose() {
        meeting.begin(0); meeting.told(told, 42, 0)
        meeting.invited(42, 1000); heard("connect 7000")
        meeting.failed(1100); meeting.tick(1100); heard()
        meeting.invited(42, 20_500); heard("connect 7000")
    }

    @Test
    fun invitedWhileOneFails() {
        meeting.begin(0); meeting.told(told, 42, 0)
        meeting.invited(42, 1000); meeting.invited(42, 2000); heard("connect 7000")
        meeting.failed(3000); heard("connect 7000")
        meeting.invited(42, 4000)
        meeting.failed(24_000); heard()
        assertEquals("too old to follow", 54_000, meeting.tick(24_000))
    }

    @Test
    fun onlyItsRecordTellsWhere() {
        meeting.begin(0)
        assertEquals(30_000, meeting.tick(0))
        meeting.invited(null, 1000); heard()
        meeting.seen(record(7001), 1500); heard("connect 7001")
    }

    @Test
    fun itTellsBeforeThePhoneIsThere() {
        meeting.told(told, 42, 0)
        meeting.begin(10_000)
        assertEquals("time for its invitation", 14_000, meeting.tick(10_000)); heard()
    }

    @Test
    fun itTellsLate() {
        meeting.begin(0)
        meeting.invited(42, 1000); heard()
        meeting.told(told, 42, 25_000); heard("connect 7000")
        meeting.failed(26_000)
        meeting.told(receiver(7005), 42, 27_000); meeting.invited(42, 28_000)
        heard("connect 7000")
    }

    @Test
    fun itTellsLateAndNeverInvites() {
        meeting.begin(0)
        meeting.told(told, 42, 25_000)
        assertEquals(29_000, meeting.tick(25_000))
        meeting.tick(29_000); heard("connect 7000")
    }

    @Test
    fun itsRecord() {
        meeting.begin(0)
        meeting.seen(record(7001), 1000); assertEquals(4000, meeting.tick(1000)); heard()
        // The same one again doesn't put it off.
        meeting.seen(record(7001), 2000); assertEquals(4000, meeting.tick(2000))
        meeting.tick(4000); heard("connect 7001")
    }

    @Test
    fun aCarThatWaitsForThePhone() {
        meeting.begin(0); meeting.told(told, 42, 0)
        meeting.seen(record(7001, "0x0,0x1"), 100); heard("connect 7001")
        meeting.failed(200)
        meeting.seen(record(7001, "0x0,0x1"), 300); heard()
    }

    @Test
    fun someoneElse() {
        meeting.begin(0); meeting.told(told, 42, 0)
        meeting.seen(record(5000, id = "00:00:00:00:00:2B"), 100); meeting.invited(43, 200); heard()
        meeting.tick(4000); heard("connect 7000")
    }

    @Test
    fun nobody() {
        meeting.begin(0)
        meeting.seen(record(5000, "0x0,0x0"), 100)
        meeting.tick(30_000); heard("the car didn't show up on its network")
    }

    @Test
    fun whatARecordSays() {
        record(1, "0x44540380,0x61").run { assertEquals(true, isCar); assertTrue(invites); assertEquals(42L, deviceId) }
        assertFalse(record(1, "0x44540380,0x1").invites)
        record(1, null).run { assertNull(isCar); assertTrue(invites) }
        record(1, "what,0x1").run { assertNull(isCar) }
        record(1, "0x1").run { assertEquals(false, isCar) }
        assertNull(record(1, id = "not an id").deviceId)
    }

    @Test
    fun addresses() {
        val here = NetworkInterface.getByInetAddress(InetAddress.getLoopbackAddress())
        assertEquals("192.168.1.2", Receiver.address("192.168.1.2\u0000\u0000\u0000", null)!!.hostAddress)
        val local = Receiver.address("fe80::1%wlan1", here) as Inet6Address
        assertEquals(here.index, local.scopeId)
        assertEquals(0, (Receiver.address("fd00::1", here) as Inet6Address).scopeId)
        for (bad in listOf("car.local", "", "999.1.1.1", "beef", ":::::")) assertNull(bad, Receiver.address(bad, here))
    }
}
