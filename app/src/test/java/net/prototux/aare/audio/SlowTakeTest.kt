package net.prototux.aare.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** With the numbers of a Ford F-150 Lightning's log: 48 kHz stereo, 42.67 ms a message. */
class SlowTakeTest {
    private val piece = 2048 * 1000.0 / 48_000

    /** Plays [seconds] with [acks] messages acked by each time (ms); when it was found too slow, in ms, or null. */
    private fun foundAfter(seconds: Int, full: (Long) -> Boolean = { true }, acks: (Long) -> Int): Long? {
        val take = SlowTake(piece).apply { started(1_000) }
        var i = 0
        while (i * piece < seconds * 1_000) {
            val t = (i++ * piece).toLong()
            if (take.tooSlow(1_000 + t, acks(t), full(t))) return t
        }
        return null
    }

    @Test fun aSixthOfTheSpeedIsFoundInSixSeconds() {
        val found = foundAfter(60) { (it / 1000.0 * 3.9).toInt() }
        assertTrue("after $found ms", found!! in 6_000..6_200)
    }

    @Test fun fullSpeedIsFine() = assertEquals(null, foundAfter(60, full = { false }) { (it / piece).toInt() })

    @Test fun aStalledLinkIsNotASlowCar() {
        // No answer at all for 8 s, then all of them at once.
        assertEquals(null, foundAfter(30) { t -> ((if (t in 4_000..12_000) 4_000 else t) / piece).toInt() })
    }

    @Test fun oneSlowPatchIsNotEnough() {
        assertEquals(null, foundAfter(30) { t -> ((if (t < 6_000) minOf(t, 3_000L) + maxOf(0, t - 3_000) / 6 else t - 2_500) / piece).toInt() })
    }

    @Test fun acksFewWithRoomLeftAreAPause() = assertFalse(foundAfter(60, full = { false }) { (it / 1000.0 * 3.9).toInt() } != null)
}
