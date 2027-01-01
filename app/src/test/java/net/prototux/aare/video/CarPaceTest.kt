package net.prototux.aare.video

import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [CarPace]: how many frames a second a car screen's UI moves and is drawn, by the refresh rate of the phone's own screen. */
class CarPaceTest {
    /** Over ten seconds at [hz]: the UI's own frames a second, and all that are drawn. It always moves; a map is drawn on [mapBeats]. */
    private fun rates(hz: Int, mapBeats: (Int) -> Boolean = { false }): Pair<Int, Int> {
        val pace = CarPace()
        var moved = 0
        var drawn = 0
        repeat(hz * 10) { i ->
            val beat = 1_000_000L + i * 1000L / hz
            val due = pace.isDue(beat)
            if (due) moved++
            if (due || mapBeats(i)) { drawn++; pace.drawn(beat) }
        }
        return moved / 10 to drawn / 10
    }

    @Test
    fun aFastPhoneScreenIsHalved() = assertEquals(60 to 60, rates(120))

    @Test
    fun slowerOnesAreLeftAlone() {
        assertEquals(60 to 60, rates(60))
        assertEquals(90 to 90, rates(90))
    }

    @Test
    fun theUiMovesInTheMapsFrames() {
        assertEquals(60 to 60, rates(120) { it % 2 == 0 })
        assertEquals(60 to 60, rates(120) { it % 2 == 1 })
        // A map at 30 frames a second: the UI fills in the others.
        assertEquals(60 to 60, rates(120) { it % 4 == 1 })
    }

    @Test
    fun aMapDrawnAllTheTimeDoesNotStopTheUi() = assertTrue(rates(120) { true }.first >= 30)

    /** Frames a second that the UI moves in, at [hz], when the time they come with is [lateBeats] behind the real one. */
    private fun ratesOfTheClock(hz: Int, lateBeats: Int): Int {
        val beatNs = 1_000_000_000L / hz
        var real = 1_000_000_000L
        val phone = BroadcastFrameClock()
        val clock = CarFrameClock(phone) { real / 1_000_000 }
        var moved = 0
        val ui = CoroutineScope(Dispatchers.Unconfined)
        ui.launch { while (true) clock.withFrameNanos { moved++ } }
        repeat(hz * 10) {
            real += beatNs
            val before = moved
            phone.sendFrame(real - lateBeats * beatNs)
            if (moved > before) clock.drawn()
        }
        ui.cancel()
        return moved / 10
    }

    /** Android sets the time of the frames back once they have queued up, and leaves it so while anything moves. */
    @Test
    fun framesWithTheirTimeSetBackKeepThePace() {
        for (late in 0..2) {
            assertEquals(60, ratesOfTheClock(120, late))
            assertEquals(60, ratesOfTheClock(60, late))
        }
    }
}
