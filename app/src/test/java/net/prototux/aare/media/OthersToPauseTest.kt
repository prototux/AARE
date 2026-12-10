package net.prototux.aare.media

import org.junit.Assert.assertEquals
import org.junit.Test

class OthersToPauseTest {
    @Test fun newAppPausesTheOldOne() =
        assertEquals(listOf("session:radio"), othersToPause(listOf("session:radio" to "radio", "browser:music" to "music"), setOf("session:radio")))

    @Test fun nothingNewNothingPaused() =
        assertEquals(emptyList<String>(), othersToPause(listOf("a" to "pa", "b" to "pb"), setOf("a", "b")))

    @Test fun sameAppTwiceIsOnePlayer() =
        assertEquals(emptyList<String>(), othersToPause(listOf("browser:music" to "music", "session:music" to "music"), setOf("session:music")))

    @Test fun bothAlreadyPlayingAtStartAreLeftAlone() =
        assertEquals(emptyList<String>(), othersToPause(listOf("a" to "pa", "b" to "pb"), emptySet()))
}
