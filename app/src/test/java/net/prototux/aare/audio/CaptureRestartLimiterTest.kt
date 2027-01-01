package net.prototux.aare.audio

import net.prototux.aare.audio.CaptureRestartLimiter.Attempt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureRestartLimiterTest {
    private var now = 1_000_000L
    private val limiter = CaptureRestartLimiter { now }

    private fun restart(): Attempt? = limiter.next()?.also { limiter.record() }

    @Test fun threeRestartsInAMinuteEachAfterALongerWait() {
        assertEquals(Attempt(1, 500), restart())
        now += 5_000
        assertEquals(Attempt(2, 1_000), restart())
        now += 5_000
        assertEquals(Attempt(3, 2_000), restart())
        now += 5_000
        assertNull(restart())
    }

    @Test fun askingCountsNothing() {
        repeat(10) { assertEquals(Attempt(1, 500), limiter.next()) }
    }

    @Test fun aQuietMinuteFreesTheWindow() {
        repeat(3) { restart() }
        now += CaptureRestartLimiter.WINDOW_MS - 1
        assertNull(limiter.next())
        now += 1
        assertEquals(Attempt(1, 500), restart())
    }

    @Test fun eachRestartLeavesTheWindowAMinuteAfterIt() {
        restart()
        now += 40_000
        restart()
        restart()
        assertNull(limiter.next())
        // The first one is a minute old; the two others still count.
        now += 20_000
        assertEquals(Attempt(3, 2_000), restart())
        assertNull(limiter.next())
    }
}
