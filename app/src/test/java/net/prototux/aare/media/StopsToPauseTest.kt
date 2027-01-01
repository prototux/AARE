package net.prototux.aare.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StopsToPauseTest {
    @Test
    fun aRadioThatOnlyOffersStopIsStopped() = assertTrue(stopsToPause(playing = true, canPause = false, canStop = true))

    @Test
    fun aPlayerThatCanPauseIsPaused() = assertFalse(stopsToPause(playing = true, canPause = true, canStop = true))

    @Test
    fun aPausedPlayerIsNeverStopped() = assertFalse(stopsToPause(playing = false, canPause = false, canStop = true))

    @Test
    fun aPlayerThatOffersNothingStillGetsThePause() = assertFalse(stopsToPause(playing = true, canPause = false, canStop = false))
}
