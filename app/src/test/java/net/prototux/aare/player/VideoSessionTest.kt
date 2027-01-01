package net.prototux.aare.player

import net.prototux.aare.player.VideoSession.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSessionTest {

    @Test
    fun theCarsMediaKeysAreForWhatIsHeard() {
        fun takes(videoPlays: Boolean, musicPlays: Boolean, mode: Mode? = Mode.FLOATING) =
            videoTakesKeys(mode, window = true, videoPlays = videoPlays, musicPlays = musicPlays)
        assertTrue(takes(videoPlays = true, musicPlays = false))
        // Both paused: play goes on with the video on screen.
        assertTrue(takes(videoPlays = false, musicPlays = false))
        // Music started over a paused video: pause is for the music.
        assertFalse(takes(videoPlays = false, musicPlays = true))
        // No video: as before there was one.
        assertFalse(takes(videoPlays = false, musicPlays = false, mode = null))
        assertFalse(takes(videoPlays = false, musicPlays = true, mode = null))
    }

    @Test
    fun withoutTheSmallWindowOnlyAVideoInTheCardTakesTheKeys() {
        fun takes(mode: Mode) = videoTakesKeys(mode, window = false, videoPlays = true, musicPlays = false)
        assertFalse(takes(Mode.FULL))
        assertFalse(takes(Mode.FLOATING))
        assertTrue(takes(Mode.CARD))
    }

    @Test
    fun leavingAVideoStopsItUnlessItHasAPlaceToGo() {
        // By default: no window, whatever it does.
        assertNull(placeAfterLeaving(playsOn = true, cardOnScreen = false, window = false))
        assertEquals(Mode.FLOATING, placeAfterLeaving(playsOn = true, cardOnScreen = false, window = true))
        // The dashboard's Video card was put there by hand: it takes the video either way.
        assertEquals(Mode.CARD, placeAfterLeaving(playsOn = true, cardOnScreen = true, window = false))
        assertEquals(Mode.CARD, placeAfterLeaving(playsOn = true, cardOnScreen = true, window = true))
        // Paused, ended or failed: nothing goes on.
        for (card in listOf(false, true)) for (window in listOf(false, true))
            assertNull(placeAfterLeaving(playsOn = false, cardOnScreen = card, window = window))
    }

    @Test
    fun onlyAVideoThatGoesOnIsKeptOnLeaving() {
        assertTrue(playsOn(playWhenReady = true, ended = false, failed = false))
        assertFalse(playsOn(playWhenReady = false, ended = false, failed = false))
        // "Play when ready" is still on after the end, and after an error.
        assertFalse(playsOn(playWhenReady = true, ended = true, failed = false))
        assertFalse(playsOn(playWhenReady = true, ended = false, failed = true))
    }

    @Test
    fun channelsGoRoundAndRound() {
        val channels = listOf("a", "b", "c").map { VideoItem("https://example.invalid/$it", it, liveChannelId = it) }
        assertEquals("b", channelAfter(channels, channels[0].uri, 1)?.title)
        assertEquals("a", channelAfter(channels, channels[2].uri, 1)?.title)
        assertEquals("c", channelAfter(channels, channels[0].uri, -1)?.title)
        assertNull(channelAfter(channels.take(1), channels[0].uri, 1))
        assertNull(channelAfter(emptyList(), "https://example.invalid/a", 1))
    }
}
