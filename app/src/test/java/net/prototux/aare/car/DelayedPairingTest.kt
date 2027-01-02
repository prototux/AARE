package net.prototux.aare.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A car that isn't ready to pair is asked again every two minutes, until it answers or the session ends. */
class DelayedPairingTest {
    private val waiting = mutableListOf<Pair<Runnable, Long>>()
    private var asks = 0
    private val pairing = DelayedPairing({ again, ms -> waiting += again to ms }, { gone -> waiting.removeAll { it.first === gone } }) { asks++ }

    /** The clock reaches what waits. */
    private fun twoMinutesPass() = waiting.toList().also { waiting.clear() }.forEach { (again, ms) ->
        assertEquals(120_000L, ms)
        again.run()
    }

    @Test fun asksAgainForAsLongAsTheCarPutsItOff() {
        repeat(5) {
            pairing.onDelayed()
            twoMinutesPass()
        }
        assertEquals(5, asks)
        assertTrue("not by itself: only when the car puts it off once more", waiting.isEmpty())
    }

    @Test fun twoDelaysInARowAreOneAsk() {
        pairing.onDelayed()
        pairing.onDelayed()
        twoMinutesPass()
        assertEquals(1, asks)
    }

    @Test fun anAnswerOrTheEndOfTheSessionStopsIt() {
        pairing.onDelayed()
        pairing.stop()
        twoMinutesPass()
        assertEquals(0, asks)
    }
}
