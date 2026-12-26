package net.prototux.aare.car

import net.prototux.aare.aap.InputMsg
import net.prototux.aare.aap.SensorMsg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.GZIPInputStream

class CarRecorderTest {
    @get:Rule val folder = TemporaryFolder()

    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    private fun recorded(maxBytes: Long = Long.MAX_VALUE, session: (CarRecorder) -> Unit): List<String> {
        val file = File(folder.root, "car/x.txt.gz")
        CarRecorder(file, maxBytes).run { session(this); close(); awaitClosed() }
        return GZIPInputStream(file.inputStream()).bufferedReader().readLines()
    }

    @Test
    fun aLinePerMessageWithItsBytes() {
        val lines = recorded {
            it.onMessage(true, "sensors", 8, SensorMsg.BATCH, bytes(0x1a, 0x02, 0x08, 0xff))
            it.onMessage(false, "input", 2, InputMsg.INPUT_FEEDBACK, bytes())
        }
        assertEquals(2, lines.size)
        assertTrue(lines[0], lines[0].endsWith("rx sensors#8 SENSOR_BATCH 0x8003 4 bytes: 1a0208ff"))
        assertTrue(lines[1], " tx input#2 INPUT_FEEDBACK " in lines[1])
    }

    /** Speed and gear take turns: each repeats its own last value. */
    @Test
    fun repeatsAreCountedPerSensor() {
        val speed = bytes(0x1a, 1); val gear = bytes(0x42, 5)
        val lines = recorded { r ->
            repeat(3) { r.onMessage(true, "sensors", 8, SensorMsg.BATCH, speed); r.onMessage(true, "sensors", 8, SensorMsg.BATCH, gear) }
            r.onMessage(true, "sensors", 8, SensorMsg.BATCH, bytes(0x1a, 2))
        }
        assertEquals(4, lines.size)
        assertTrue(lines[2], "(the one before came 2 more times): 1a02" in lines[2])
        assertTrue(lines[3], "2 more times" in lines[3])
    }

    @Test
    fun secretsStayOut() {
        val lines = recorded {
            it.onMessage(true, "wifi", 12, 0x8002, "password".toByteArray())
            it.onMessage(false, "playback", 10, 0x8003, "a song".toByteArray())
        }
        assertEquals(2, lines.count { it.endsWith("bytes: left out") })
        assertFalse(lines.any { "password".toByteArray().joinToString("") { b -> "%02x".format(b) } in it })
    }

    @Test
    fun aFullFileStaysReadable() {
        val lines = recorded(maxBytes = 1) { r -> repeat(5) { r.onMessage(true, "sensors", 8, SensorMsg.BATCH, bytes(it)) } }
        assertEquals("the file is full", lines.last())
        assertEquals(2, lines.size)
    }

    /** Hours of a drive can be left once the file is full: they cost nothing. */
    @Test
    fun afterTheEndNothingIsTaken() {
        val file = File(folder.root, "car/full.txt.gz")
        val r = CarRecorder(file, maxBytes = 1)
        r.onMessage(true, "sensors", 8, SensorMsg.BATCH, bytes(1))
        val until = System.currentTimeMillis() + 5_000
        while (r.recording && System.currentTimeMillis() < until) Thread.sleep(5)
        assertFalse(r.recording)
        r.close(); r.awaitClosed()
        assertEquals(2, GZIPInputStream(file.inputStream()).bufferedReader().readLines().size)
    }
}
