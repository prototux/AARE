package net.prototux.aare.headunit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundIntakeTest {
    /** Sends [n] messages of 40 ms each from [from] on, in real time; the acks' waits. */
    private fun SoundIntake.play(from: Long, n: Int, loud: Boolean = true) = (0 until n).map { take(from + it * 40, 40.0, loud) }

    @Test fun aFirstStreamIsHeardWhole() {
        val s = SoundIntake("media", slowRestartMs = 3000)
        assertNull(s.report(0))
        assertEquals("sound media: stream 1 starts", s.start(1000))
        assertTrue(s.play(1000, 50).all { it == 0L })
        assertEquals("sound media: heard 2.0 of 2.0 s", s.report(3000))
    }

    @Test fun silenceIsNotHeard() {
        val s = SoundIntake("media")
        s.start(0)
        s.play(0, 50, loud = false)
        assertEquals("sound media: heard 0.0 of 2.0 s", s.report(2000))
        assertFalse(SoundIntake.isLoud(ByteArray(64), 0, 64))
        assertTrue(SoundIntake.isLoud(ByteArray(64) { 0x20 }, 0, 64))
    }

    @Test fun aQuickRestartIsTakenAtASixthOfItsSpeed() {
        val s = SoundIntake("media", slowRestartMs = 3000)
        s.start(0)
        s.play(0, 50)
        s.stop(2000)
        s.report(4400)
        assertEquals("sound media: stream 2 starts, 2.4 s after the last one: TOO SOON, taken at a sixth of its speed", s.start(4400))
        // Acks come 240 ms apart where the messages come 40 ms apart.
        assertEquals(listOf(240L, 440L, 640L), s.play(4400, 3))
        s.play(4520, 57)
        assertEquals("sound media: heard 0.4 of 2.4 s", s.report(6800))
    }

    @Test fun aRestartAfterARestIsHeardWhole() {
        val s = SoundIntake("media", slowRestartMs = 3000)
        s.start(0)
        s.stop(2000)
        s.report(8000)
        assertEquals("sound media: stream 2 starts, 6.0 s after the last one", s.start(8000))
        assertTrue(s.play(8000, 50).all { it == 0L })
        assertEquals("sound media: heard 2.0 of 2.0 s", s.report(10_000))
    }
}
