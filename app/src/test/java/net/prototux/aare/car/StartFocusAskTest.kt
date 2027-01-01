package net.prototux.aare.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartFocusAskTest {
    @Test fun asksOnlyWithinTheWindowAfterTheVideoStarts() {
        val a = StartFocusAsk(windowMs = 60_000, everyMs = 5_000)
        assertFalse("not before the video starts", a.shouldAsk(0))
        a.videoStarted(1_000)
        assertTrue(a.shouldAsk(1_000))
        assertTrue(a.shouldAsk(60_999))
        assertFalse("the window is over", a.shouldAsk(61_000))
        assertEquals(13, a.secondsIn(14_500))
    }

    @Test fun stopsForGoodOnceProjectedOrAskedNative() {
        val a = StartFocusAsk()
        a.videoStarted(0)
        a.stop()
        assertFalse(a.shouldAsk(1_000))
        a.videoStarted(2_000) // a restart in the same session doesn't reopen it
        assertFalse(a.shouldAsk(3_000))
        assertTrue(a.stopped)
    }

    @Test fun aRestartDoesNotMoveTheWindow() {
        val a = StartFocusAsk(windowMs = 60_000)
        a.videoStarted(0)
        a.videoStarted(50_000)
        assertFalse(a.shouldAsk(60_000))
    }
}
