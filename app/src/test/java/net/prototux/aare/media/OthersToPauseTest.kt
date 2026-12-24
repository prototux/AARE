package net.prototux.aare.media

import org.junit.Assert.assertEquals
import org.junit.Test

class OthersToPauseTest {
    @Test fun newAppPausesTheOldOne() =
        assertEquals(listOf("session:radio"), othersToPause(listOf("session:radio" to "radio", "browser:music" to "music"), setOf("session:radio"), setOf("radio", "music")))

    @Test fun nothingNewNothingPaused() =
        assertEquals(emptyList<String>(), othersToPause(listOf("a" to "pa", "b" to "pb"), setOf("a", "b"), setOf("pa", "pb")))

    @Test fun sameAppTwiceIsOnePlayer() =
        assertEquals(emptyList<String>(), othersToPause(listOf("browser:music" to "music", "session:music" to "music"), setOf("session:music"), setOf("music")))

    @Test fun bothAlreadyPlayingAtStartAreLeftAlone() =
        assertEquals(emptyList<String>(), othersToPause(listOf("a" to "pa", "b" to "pb"), emptySet(), setOf("pa", "pb")))

    @Test fun anAppReadingAloudLeavesTheMusicPlaying() =
        assertEquals(emptyList<String>(), othersToPause(listOf("session:music" to "music", "session:claude" to "claude"), setOf("session:music"), setOf("music")))

    @Test fun aMediaAppStartingPausesEverythingElse() =
        assertEquals(listOf("session:music", "session:claude"), othersToPause(
            listOf("session:music" to "music", "session:claude" to "claude", "session:radio" to "radio"),
            setOf("session:music", "session:claude"), setOf("music", "radio")))
}
