package net.prototux.aare.video

import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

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

    /** What Android's `FrameDropper` lets through to the encoder, of frames that come every [periodUs], give or take [jitterUs]. */
    private fun encoded(maxFps: Float, periodUs: Int, jitterUs: Int, seconds: Int = 120): List<Int> {
        val random = Random(1)
        val interval = (1_000_000f / maxFps).toLong()
        val perSecond = IntArray(seconds)
        var wanted = -1L
        for (i in 0 until seconds * 1_000_000L / periodUs) {
            val at = i * periodUs + random.nextInt(-jitterUs, jitterUs + 1)
            if (wanted >= 0 && at < wanted - 2000) continue
            wanted = if (wanted < 0) at + interval else wanted + ((at - wanted + 2000) / interval + 1) * interval
            perSecond[(at / 1_000_000).toInt().coerceIn(0, seconds - 1)]++
        }
        return perSecond.drop(1).dropLast(1)
    }

    @Test
    fun theEncoderTakesAllOfTheUisFrames() {
        // Half of a real phone's 120.1 Hz.
        assertTrue(encoded(ENCODER_MAX_FPS, 16_650, 1000).min() >= 59)
        // Why it isn't the car's rate itself.
        assertTrue(encoded(CAR_FPS.toFloat(), 16_650, 1000).min() < 50)
    }

    @Test
    fun theEncoderHoldsBackAFasterMap() = assertTrue(encoded(ENCODER_MAX_FPS, 8_326, 400).max() <= 67)
}
