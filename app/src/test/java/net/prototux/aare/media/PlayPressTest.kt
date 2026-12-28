package net.prototux.aare.media

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayPressTest {
    private fun told(playWanted: Boolean, playing: Boolean = playWanted) = SourceState(
        info = PlaybackInfo("org.example", "One", "Artist", "Album", null, playing, 0, durationMs = 200_000, sampledAtMs = 0, playWanted = playWanted),
    )

    private val state = MutableStateFlow(told(playWanted = false))
    private val lines = mutableListOf<String>()
    private var asked = 0

    /** Presses play, lets [then] happen, and tells how often the player was asked. */
    private fun asked(then: suspend (PlayPress) -> Unit = {}): Int = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val press = PlayPress(scope, "org.example", state, waitMs = 100) { lines += it }
        press.play { asked++ }
        then(press)
        delay(300)
        scope.cancel()
        asked
    }

    @Test
    fun aPlayerThatStayedPausedIsAskedOnceMore() {
        assertEquals(2, asked())
        assertEquals(listOf("music: org.example took the press and stayed paused, asked to play once more"), lines)
    }

    /** It says "paused" while it gets its last song back. */
    @Test
    fun beingPausedAgainIsNoAnswer() = assertEquals(2, asked { state.value = told(playWanted = false).copy(canNext = true) })

    @Test
    fun oneThatPlaysIsLeftAlone() = assertEquals(1, asked { state.value = told(playWanted = true) })

    @Test
    fun oneThatLoadsIsLeftAlone() = assertEquals(1, asked { state.value = told(playWanted = true, playing = false) })

    /** Paused elsewhere after it played: not the press that was lost. */
    @Test
    fun onePausedAgainIsNotMadeToPlay() = assertEquals(1, asked {
        state.value = told(playWanted = true)
        delay(20)
        state.value = told(playWanted = false)
    })

    @Test
    fun aPauseTakesThePressBack() = assertEquals(1, asked { it.cancel() })

    @Test
    fun oneThatSaysWhatIsWrongHasAnswered() =
        assertEquals(1, asked { state.value = told(playWanted = false).copy(error = MediaError("Sign in")) })

    @Test
    fun oneThatIsGoneIsLeftAlone() = assertEquals(1, asked { state.value = SourceState() })

    /** The driver pressed again before AARE did: each press is followed up once, not each of them. */
    @Test
    fun aSecondPressStartsOver() {
        assertEquals(3, asked { it.play { asked++ } })
        assertTrue(lines.size == 1)
    }
}
