package net.prototux.aare.car

import net.prototux.aare.media.PlaybackInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NowPlayingTest {
    private fun info(title: String = "Title", artist: String = "Artist", album: String = "Album", durationMs: Long = 180_000) =
        PlaybackInfo(
            packageName = "com.example.player", title = title, artist = artist, album = album,
            art = null, playing = true, positionMs = 0, durationMs = durationMs, sampledAtMs = 0,
        )

    @Test
    fun everythingThePlayerKnowsIsPassedOn() {
        val cover = byteArrayOf(1)
        val track = info().toTrack(cover)
        assertEquals(listOf("Title", "Artist", "Album", 180_000L, cover), listOf(track.title, track.artist, track.album, track.durationMillis, track.cover))
    }

    @Test
    fun loadingTheNextSongIsPausedUnlessTheCarWantsOtherwise() {
        val plays = info()
        val loads = plays.copy(playing = false, playWanted = true)
        val paused = plays.copy(playing = false, playWanted = false)
        assertEquals(listOf(true, false, false), listOf(plays, loads, paused).map { it.playsForCar(betweenSongs = false) })
        assertEquals(listOf(true, true, false), listOf(plays, loads, paused).map { it.playsForCar(betweenSongs = true) })
    }

    @Test
    fun blankIsNotKnown() {
        val track = info(title = "", artist = " ", album = "  ", durationMs = 0).toTrack(null)
        assertEquals(List(5) { null }, listOf(track.title, track.artist, track.album, track.durationMillis, track.cover))
        assertNull(info(durationMs = -1).toTrack(null).durationMillis)
    }
}
