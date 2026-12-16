package net.prototux.aare.car

import org.junit.Assert.assertEquals
import org.junit.Test

class AfterCallAskTest {
    private val pending = mutableMapOf<Runnable, Long>()
    private var asks = 0
    private val afterCall = AfterCallAsk({ r, ms -> pending[r] = ms }, { pending.remove(it) }) { asks++ }

    private fun runPending() { val due = pending.keys.toList(); pending.clear(); due.forEach { it.run() } }

    @Test fun noDelayAsksAtOnce() {
        afterCall.callEnded(0)
        assertEquals(1, asks)
        assertEquals(0, pending.size)
    }

    @Test fun aDelayAsksOnlyOnceItsUp() {
        afterCall.callEnded(4000)
        assertEquals(0, asks)
        assertEquals(4000L, pending.values.single())
        runPending()
        assertEquals(1, asks)
    }

    @Test fun theCarHandingItBackOrTakingItCancels() {
        afterCall.callEnded(4000)
        afterCall.cancel()
        runPending()
        assertEquals(0, asks)
    }

    @Test fun anotherCallEndingWaitsAgainNotTwice() {
        afterCall.callEnded(4000)
        afterCall.callEnded(4000)
        assertEquals(1, pending.size)
        runPending()
        assertEquals(1, asks)
    }
}
