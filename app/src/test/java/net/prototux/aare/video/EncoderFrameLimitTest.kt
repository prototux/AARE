package net.prototux.aare.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [encoderFrameLimit] against the rule Android's encoder input drops frames by (FrameDropper in its media code). */
class EncoderFrameLimitTest {
    /** The times, in microseconds, of the frames that get through of ten seconds drawn at [hz]. */
    private fun sent(hz: Double, limit: Float): List<Long> {
        val interval = (1_000_000 / limit).toLong()
        var due = Long.MIN_VALUE
        return (0 until (hz * 10).toInt()).map { (it * 1_000_000 / hz).toLong() }.filter { t ->
            when {
                due == Long.MIN_VALUE -> { due = t + interval; true }
                t < due - JITTER_US -> false
                else -> { due += ((t - due + JITTER_US) / interval + 1) * interval; true }
            }
        }
    }

    /** Ten seconds' worth, give or take a frame: no lag builds up in a car that takes no more than it offered. */
    @Test fun aFasterScreenSendsNoMoreThanTheCarOffered() {
        for (hz in listOf(60.0, 60.05, 90.0, 119.9, 120.1, 144.0, 165.0)) for (fps in listOf(30, 60)) {
            assertEquals("$hz Hz for $fps", fps * 10.0, sent(hz, encoderFrameLimit(fps)).size.toDouble(), fps * 10 * 0.006 + 1)
        }
    }

    /** What the hair above is for: a screen just over the car's rate loses no frame, so the picture never stutters. */
    @Test fun noFrameIsMissedAtTheCarsOwnRate() {
        val gaps = sent(60.05, encoderFrameLimit(60)).zipWithNext { a, b -> b - a }
        assertTrue("longest gap ${gaps.max()} us", gaps.max() < 17_000)
        assertTrue("without it one is", sent(60.05, 60f).zipWithNext { a, b -> b - a }.max() > 30_000)
    }

    private companion object { const val JITTER_US = 2_000L }
}
