package net.prototux.aare.carplay.meeting.dns

import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet6Address
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.util.Random
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import net.prototux.aare.carplay.meeting.CarRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class DnsTest {
    private val v4 = InetAddress.getByName("192.168.1.5")
    private val v6 = InetAddress.getByName("fe80::5")
    private val its = Announcement(DnsName.of("_carplay-ctrl._tcp.local"), "Phone 1.0", "phone", 7777, mapOf("id" to "AA:BB", "srcvers" to "950.7.1"), listOf(v4, v6))

    @Test
    fun thereAndBack() {
        val m = DnsMessage.decode(its.message(7, listOf(DnsQuestion(DnsName.of("_carplay-ctrl._tcp.local"), DnsMessage.POINTER))).encode())!!
        assertTrue(m.answer); assertEquals(7, m.id); assertEquals(DnsMessage.POINTER, m.questions.single().type)
        val instance = DnsName(listOf("phone 1.0", "_CarPlay-Ctrl", "_tcp", "local"))
        assertEquals("a part may hold a dot, and its case doesn't matter", instance, (m.records[0] as DnsRecord.Pointer).to)
        (m.records[1] as DnsRecord.Service).run { assertEquals(7777, port); assertEquals(DnsName.of("phone.local"), host); assertEquals(120, seconds) }
        assertEquals(mapOf("id" to "AA:BB", "srcvers" to "950.7.1"), (m.records[2] as DnsRecord.Text).entries)
        assertEquals(listOf(v4, v6), m.records.drop(3).map { (it as DnsRecord.Address).address })
        assertEquals(0, DnsMessage.decode(its.goodbye().encode())!!.records.single().seconds)
    }

    @Test
    fun whatItAnswers() {
        fun asks(name: String, type: Int) = its.answers(DnsQuestion(DnsName.of(name), type))
        assertTrue(asks("_carplay-ctrl._tcp.local", DnsMessage.POINTER)); assertTrue(asks("PHONE.local", DnsMessage.ADDRESS6)); assertTrue(asks("phone.local", DnsMessage.ANYTHING))
        assertFalse(asks("_airplay._tcp.local", DnsMessage.POINTER)); assertFalse(asks("phone.local", DnsMessage.TEXT)); assertFalse(asks("_carplay-ctrl._tcp.local", DnsMessage.SERVICE))
    }

    /** As cars send them: names that go on earlier in the message. */
    private fun fromACar(instance: String = "Car"): ByteArray = ByteArrayOutputStream().apply {
        fun u16(vararg v: Int) = v.forEach { write(it shr 8); write(it) }
        fun part(t: String) { write(t.length); write(t.toByteArray()) }
        u16(0, 0x8400, 0, 4, 0, 1)
        part("_airplay"); part("_tcp"); part("local"); write(0); u16(12, 1, 0, 120, instance.length + 3); val name = size(); part(instance); u16(0xC00C)
        u16(0xC000 or name, 33, 0x8001, 0, 120, 12, 0, 0, 7000); val host = size(); part("car"); u16(0xC00C + 14)
        u16(0xC000 or name, 16, 0x8001, 0, 120, 27 + 18); part("deviceid=00:00:00:00:00:2A"); part("features=0x0,0x21")
        u16(0xC000 or name, 47, 0x8001, 0, 120, 2, 0xC00C)
        u16(0xC000 or host, 28, 0x8001, 0, 120, 16); write(InetAddress.getByName("fe80::1").address)
    }.toByteArray()

    @Test
    fun aCarsAnnouncement() {
        val found = ArrayList<CarRecord>()
        val search = ServiceSearch(DnsName.of("_airplay._tcp.local"), scope = 3) { found += it }
        val bytes = fromACar()
        search.take(DnsMessage.decode(bytes)!!)
        val car = found.single()
        assertEquals(7000, car.receiver.port); assertEquals(42L, car.deviceId); assertTrue(car.invites); assertEquals(true, car.isCar)
        assertEquals(3, (car.receiver.addresses.single() as Inet6Address).scopeId)
        search.take(DnsMessage.decode(bytes)!!)
        assertEquals("only when it changes", 1, found.size)
        assertEquals(1, search.questions().size)
    }

    @Test
    fun inPieces() {
        val found = ArrayList<CarRecord>()
        val type = DnsName.of("_airplay._tcp.local")
        val search = ServiceSearch(type, 1) { found += it }
        val all = Announcement(type, "Car", "car", 7000, mapOf("features" to "0x0,0x1"), listOf(v4, v6)).message().records
        fun take(vararg r: DnsRecord) = search.take(DnsMessage(answer = true, records = r.toList()))
        fun asks() = search.questions().map { it.type }
        take(all[0]); assertEquals(listOf(DnsMessage.POINTER, DnsMessage.SERVICE, DnsMessage.TEXT), asks())
        take(all[1], all[2]); assertEquals(listOf(DnsMessage.POINTER, DnsMessage.ADDRESS, DnsMessage.ADDRESS6), asks())
        take(all[3]); assertEquals(1, found.size)
        take(all[4]); assertTrue("its own network's first", found.last().receiver.addresses.first().isLinkLocalAddress)
        take(DnsRecord.Pointer(type, 0, type.child("Car"))); assertEquals(listOf(DnsMessage.POINTER), asks())
    }

    @Test
    fun anythingAtAll() {
        val good = fromACar()
        for (n in 0 until good.size) assertNull("cut off at $n", DnsMessage.decode(good, n))
        // A name that goes on at itself.
        assertNull(DnsMessage.decode(byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0xC0.toByte(), 12, 0, 1, 0, 1)))
        val random = Random(1)
        repeat(20_000) {
            val bad = good.copyOf(); repeat(1 + random.nextInt(4)) { bad[random.nextInt(bad.size)] = random.nextInt(256).toByte() }
            DnsMessage.decode(bad)?.let { m -> ServiceSearch(DnsName.of("_airplay._tcp.local"), 1) {}.run { take(m); questions() } }
        }
    }

    /** Two phones' worth of it on one computer, where that computer lets them. */
    @Test
    fun overTheNetwork() {
        val here = NetworkInterface.getByInetAddress(InetAddress.getLoopbackAddress())
        val port = DatagramSocket().use { it.localPort }
        val sockets = List(2) { MulticastSocket(port) }
        assumeTrue("messages to all get through here", reaches(sockets[0], sockets[1], here, port))
        val (phone, car) = sockets.map { LocalRecords(it, here, "One", "one-$port", onNote = {}, port = port) }
        try {
            val found = LinkedBlockingQueue<CarRecord>()
            phone.find("_airplay._tcp") { found += it }
            car.announce("_airplay._tcp", 7000, mapOf("deviceid" to "00:00:00:00:00:2A"))
            assertEquals(42L, found.poll(5, TimeUnit.SECONDS)?.deviceId)

            // One who asks from a port of its own gets an answer there.
            DatagramSocket().use { s ->
                s.soTimeout = 5000
                val question = DnsMessage(answer = false, questions = listOf(DnsQuestion(DnsName.of("_airplay._tcp.local"), DnsMessage.POINTER)), id = 99).encode()
                s.send(DatagramPacket(question, question.size, InetAddress.getLoopbackAddress(), port))
                val answer = DatagramPacket(ByteArray(2000), 2000).also(s::receive)
                assertEquals(99, DnsMessage.decode(answer.data, answer.length)!!.id)
            }
        } finally { phone.close(); car.close() }
    }

    private fun reaches(from: MulticastSocket, to: MulticastSocket, on: NetworkInterface, port: Int): Boolean = try {
        val group = java.net.InetSocketAddress(InetAddress.getByName("224.0.0.251"), port)
        to.joinGroup(group, on); from.networkInterface = on; to.soTimeout = 500
        from.send(DatagramPacket(byteArrayOf(1), 1, group))
        to.receive(DatagramPacket(ByteArray(9), 9))
        to.leaveGroup(group, on); to.soTimeout = 0
        true
    } catch (_: java.io.IOException) { false }
}
