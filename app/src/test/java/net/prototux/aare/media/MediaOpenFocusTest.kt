package net.prototux.aare.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaOpenFocusTest {

    @Test
    fun shouldOpenNowPlayingOpensPlayingOnAnyInputAndPausedOnlyOnUnmovedRotary() {
        // Playing: opens Now playing on touch, D-pad, and rotary.
        assertTrue(shouldOpenNowPlaying(opened = false, hasInfo = true, playing = true, rotary = false, keyInput = false, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true))
        assertTrue(shouldOpenNowPlaying(opened = false, hasInfo = true, playing = true, rotary = false, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true))
        assertTrue(shouldOpenNowPlaying(opened = false, hasInfo = true, playing = true, rotary = true, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true))

        // Paused: opens Now playing only on a rotary car in key-input mode while the knob hasn't moved.
        assertTrue(shouldOpenNowPlaying(opened = false, hasInfo = true, playing = false, rotary = true, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true))
        assertFalse(shouldOpenNowPlaying(opened = false, hasInfo = true, playing = false, rotary = false, keyInput = false, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true))
        assertFalse(shouldOpenNowPlaying(opened = false, hasInfo = true, playing = false, rotary = true, keyInput = false, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true))
        assertFalse(shouldOpenNowPlaying(opened = false, hasInfo = true, playing = false, rotary = false, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true))
        assertFalse(shouldOpenNowPlaying(opened = false, hasInfo = true, playing = false, rotary = true, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = false))

        // Guarded against missing metadata, repeated opens, and active browse navigation.
        assertFalse(shouldOpenNowPlaying(opened = false, hasInfo = false, playing = false, rotary = true, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true))
        assertFalse(shouldOpenNowPlaying(opened = true, hasInfo = true, playing = false, rotary = true, keyInput = true, view = MediaView.BROWSE, hasStack = false, knobUnmoved = true))
        assertFalse(shouldOpenNowPlaying(opened = false, hasInfo = true, playing = false, rotary = true, keyInput = true, view = MediaView.BROWSE, hasStack = true, knobUnmoved = true))
    }
}
