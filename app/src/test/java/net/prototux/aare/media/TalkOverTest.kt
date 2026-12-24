package net.prototux.aare.media

import org.junit.Assert.assertEquals
import org.junit.Test

class TalkOverTest {
    private val media = setOf("music", "radio")

    @Test fun anAppStartingToTalkPausesTheMusicAndHoldsIt() =
        assertEquals(TalkStep(listOf("session:music"), setOf("music")),
            talkOver(listOf("session:music" to "music", "session:claude" to "claude"), setOf("session:music"), media, emptySet()))

    @Test fun talkingOnNothingPausesNothing() =
        assertEquals(TalkStep(emptyList(), emptySet()),
            talkOver(listOf("session:claude" to "claude"), emptySet(), media, emptySet()))

    @Test fun stillTalkingKeepsTheHold() =
        assertEquals(TalkStep(emptyList(), setOf("music")),
            talkOver(listOf("session:claude" to "claude"), setOf("session:claude"), media, setOf("music")))

    @Test fun theUserStartingMusicDropsTheHold() =
        assertEquals(TalkStep(emptyList(), emptySet()),
            talkOver(listOf("session:radio" to "radio"), emptySet(), media, setOf("music")))

    @Test fun ourConnectionAndItsSessionAreOneApp() =
        assertEquals(TalkStep(listOf("browser:music", "session:music"), setOf("music")),
            talkOver(listOf("browser:music" to "music", "session:music" to "music", "session:claude" to "claude"),
                setOf("browser:music", "session:music"), media, emptySet()))

    @Test fun aMediaAppAndATalkerStartingTogetherPauseNothingHere() =
        assertEquals(TalkStep(emptyList(), emptySet()),
            talkOver(listOf("session:radio" to "radio", "session:claude" to "claude"), emptySet(), media, emptySet()))
}
