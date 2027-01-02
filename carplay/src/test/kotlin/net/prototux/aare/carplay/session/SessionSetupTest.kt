package net.prototux.aare.carplay.session

import java.nio.ByteBuffer
import java.security.SecureRandom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionSetupTest {
    private val phone = PhoneDescription("Phone", "02:00:00:00:00:01", "02:00:00:00:00:02")
    private val screen = CarDisplay("a", 800, 480, null, null, 30, cluster = false)
    private val cluster = CarDisplay(2L, 400, 400, null, null, 30, cluster = true)

    private fun sent(body: Map<String, Any>) = PropertyList.decode(PropertyList.encode(body))!!
    private fun answer(vararg values: Pair<String, Any>) = sent(mapOf(*values))

    @Test
    fun theSession() {
        val first = sent(SessionSetup.session(phone, 40_000, listOf("viewAreas")))
        assertEquals("02:00:00:00:00:01", first.string("deviceID")); assertEquals(40_000, first.int("timingPort")); assertEquals(listOf("viewAreas"), first.strings("features"))
        assertNotEquals(first.string("sessionUUID"), sent(SessionSetup.session(phone, 40_000, emptyList())).string("sessionUUID"))

        val session = SessionSetup.session(answer("eventPort" to 50_001, "keepAlivePort" to 0, "enabledFeatures" to listOf("viewAreas")))!!
        assertEquals(50_001, session.eventPort); assertNull(session.keepAlivePort); assertEquals(listOf("viewAreas"), session.features)
        assertNull(SessionSetup.session(answer("timingPort" to 1)))
    }

    @Test
    fun aScreen() {
        val stream = sent(SessionSetup.screen(screen, 77)).dicts("streams").single()
        assertEquals(110, stream.int("type")); assertEquals(77L, stream.long("streamConnectionID")); assertEquals("a", stream.raw("uuid"))
        // A number stays a number.
        assertEquals(2L, sent(SessionSetup.screen(cluster, 78)).dicts("streams").single().raw("uuid"))
        assertEquals(111, sent(SessionSetup.screen(cluster, 78)).dicts("streams").single().int("type"))

        val both = answer("streams" to listOf(mapOf("type" to 111, "dataPort" to 7001), mapOf("type" to 110, "dataPort" to 7000)))
        assertEquals(7000, SessionSetup.screenPort(screen, both)); assertEquals(7001, SessionSetup.screenPort(cluster, both))
        assertEquals(7002, SessionSetup.screenPort(screen, answer("streams" to listOf(mapOf("dataPort" to 7002)))))
        assertNull(SessionSetup.screenPort(screen, answer()))
    }

    @Test
    fun everyCarReadsAStreamsNumberTheSame() {
        val random = SecureRandom()
        repeat(1000) { assertTrue(SessionSetup.newStream(random) in 1 until (1L shl 53)) }
    }

    @Test
    fun theClock() {
        assertEquals((3L shl 32) or 0x8000_0000L, PhoneClock.time(3_500_000_000))
        val question = ByteBuffer.allocate(40).put(0x80.toByte()).put(0xD2.toByte()).putShort(7).putLong(24, 0x1122334455667788).array()
        val answer = ByteBuffer.wrap(PhoneClock.answer(question, 32, arrived = 1_000_000_000, now = 1_250_000_000)!!)
        assertEquals(32, answer.capacity()); assertEquals(0x80D30007.toInt(), answer.getInt(0))
        assertEquals(0x1122334455667788, answer.getLong(8)); assertEquals(1L shl 32, answer.getLong(16)); assertEquals((1L shl 32) or 0x4000_0000L, answer.getLong(24))
        assertNull(PhoneClock.answer(question, 31, 0, 0))
        assertNull(PhoneClock.answer(answer.array(), 32, 0, 0))
    }
}
