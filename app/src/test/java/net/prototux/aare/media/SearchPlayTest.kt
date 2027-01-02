package net.prototux.aare.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPlayTest {
    private fun song(title: String, playing: Boolean = true, artist: String = "Someone") =
        PlaybackInfo("player", title, artist, "", null, playing, 0, 1, 0)

    @Test
    fun theFirstSongOfAQuietPlayerCounts() {
        assertTrue(startedBySearch(null, song("One")))
        assertTrue(startedBySearch(song("One", playing = false), song("One")))
    }

    @Test
    fun theSongThatWasOnAlreadyDoesNot() {
        assertFalse(startedBySearch(song("One"), song("One")))
        assertTrue(startedBySearch(song("One"), song("Two")))
        assertTrue(startedBySearch(song("Intro"), song("Intro", artist = "Another")))
    }

    @Test
    fun aSongThatOnlyLoadsDoesNot() {
        assertFalse(startedBySearch(null, song("One", playing = false)))
        assertFalse(startedBySearch(song("One"), null))
    }
}
