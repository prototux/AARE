package net.prototux.aare.car

import net.prototux.aare.media.PlaybackInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DescribePlayerTest {
    private fun info(playing: Boolean, wanted: Boolean = playing) = PlaybackInfo(packageName = "app", title = "Song", artist = "Artist", album = "",
        art = null, playing = playing, positionMs = 0, durationMs = 0, sampledAtMs = 0, playWanted = wanted)

    @Test fun onlyThePlayStateIsTold() {
        assertEquals("its player says it plays", describePlayer(info(playing = true)))
        assertEquals("its player is loading", describePlayer(info(playing = false, wanted = true)))
        assertEquals("its player is paused", describePlayer(info(playing = false)))
        assertNull(describePlayer(null))
    }
}
