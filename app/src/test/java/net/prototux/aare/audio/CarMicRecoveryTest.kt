package net.prototux.aare.audio

import net.prototux.aare.audio.CarMicRecovery.Action.Off
import net.prototux.aare.audio.CarMicRecovery.Action.Rebind
import net.prototux.aare.audio.CaptureRestartLimiter.Attempt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the car's mic for phone apps does after its helper died, and the rebind that waits for it. */
class CarMicRecoveryTest {
    private var now = 1_000_000L
    /** The handler's queue: each waiting task and when it runs. */
    private val queue = ArrayList<Pair<Runnable, Long>>()
    private var rebinds = 0
    private val rebinder = CarMicRebinder(
        now = { now },
        postDelayed = { task, delay -> queue += task to now + delay },
        remove = { task -> queue.removeAll { it.first === task } },
        rebind = { rebinds++ },
    )

    /** Lets [ms] pass, running what comes due as a handler would. */
    private fun advance(ms: Long) {
        now += ms
        val due = queue.filter { it.second <= now }
        queue.removeAll(due)
        due.forEach { it.first.run() }
    }

    @Test fun aDeathWhileEnabledIsARebindAfterTheLimitersDelay() {
        assertEquals(Rebind(Attempt(1, 500)), CarMicRecovery.decide(enabled = true, died = true, attempt = Attempt(1, 500)))
        assertEquals(Rebind(Attempt(3, 2_000)), CarMicRecovery.decide(enabled = true, died = true, attempt = Attempt(3, 2_000)))
    }

    @Test fun pastTheLimitItStaysOff() {
        assertEquals(Off, CarMicRecovery.decide(enabled = true, died = true, attempt = null))
    }

    @Test fun disabledItStaysOff() {
        assertEquals(Off, CarMicRecovery.decide(enabled = false, died = true, attempt = Attempt(1, 500)))
        assertEquals(Off, CarMicRecovery.decide(enabled = false, died = true, attempt = null))
    }

    @Test fun aHelperThatWasLetGoIsNotBoundAgain() {
        assertEquals(Off, CarMicRecovery.decide(enabled = true, died = false, attempt = Attempt(1, 500)))
    }

    @Test fun theRebindRunsOnceAfterItsDelayNotBefore() {
        assertEquals(Rebind(Attempt(1, 500)), rebinder.onHelperDied(enabled = true))
        advance(499)
        assertEquals(0, rebinds)
        advance(1)
        assertEquals(1, rebinds)
        advance(60_000)
        assertEquals(1, rebinds)
    }

    @Test fun threeRebindsInAMinuteEachAfterALongerWaitThenOff() {
        assertEquals(Rebind(Attempt(1, 500)), rebinder.onHelperDied(enabled = true))
        advance(5_000)
        assertEquals(Rebind(Attempt(2, 1_000)), rebinder.onHelperDied(enabled = true))
        advance(999)
        assertEquals(1, rebinds)
        advance(1)
        assertEquals(2, rebinds)
        advance(5_000)
        assertEquals(Rebind(Attempt(3, 2_000)), rebinder.onHelperDied(enabled = true))
        advance(1_999)
        assertEquals(2, rebinds)
        advance(1)
        assertEquals(3, rebinds)
        advance(5_000)
        assertEquals(3, rebinds)
        assertEquals(Off, rebinder.onHelperDied(enabled = true))
        advance(5_000)
        assertEquals(3, rebinds)
        assertEquals(emptyList<Pair<Runnable, Long>>(), queue)
    }

    @Test fun aQuietMinuteAllowsRebindsAgain() {
        repeat(3) { rebinder.onHelperDied(enabled = true); advance(2_000) }
        assertEquals(Off, rebinder.onHelperDied(enabled = true))
        advance(CaptureRestartLimiter.WINDOW_MS)
        assertEquals(Rebind(Attempt(1, 500)), rebinder.onHelperDied(enabled = true))
    }

    @Test fun aDeathWhileDisabledSchedulesNothingAndCountsNothing() {
        assertEquals(Off, rebinder.onHelperDied(enabled = false))
        assertEquals(emptyList<Pair<Runnable, Long>>(), queue)
        assertEquals(Rebind(Attempt(1, 500)), rebinder.onHelperDied(enabled = true))
    }

    @Test fun stopDuringAPendingRebindCancelsIt() {
        rebinder.onHelperDied(enabled = true)
        advance(100)
        rebinder.cancel()
        advance(60_000)
        assertEquals(0, rebinds)
        assertEquals(emptyList<Pair<Runnable, Long>>(), queue)
    }

    @Test fun cancelWithNothingPendingDoesNothing() {
        rebinder.cancel()
        assertEquals(0, rebinds)
    }

    @Test fun twoDeathsBeforeTheRebindRunsGiveOneRebindAtTheLaterDelay() {
        rebinder.onHelperDied(enabled = true)
        advance(100)
        assertEquals(Rebind(Attempt(2, 1_000)), rebinder.onHelperDied(enabled = true))
        advance(999)
        assertEquals(0, rebinds)
        advance(1)
        assertEquals(1, rebinds)
        assertEquals(emptyList<Pair<Runnable, Long>>(), queue)
    }

    @Test fun aRebindIsPendingFromTheDeathUntilItRunsOrIsCancelled() {
        assertFalse(rebinder.pending)
        rebinder.onHelperDied(enabled = true)
        assertTrue(rebinder.pending)
        advance(500)
        assertFalse(rebinder.pending)
        rebinder.onHelperDied(enabled = true)
        rebinder.cancel()
        assertFalse(rebinder.pending)
        rebinder.onHelperDied(enabled = false)
        assertFalse(rebinder.pending)
    }
}
