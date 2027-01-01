package net.prototux.aare.car

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import net.prototux.aare.media.MediaApp
import net.prototux.aare.media.MediaHub
import net.prototux.aare.media.PlaybackInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionEndMediaTest {
    private class FakeMediaHub(playback: PlaybackInfo?) : MediaHub {
        var pauses = 0
        override val apps = MutableStateFlow<List<MediaApp>>(emptyList())
        override val playback: StateFlow<PlaybackInfo?> = MutableStateFlow(playback)
        override fun select(app: MediaApp) {}
        override fun playPause() {}
        override fun next() {}
        override fun previous() {}
        override fun pause() { pauses++ }
        var forgotten = 0
        override fun forgetPress() { forgotten++ }
        @Composable
        override fun Screen(app: MediaApp, driving: Boolean, modifier: Modifier, onShowVideo: (() -> Unit)?) {}
        override fun release() {}
    }

    private fun info(playing: Boolean) = PlaybackInfo(
        packageName = "com.example.player", title = "Title", artist = "Artist", album = "Album",
        art = null, playing = playing, positionMs = 0, durationMs = 1000, sampledAtMs = 0,
    )

    @Test
    fun pausesWhenPlayingThroughTheCar() {
        val media = FakeMediaHub(info(playing = true))
        assertTrue(pauseIfFeedingCar(media, feedingCar = true))
        assertEquals(1, media.pauses)
    }

    /** Still loading when the car goes: it would start playing on the phone's speaker a moment later. */
    @Test
    fun pausesWhatIsStillBuffering() {
        val media = FakeMediaHub(info(playing = false).copy(playWanted = true))
        pauseIfFeedingCar(media, feedingCar = true)
        assertEquals(1, media.pauses)
    }

    @Test
    fun doesNothingWhenNotPlaying() {
        val media = FakeMediaHub(info(playing = false))
        assertFalse(pauseIfFeedingCar(media, feedingCar = true))
        assertEquals(0, media.pauses)
    }

    /** Leaving the car during a call: the music would start on the phone's speaker when it ends. */
    @Test
    fun pausesWhatWaitsForACallToEnd() {
        val media = FakeMediaHub(info(playing = false))
        assertFalse("nothing to fade out", pauseIfFeedingCar(media, feedingCar = true, mayPlayOn = true))
        assertEquals(1, media.pauses)
        pauseIfFeedingCar(media, feedingCar = false, mayPlayOn = true)
        assertEquals(1, media.pauses)
    }

    /** Pressed right before the car went: the second try would start the music on the phone's speaker. */
    @Test
    fun aPressStillWaitingEndsWithTheDrive() {
        val media = FakeMediaHub(info(playing = false))
        pauseIfFeedingCar(media, feedingCar = false)
        assertEquals(1, media.forgotten)
    }

    @Test
    fun doesNothingWithoutPlayback() {
        val media = FakeMediaHub(null)
        assertFalse(pauseIfFeedingCar(media, feedingCar = true))
        assertEquals(0, media.pauses)
    }

    @Test
    fun doesNothingWhenAudioWasNotOnTheCar() {
        val media = FakeMediaHub(info(playing = true))
        assertFalse(pauseIfFeedingCar(media, feedingCar = false))
        assertEquals(0, media.pauses)
    }

    @Test
    fun musicPausedForTheMicStaysPausedWhenOnlyThePhoneSpeakerIsLeft() {
        // Was on the car's Bluetooth, now the phone's speaker: walked away or the car went off.
        assertFalse(mayResumeAfterMic(speakerAtPause = false, speakerNow = true))
        // Still on the car's Bluetooth (or a cable).
        assertTrue(mayResumeAfterMic(speakerAtPause = false, speakerNow = false))
        // On the speaker all along (a USB car with the phone muted): as before.
        assertTrue(mayResumeAfterMic(speakerAtPause = true, speakerNow = true))
    }
}
