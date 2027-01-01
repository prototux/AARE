package net.prototux.aare.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayPressTest {
    private fun press(playWhenReady: Boolean, ended: Boolean = false, heldBack: Boolean = false, failed: Boolean = false) =
        playPress(playWhenReady, ended, heldBack, failed)

    @Test
    fun playAndPauseTakeTurns() {
        assertEquals(PlayPress.PAUSE, press(playWhenReady = true))
        assertEquals(PlayPress.PLAY, press(playWhenReady = false))
    }

    @Test
    fun aVideoThatEndedPlaysAgain() {
        // The player keeps "play when ready" on at the end.
        assertEquals(PlayPress.REPLAY, press(playWhenReady = true, ended = true))
        assertEquals(PlayPress.REPLAY, press(playWhenReady = false, ended = true))
        assertEquals(PlayPress.REPLAY, press(playWhenReady = true, ended = true, heldBack = true))
    }

    @Test
    fun playTakesTheSoundBackFromAnotherApp() = assertEquals(PlayPress.RETAKE, press(playWhenReady = true, heldBack = true))

    @Test
    fun playTriesAgainAfterAnError() {
        // "Play when ready" is still on then, unless it was paused.
        for (on in listOf(true, false)) assertEquals(PlayPress.REOPEN, press(playWhenReady = on, failed = true))
    }
}
