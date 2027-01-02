package net.prototux.aare.media

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerStartTest {
    private fun told(playWanted: Boolean) =
        PlaybackInfo("org.example", "One", "Artist", "Album", null, playWanted, 0, durationMs = 200_000, sampledAtMs = 0, playWanted = playWanted)

    private val playback = MutableStateFlow<PlaybackInfo?>(null)
    private val lines = mutableListOf<String>()
    private var reached = true
    private var mayPlay = true
    private var connects = 0
    private var plays = 0

    private fun PlayerStart.press() = start("org.example", connect = { connects++; delay(50); reached }, mayPlay = { mayPlay }, play = { plays++ })

    /** Presses play, lets [then] happen while the app starts, and waits until it is over. */
    private fun press(then: suspend (PlayerStart) -> Unit = {}) = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val start = PlayerStart(scope, playback, startMs = 100) { lines += it }
        start.press()
        yield()
        then(start)
        delay(300)
        assertFalse(start.onItsWay)
        scope.cancel()
    }

    @Test
    fun theAppPlaysOnceItIsThere() {
        press { assertEquals("not before", 0, plays) }
        assertEquals(1, plays)
    }

    @Test
    fun anotherPressMeanwhileChangesNothing() {
        press { it.press() }
        assertEquals(1, connects)
        assertEquals(1, plays)
    }

    /** It is there and was asked, but doesn't play yet: a second play could be taken for a pause. */
    @Test
    fun itIsOnItsWayUntilItPlays() = press {
        delay(80)
        assertEquals(1, plays)
        assertTrue(it.onItsWay)
        playback.value = told(playWanted = true)
        yield()
        assertFalse(it.onItsWay)
    }

    @Test
    fun aPauseMeanwhileTakesItBack() {
        press { it.cancel() }
        assertEquals(0, plays)
    }

    /** A stopped app gets its press of play a second or two after it was asked, and only while it is on its way. */
    @Test
    fun aPauseBeforeItPlaysEndsTheWay() = press {
        delay(80)
        assertEquals(1, plays)
        it.cancel()
        assertFalse(it.onItsWay)
    }

    @Test
    fun somethingElsePlayingMeanwhileIsLeftAlone() {
        press { playback.value = told(playWanted = true) }
        assertEquals(0, plays)
    }

    @Test
    fun aCallMeanwhileKeepsTheSound() {
        press { mayPlay = false }
        assertEquals(0, plays)
    }

    @Test
    fun anAppThatCannotBeReachedIsLogged() {
        reached = false
        press()
        assertEquals(0, plays)
        assertEquals(listOf("music: org.example can't be reached, so it doesn't play"), lines)
    }
}
