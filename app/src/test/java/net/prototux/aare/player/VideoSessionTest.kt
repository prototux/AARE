package net.prototux.aare.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSessionTest {

    @Test
    fun theCarsMediaKeysAreForWhatIsHeard() {
        assertTrue(videoTakesKeys(open = true, videoPlays = true, musicPlays = false))
        // Both paused: play goes on with the video on screen.
        assertTrue(videoTakesKeys(open = true, videoPlays = false, musicPlays = false))
        // Music started over a paused video: pause is for the music.
        assertFalse(videoTakesKeys(open = true, videoPlays = false, musicPlays = true))
        // No video: as before there was one.
        assertFalse(videoTakesKeys(open = false, videoPlays = false, musicPlays = false))
        assertFalse(videoTakesKeys(open = false, videoPlays = false, musicPlays = true))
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
