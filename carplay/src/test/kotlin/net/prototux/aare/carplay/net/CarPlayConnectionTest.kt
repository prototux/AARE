package net.prototux.aare.carplay.net

import java.io.IOException
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import net.prototux.aare.carplay.crypto.Signatures
import net.prototux.aare.carplay.input.InputDevice
import net.prototux.aare.carplay.input.InputEvent
import net.prototux.aare.carplay.meeting.Receiver
import net.prototux.aare.carplay.pairing.PairedCar
import net.prototux.aare.carplay.pairing.PhoneIdentity
import net.prototux.aare.carplay.session.CarDisplay
import net.prototux.aare.carplay.session.CarInfo
import net.prototux.aare.carplay.session.PhoneDescription
import net.prototux.aare.carplay.session.SessionCar
import net.prototux.aare.carplay.session.SessionEnd
import net.prototux.aare.carplay.session.SessionHabits
import net.prototux.aare.carplay.sound.SoundEncoder
import net.prototux.aare.carplay.sound.SoundUse
import net.prototux.aare.carplay.video.VideoMessages
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** With real connections and real time, so it only says "about" where time matters. */
class CarPlayConnectionTest {
    private val server = CarServer()
    private val heard = LinkedBlockingQueue<String>()
    private lateinit var screen: ScreenSender
    private lateinit var sound: SoundSender
    private lateinit var end: SessionEnd

    /** Given first by some cars, and never answering. */
    private val nobody = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 2))

    private val network = object : CarNetwork {
        override fun connect(address: InetAddress, port: Int, timeoutMs: Int) = if (address == nobody) throw java.net.ConnectException("refused") else Socket().apply { connect(InetSocketAddress(address, port), timeoutMs) }
        override fun datagrams() = DatagramSocket()
    }

    private val listener = object : ConnectionListener {
        override fun onPaired(car: PairedCar) { heard += "paired" }
        override fun onCar(car: CarInfo, controls: List<InputDevice>, cluster: CarDisplay?) { heard += "car" }
        override fun onClusterShown(on: Boolean) {}
        override fun onScreen(display: CarDisplay, screen: ScreenSender) { this@CarPlayConnectionTest.screen = screen; heard += "screen" }
        override fun onRunning() { heard += "running" }
        override fun onSound(sound: SoundSender) { this@CarPlayConnectionTest.sound = sound; heard += "sound" }
        override fun onNoSound(use: SoundUse, why: String) { heard += "no sound" }
        override fun onSoundPaused(use: SoundUse) {}
        override fun onMicrophone(pcm: ByteArray) {}
        override fun onNoMicrophone(why: String) {}
        override fun onScreenOwner(phone: Boolean) { heard += "screen: ${if (phone) "phone" else "car"}" }
        override fun onSoundOwner(phone: Boolean, forNow: Boolean) {}
        override fun onKeyFrameNeeded(cluster: Boolean) { heard += "key frame" }
        override fun onInput(event: InputEvent) {}
        override fun onVoiceButton() {}
        override fun onShowPhone(address: String?) {}
        override fun onNight(on: Boolean) {}
        override fun onLimited(on: Boolean) {}
        override fun onEnded(end: SessionEnd) { this@CarPlayConnectionTest.end = end; heard += "ended" }
        override fun onNote(line: String) {}
    }

    private var encoder: SoundEncoder? = null
    private val connection = connectionTo(server.port)
    private fun connectionTo(port: Int) = CarPlayConnection(network, Receiver(listOf(nobody, server.address), port), SessionSettings(
        PhoneDescription("Phone", "02:00:00:00:00:01", "02:00:00:00:00:02"), PhoneIdentity("5B4A7E6C-0000-4000-8000-000000000001", Signatures.newSecret(SecureRandom())),
        null, null, SessionHabits(), { encoder ?: throw IOException("no encoder here") }), listener)

    @After
    fun close() = server.close()

    private fun expect(vararg what: String) = what.forEach { assertEquals(it, heard.poll(5, TimeUnit.SECONDS)) }
    private fun until(what: String, true_: () -> Boolean) { val end = System.nanoTime() + 5_000_000_000; while (!true_()) { assertTrue(what, System.nanoTime() < end); Thread.sleep(5) } }

    private fun bring() { connection.start(); expect("paired", "car", "screen", "running") }

    @Test
    fun aPictureAndTheCamera() {
        bring()
        screen.configure(byteArrayOf(0, 0, 0, 1, 0x67, 0x64, 0, 0x28, 1, 0, 0, 0, 1, 0x68, 1), 0, 15)
        val picture = byteArrayOf(0, 0, 0, 1, 0x65, 1, 2, 3)
        screen.send(picture, 0, picture.size, System.nanoTime(), whole = true)
        screen.send(picture, 0, picture.size, System.nanoTime(), whole = false)
        until("configuration, two pictures and a sign of life") { server.screen.size >= 4 }
        assertEquals(listOf(1, 0, 0, 2), server.screen.take(4))

        server.act { asks("changeModes", mapOf("resources" to listOf(mapOf("resourceID" to 1, "transferType" to 3)))) }
        expect("screen: car")
        server.act { asks("changeModes", mapOf("resources" to listOf(mapOf("resourceID" to 1, "transferType" to 4)))) }
        // The second one a second later, by the connection's own clock.
        expect("screen: phone", "key frame", "key frame")

        connection.close()
        expect("ended")
        assertEquals("closed", end.why)
        // The car reads it in its own time.
        until("the goodbye") { synchronized(server.car) { server.car.asked.last() } == "TEARDOWN /" }
    }

    /** Like a real one, it keeps the latest frame, and this one loses the fifth. */
    private class Encoder : SoundEncoder {
        private val kept = ArrayDeque<ByteArray>()
        private var count = 0
        @Volatile var closed = false
        override fun encode(pcm: ByteArray): List<ByteArray> {
            assertEquals(4096, pcm.size)
            if (++count == 5) throw IOException("busy")
            kept += byteArrayOf(count.toByte(), 0, 0)
            return if (kept.size > 1) listOf(kept.removeFirst()) else emptyList()
        }
        override fun close() { closed = true }
    }

    private fun carTakesAac() { server.car.info = SessionCar.INFO + mapOf("audioFormats" to listOf(mapOf("type" to 102, "audioType" to "media", "audioOutputFormats" to (1L shl 23)))) }

    @Test
    fun compressedSound() {
        carTakesAac()
        val made = Encoder().also { encoder = it }
        bring()
        connection.tell { now -> openSound(SoundUse.MUSIC, now) }
        expect("sound")
        until("ten packets") { server.sound.size >= 10 }
        val packets = server.sound.take(10).map { ByteBuffer.wrap(it.bytes) }
        assertEquals((0 until 10).toList(), packets.map { it.getShort(2).toInt() }); assertEquals((0 until 10).map { it * 1024 }, packets.map { it.getInt(4) })
        assertTrue(packets.all { it.get(1).toInt() == 102 && it.capacity() == 12 + 3 + 16 + 8 })
        // In real time: 21 ms each, and one was lost.
        val took = (server.sound[9].at - server.sound[0].at) / 1e6
        assertEquals(213.0, took, 40.0); assertEquals(1, sound.lost)
        connection.tell { now -> closeSound(SoundUse.MUSIC, now) }
        until("the encoder is closed") { made.closed }
        connection.close()
        expect("ended")
    }

    @Test
    fun noEncoder() {
        carTakesAac()
        bring()
        connection.tell { now -> openSound(SoundUse.MUSIC, now) }
        expect("sound", "no sound")
        assertFalse(sound.play(ByteArray(400), 0, 400)); assertEquals(0, server.sound.size)
        connection.close()
        expect("ended")
    }

    @Test
    fun soundInRealTime() {
        bring()
        connection.tell { now -> openSound(SoundUse.MUSIC, now) }
        expect("sound")
        val before = System.nanoTime()
        val pcm = ByteArray(48_000 / 5 * 4) { 1 }
        assertTrue(sound.play(pcm, 0, pcm.size)); assertFalse("no more than 200 ms wait", sound.play(pcm, 0, pcm.size))
        Thread.sleep(1100)
        // 136 packets a second, of sound or silence.
        val packets = server.sound.toList()
        val expected = (System.nanoTime() - before) / 1e9 * 48_000 / 352
        assertEquals(expected, packets.size.toDouble(), expected * 0.15)
        assertEquals(packets.indices.toList(), packets.map { ByteBuffer.wrap(it.bytes).getShort(2).toInt() })
        assertTrue(sound.hasRoom(pcm.size))
        assertEquals(0x90, server.syncs.first().bytes[0].toInt() and 0xFF); assertEquals(2, server.syncs.size)
        assertEquals(1, server.signs.size); assertEquals(4, server.signs.first().bytes.size)

        connection.tell { now -> closeSound(SoundUse.MUSIC, now) }
        Thread.sleep(50)
        val then = server.sound.size
        Thread.sleep(50)
        assertEquals(then, server.sound.size)
        connection.close()
        expect("ended")
    }

    @Test
    fun theCarsClock() {
        bring()
        val port = synchronized(server.car) { server.car.bodies["SETUP /setup"]!!.int("timingPort")!! }
        val answer = ByteBuffer.wrap(server.askTime(port))
        assertEquals(42L, answer.getLong(8)); assertTrue(answer.getLong(16) <= answer.getLong(24))
        connection.close()
        expect("ended")
    }

    @Test
    fun theCarHangsUp() {
        bring()
        server.hangUp()
        expect("ended")
        assertTrue(end.why, end.why.startsWith("the c"))
        connection.close(); connection.tell { error("it's over") }
        assertEquals("ended only once", null, heard.poll(50, TimeUnit.MILLISECONDS))
    }

    @Test
    fun nobodyThere() {
        // Not the made-up car's: one that just closed can still take a last connection.
        connectionTo(ServerSocket(0, 1, server.address).use { it.localPort }).start()
        expect("ended")
        assertTrue(end.why, end.why.startsWith("no connection to the car"))
    }

    @Test
    fun aSlowCarGetsAWholePictureNext() {
        var asked = 0
        // Never started, so nothing leaves.
        val slow = ScreenSender(Socket(), VideoMessages.old(1), 1, 1, false, onKeyFrameNeeded = { asked++ }, onLost = {})
        val picture = byteArrayOf(0, 0, 1, 0x65, 1)
        fun send(whole: Boolean) = slow.send(picture, 0, picture.size, 0, whole)
        send(false)
        assertEquals("it needs a whole one first", 1, slow.dropped); assertEquals(0, asked)
        send(true); repeat(3) { send(false) }
        assertEquals(1, slow.dropped)
        send(false)
        assertEquals("all that waited, and this one", 6, slow.dropped); assertEquals(1, asked)
        send(false)
        assertEquals(7, slow.dropped); assertEquals("asked for once", 1, asked)
        repeat(5) { send(true) }
        assertEquals("a whole one replaces what waits", 11, slow.dropped); assertEquals(1, asked)
        slow.close()
        send(true)
    }
}
