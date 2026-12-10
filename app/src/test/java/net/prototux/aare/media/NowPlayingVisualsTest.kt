package net.prototux.aare.media

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NowPlayingVisualsTest {
    private val id = NowPlayingVisuals.all.first().id

    @Test fun parkedNowPlayingHasItsVisual() = assertNotNull(NowPlayingVisuals.onNowPlaying(id, driving = false))

    @Test fun drivingTurnsTheVisualOff() = assertNull(NowPlayingVisuals.onNowPlaying(id, driving = true))

    @Test fun offStaysOff() = assertNull(NowPlayingVisuals.onNowPlaying("", driving = false))
}
