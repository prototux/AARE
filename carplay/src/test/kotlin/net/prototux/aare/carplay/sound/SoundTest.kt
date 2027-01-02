package net.prototux.aare.carplay.sound

import java.nio.ByteBuffer
import java.nio.ByteOrder
import net.prototux.aare.carplay.crypto.SealedBox
import net.prototux.aare.carplay.session.CarInfo
import net.prototux.aare.carplay.session.Dict
import net.prototux.aare.carplay.session.PhoneClock
import net.prototux.aare.carplay.session.PropertyList
import net.prototux.aare.carplay.session.SessionSetup
import net.prototux.aare.link.SoundFormat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SoundTest {
    private val secret = ByteArray(32) { (it * 7).toByte() }
    private val stereo = SoundFormat(48_000, 2)

    private fun sent(values: Map<String, Any>) = PropertyList.decode(PropertyList.encode(values))!!
    private fun offer(formats: List<Map<String, Any>>, latencies: List<Map<String, Any>> = emptyList()) =
        CarInfo.of(sent(mapOf("audioFormats" to formats, "audioLatencies" to latencies))).sound
    private fun entry(type: Int, title: String?, output: Long = 0, input: Long = 0) =
        listOfNotNull("type" to type, title?.let { "audioType" to it }, "audioOutputFormats" to output, "audioInputFormats" to input).toMap()
    private fun bits(vararg of: Int) = of.sumOf { 1L shl it }

    // ------------------------------------------------------------------ what the car takes

    @Test
    fun theBestFormatForEachUse() {
        val car = offer(
            listOf(entry(100, "media", bits(11, 15, 22)), entry(100, "telephony", bits(4, 28), bits(4, 6)), entry(101, "default", bits(4)), entry(100, "compatibility", bits(11))),
            listOf(mapOf("type" to 100, "audioType" to "media", "outputLatencyMicros" to 90_000), mapOf("type" to 100, "audioType" to "telephony", "outputLatencyMicros" to 40_000)),
        )
        assertEquals(CarFormat(stereo, 100), car.output(SoundUse.MUSIC)); assertEquals(CarFormat(SoundFormat(16_000, 1), 100), car.output(SoundUse.CALL)); assertEquals(CarFormat(SoundFormat(16_000, 1), 101), car.output(SoundUse.PROMPT))
        assertEquals(SoundFormat(24_000, 1), car.input(SoundUse.CALL)?.sound); assertNull(car.input(SoundUse.MUSIC))
        // Nothing of its own for the assistant: the general entry.
        assertEquals(SoundFormat(44_100, 2), car.output(SoundUse.ASSISTANT)?.sound)
        assertEquals(250, car.latencyMs(SoundUse.MUSIC)); assertEquals(40, car.latencyMs(SoundUse.CALL)); assertEquals(0, car.latencyMs(SoundUse.PROMPT))
    }

    @Test
    fun compressedMusic() {
        // A stream for just that goes first, whatever the main one takes.
        val car = offer(listOf(entry(100, "media", bits(15)), entry(102, "media", bits(22, 23)), entry(101, "default", bits(15))), listOf(mapOf("type" to 102, "audioType" to "media", "outputLatencyMicros" to 900_000)))
        val music = car.output(SoundUse.MUSIC)!!
        assertEquals(CarFormat(stereo, 102, compressed = true), music); assertEquals(100, car.output(SoundUse.ASSISTANT)?.stream ?: 100)
        val setup = sent(SessionSetup.sound(car, SoundUse.MUSIC, music, 9)).dicts("streams").single()
        assertEquals(102, setup.int("type")); assertEquals("media", setup.string("audioType")); assertEquals(1L shl 23, setup.long("audioFormat")); assertEquals(1024, setup.int("spf")); assertEquals(900, setup.int("audioLatencyMs"))
        assertEquals(CarFormat(SoundFormat(44_100, 2), 102, compressed = true), offer(listOf(entry(102, "media", bits(22)))).output(SoundUse.MUSIC))
        // One the phone can't use, and a main stream that takes nothing else.
        assertEquals(CarFormat(stereo, 100), offer(listOf(entry(102, "media", bits(25)), entry(100, "media", bits(15)))).output(SoundUse.MUSIC))
        assertEquals(CarFormat(stereo, 100, compressed = true), offer(listOf(entry(100, "media", bits(22, 23)))).output(SoundUse.MUSIC))
    }

    @Test
    fun aCarWithoutSound() {
        val car = offer(listOf(entry(100, "media", bits(25)), entry(100, "telephony", bits(4))))
        assertNull(car.output(SoundUse.MUSIC)); assertNull(car.output(SoundUse.PROMPT))
        // Music isn't played through the calls' entry.
        assertNull(offer(listOf(entry(100, "telephony", bits(15)))).output(SoundUse.MUSIC))
        assertEquals(SoundFormat(44_100, 2), offer(listOf(entry(100, null, bits(11)))).output(SoundUse.MUSIC)?.sound)
        assertNull(offer(emptyList()).output(SoundUse.MUSIC))
    }

    @Test
    fun theStreamsSetup() {
        val car = offer(listOf(entry(100, "compatibility", bits(15)), entry(101, "guidance", bits(14))))
        val music = sent(SessionSetup.sound(car, SoundUse.MUSIC, CarFormat(stereo, 100), 9)).dicts("streams").single()
        // Said to be music whatever entry it came from: one car stayed silent otherwise.
        assertEquals("media", music.string("audioType")); assertEquals(1L shl 15, music.long("audioFormat")); assertEquals(352, music.int("spf"))
        assertEquals(false, music.bool("input")); assertFalse("dataPort" in music)
        assertEquals("guidance", sent(SessionSetup.sound(car, SoundUse.PROMPT, CarFormat(SoundFormat(48_000, 1), 101), 9)).dicts("streams").single().string("audioType"))
        val call = sent(SessionSetup.sound(car, SoundUse.CALL, CarFormat(SoundFormat(16_000, 1), 100), 9, microphonePort = 50_123)).dicts("streams").single()
        assertEquals(true, call.bool("input")); assertEquals(50_123, call.int("dataPort"))

        val ports = SessionSetup.soundPorts(100, sent(mapOf("streams" to listOf(mapOf("type" to 101, "dataPort" to 1), mapOf("type" to 100, "dataPort" to 6000, "controlPort" to 6001)))))!!
        assertEquals(6000, ports.data); assertEquals(6001, ports.sync)
        assertNull(SessionSetup.soundPorts(100, sent(mapOf("streams" to emptyList<Any>()))))
        assertEquals(9L, sent(SessionSetup.end(SoundUse.MUSIC, 100, CarSoundOffer.of(Dict(emptyMap<String, Any>())), 9)).dicts("streams").single().long("streamConnectionID"))
    }

    // ------------------------------------------------------------------ packets

    /** [count] samples on each side, every byte different from its neighbour's. */
    private fun pcm(count: Int) = ByteArray(count * 4) { (it * 31 + it / 256).toByte() }
    private fun swapped(b: ByteArray) = ByteArray(b.size) { b[it xor 1] }

    /** The PCM the car plays of [packet], with the number it expects. */
    private fun carHears(packet: ByteArray, number: Int): ByteArray {
        val head = ByteBuffer.wrap(packet)
        assertEquals(0x80, head.get(0).toInt() and 0xFF); assertEquals(100, head.get(1).toInt()); assertEquals(number, head.getShort(2).toInt()); assertEquals(number * 352, head.getInt(4)); assertEquals(0, head.getInt(8))
        assertEquals(number.toLong(), ByteBuffer.wrap(packet, packet.size - 8, 8).order(ByteOrder.LITTLE_ENDIAN).long)
        val nonce = ByteArray(4) + packet.copyOfRange(packet.size - 8, packet.size)
        return swapped(SoundPackets.key(secret, 5).open(nonce, packet.copyOfRange(12, packet.size - 8), packet.copyOfRange(4, 12))!!)
    }

    @Test
    fun theCarHearsWhatWasPlayed() {
        val all = pcm(352 * 5 + 100)
        for (chunk in listOf(4, 1000, 1408, 4096, all.size)) {
            val phone = SoundPackets(CarFormat(stereo, 100), SoundPackets.key(secret, 5))
            val packets = all.indices.step(chunk).flatMap { phone.add(all, it, minOf(chunk, all.size - it), 0) }
            // The last 100 samples wait for more.
            assertEquals(5, packets.size); assertEquals(12 + 1408 + 16 + 8, packets[0].size)
            assertArrayEquals(all.copyOf(352 * 5 * 4), packets.withIndex().map { (i, p) -> carHears(p, i) }.reduce(ByteArray::plus))
        }
    }

    @Test
    fun whenASampleWasMade() {
        val phone = SoundPackets(CarFormat(stereo, 100), null)
        val first = ByteBuffer.wrap(phone.sync(990_000_000))
        assertEquals(0x90D40000.toInt(), first.getInt(0)); assertEquals(0, first.getInt(4)); assertEquals(20, first.capacity())
        assertEquals("the sound starts now", PhoneClock.time(990_000_000), first.getLong(8))
        // 480 samples are 10 ms: one packet of 352 leaves, 128 wait.
        phone.add(pcm(480), 0, 480 * 4, 1_000_000_000)
        val second = ByteBuffer.wrap(phone.sync(0))
        assertEquals(0x80D40001.toInt(), second.getInt(0)); assertEquals(352, second.getInt(4)); assertEquals(352, second.getInt(16))
        assertEquals(PhoneClock.time(1_000_000_000 + 352 * 1_000_000_000L / 48_000), second.getLong(8))
        // The next 10 ms come on time: 960 samples, two packets sent, and the clock agrees to a sample.
        phone.add(pcm(480), 0, 480 * 4, 1_010_000_000)
        val third = ByteBuffer.wrap(phone.sync(0))
        assertEquals(704, third.getInt(4))
        assertEquals(1_000_000_000 + 704 * 1_000_000_000.0 / 48_000, (third.getLong(8) ushr 32) * 1e9 + (third.getLong(8) and 0xFFFF_FFFFL) / 4.294967296, 20_000.0)
    }

    @Test
    fun compressedPackets() {
        val phone = SoundPackets(CarFormat(stereo, 102, compressed = true), null)
        phone.sync(0)
        val first = ByteBuffer.wrap(phone.add(byteArrayOf(1, 2, 3), 5_000_000_000)); val second = ByteBuffer.wrap(phone.add(ByteArray(700), 5_021_333_333))
        // The frame as it is, and the time goes on by its samples, not by its bytes.
        assertArrayEquals(byteArrayOf(1, 2, 3), first.array().copyOfRange(12, 15)); assertEquals(102, first.get(1).toInt())
        assertEquals(0, first.getInt(4)); assertEquals(1024, second.getInt(4)); assertEquals(712, second.capacity())
        val sync = ByteBuffer.wrap(phone.sync(0))
        assertEquals(2048, sync.getInt(4)); assertEquals(PhoneClock.time(5_021_333_333 + 1024 * 1_000_000_000L / 48_000), sync.getLong(8))
    }

    @Test
    fun anOldCarsPacketsAreOpen() {
        val packet = SoundPackets(CarFormat(SoundFormat(16_000, 1), 101), null).add(ByteArray(704) { it.toByte() }, 0, 704, 0).single()
        assertEquals(12 + 704, packet.size); assertEquals(101, packet[1].toInt()); assertEquals(1, packet[12].toInt()); assertEquals(0, packet[13].toInt())
    }

    // ------------------------------------------------------------------ the microphone

    private fun carSpeaks(number: Long, pcm: ByteArray, stream: Long = 5): ByteArray {
        val head = ByteBuffer.allocate(12).put(0x80.toByte()).put(100).putShort(number.toShort()).putInt((number * 320).toInt()).putInt(3).array()
        val nonce = SealedBox.nonce(number)
        return head + MicPackets.key(secret, stream).seal(nonce, swapped(pcm), head.copyOfRange(4, 12)) + nonce.copyOfRange(4, 12)
    }

    @Test
    fun theMicrophone() {
        val phone = MicPackets(MicPackets.key(secret, 5))
        val pcm = pcm(80)
        assertArrayEquals(pcm, phone.read(carSpeaks(0, pcm)))
        // In a longer buffer, after one that got lost.
        assertArrayEquals(pcm, phone.read(carSpeaks(2, pcm) + ByteArray(50), 12 + 320 + 24))
        assertNull("late", phone.read(carSpeaks(1, pcm))); assertNull("twice", phone.read(carSpeaks(2, pcm)))
        assertNull("of another stream", phone.read(carSpeaks(3, pcm, stream = 6)))
        assertNull("changed", phone.read(carSpeaks(4, pcm).also { it[20] = (it[20] + 1).toByte() }))
        assertNull("too short", phone.read(ByteArray(20)))
        // None of those stop the next.
        assertArrayEquals(pcm, phone.read(carSpeaks(3, pcm)))
        assertArrayEquals(byteArrayOf(2, 1), MicPackets(null).read(ByteArray(12) + byteArrayOf(1, 2)))
    }
}
