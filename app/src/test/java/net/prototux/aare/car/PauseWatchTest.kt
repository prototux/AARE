package net.prototux.aare.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PauseWatchTest {
    private val pauses = PauseWatch.Pauses()

    @Test fun wakingOnTimeOrALittleLateIsNoPause() {
        assertNull(pauses.woke(PauseWatch.TICK_MS, true))
        assertNull(pauses.woke(PauseWatch.TICK_MS + PauseWatch.PAUSE_MS - 1, true))
        assertNull(pauses.summary())
    }

    @Test fun aFreezeIsLoggedWithItsLength() {
        assertEquals("AARE stood still for about 1.0 s (paused by the phone, or the phone very busy), while the car had sound", pauses.woke(1_250, true))
        assertEquals("AARE stood still for about 1.2 s (paused by the phone, or the phone very busy)", pauses.woke(1_450, false))
        assertEquals("AARE stood still 2 times (1 while the car had sound), the longest about 1.2 s", pauses.summary())
    }

    @Test fun aPhoneThatKeepsDoingItDoesNotFillTheLog() {
        repeat(PauseWatch.MAX_LOGGED) { assertNotNull(pauses.woke(1_250, false)) }
        assertNull(pauses.woke(1_250, false))
        assertEquals("AARE stood still ${PauseWatch.MAX_LOGGED + 1} times (0 while the car had sound), the longest about 1.0 s", pauses.summary())
    }
}
