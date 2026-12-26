package net.prototux.aare.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [FlowPace]: how often the moving colors have the car's screen drawn, alone and with an app's map, and when they rest. */
class FlowPaceTest {
    private class Rates(val steps: Float, val drawn: Float, val moved: Float)

    private val pace = FlowPace(0)
    private var now = 0L

    /** For [seconds]: the colors' steps and all frames drawn, a second, and how far they moved in all. The UI could draw [hz] times, a map comes in [map]'s ones. */
    private fun rates(seconds: Int, hz: Int = 60, lateNs: Long = 0, map: (Int) -> Boolean = { false }): Rates {
        val beat = 1_000_000_000L / hz
        val begin = now
        var steps = 0
        var drawn = 0
        var moved = 0f
        repeat(seconds * hz) { i ->
            now = begin + (i + 1) * beat + if (i % 7 == 0) lateNs else 0
            // The colors come first in a frame: they don't know yet that a map is drawn in it.
            val own = if (pace.runs(now)) pace.frame(now) else 0f
            val along = if (map(i)) pace.picture(now) else 0f
            if (own + along > 0f) { steps++; moved += own + along }
            if (own > 0f || map(i)) drawn++
        }
        return Rates(steps.toFloat() / seconds, drawn.toFloat() / seconds, moved)
    }

    /** The user has touched nothing for longer than they move on their own. */
    private fun leftAlone() { rates((FlowPace.AWAKE / 1_000_000_000).toInt() + 3) }

    @Test
    fun aloneTheyMove30TimesASecond() {
        // The beats of a phone's screen: at 120 Hz three of them are too few.
        for (hz in listOf(60, 90, 120)) {
            pace.touched(now)
            val alone = rates(10, hz)
            assertEquals("$hz Hz", 30f, alone.steps, 0.5f)
            assertEquals("as far as with every frame", 10f, alone.moved, 0.1f)
        }
    }

    @Test
    fun framesALittleLateKeepThePace() = assertEquals(30f, rates(10, lateNs = 2_000_000).steps, 1f)

    @Test
    fun aMapTakesThemAlongWithNoFrameMore() {
        val withMap = rates(10) { it % 2 == 1 }
        assertEquals(30f, withMap.drawn, 0.2f)
        assertEquals(30f, withMap.steps, 0.2f)
        assertEquals(10f, withMap.moved, 0.1f)
        val unevenly = rates(8, hz = 120) { it % 10 == 0 || it % 10 == 3 || it % 10 == 7 }
        assertEquals("a map's pictures aren't always as far apart", 36f, unevenly.drawn, 0.2f)
        assertEquals(8f, unevenly.moved, 0.1f)
    }

    @Test
    fun aMapInEveryFrameTakesThemAlongInEveryOther() {
        val busy = rates(10) { true }
        assertEquals(30f, busy.steps, 0.5f)
        assertEquals(10f, busy.moved, 0.1f)
    }

    @Test
    fun leftAloneTheyComeToRest() {
        rates((FlowPace.AWAKE / 1_000_000_000).toInt())
        val stopping = rates(3)
        assertTrue("not at once: ${stopping.moved}", stopping.moved in 0.8f..1.2f)
        assertFalse(pace.runs(now))
        assertEquals(0f, rates(60).drawn, 0f)
    }

    @Test
    fun aTouchGetsThemGoingGently() {
        leftAlone()
        pace.touched(now)
        val first = rates(1).moved
        assertTrue("$first", first in 0.1f..0.4f)
        assertEquals(1f, rates(4).let { rates(1) }.moved, 0.05f)
    }

    @Test
    fun aMapKeepsThemMovingWithoutATouch() {
        leftAlone()
        rates(3) { it % 2 == 1 }
        val withMap = rates(10) { it % 2 == 1 }
        assertEquals(10f, withMap.moved, 0.1f)
        assertEquals(30f, withMap.drawn, 0.2f)
        // Google Maps on a car that stands: 10 pictures a second, and none of the colors' own in between.
        val standing = rates(10) { it % 6 == 0 }
        assertEquals(10f, standing.drawn, 0.2f)
        assertEquals(10f, standing.moved, 0.2f)
    }

    @Test
    fun musicMovesThemFurtherInNoMoreFrames() {
        val quiet = rates(10) { it % 2 == 1 }
        pace.music = { FlowPace.withMusic(playing = 1f, push = 1f) }
        val loud = rates(10) { it % 2 == 1 }
        assertEquals(quiet.drawn, loud.drawn, 0f)
        assertEquals(quiet.steps, loud.steps, 0f)
        assertEquals(4f, loud.moved / quiet.moved, 0.05f)
    }

    @Test
    fun musicNeitherKeepsThemAwakeNorWakesThem() {
        pace.music = { FlowPace.withMusic(playing = 1f, push = 1f) }
        leftAlone()
        assertFalse(pace.runs(now))
        assertEquals(0f, rates(60).drawn, 0f)
    }

    @Test
    fun withoutMusicTheyGoAsUsualAndSlowerWhereItIsCalm() {
        assertEquals(1f, FlowPace.withMusic(playing = 0f, push = 0f), 0f)
        assertEquals(FlowPace.CALM, FlowPace.withMusic(playing = 1f, push = 0f), 0f)
    }

    @Test
    fun onAHotPhoneTheyRestWhateverHappens() {
        pace.hot = true
        rates(3) { it % 2 == 1 }
        pace.touched(now)
        val hot = rates(5) { it % 2 == 1 }
        assertEquals(0f, hot.moved, 0f)
        assertFalse(pace.runs(now))
        pace.hot = false
        pace.touched(now)
        rates(3)
        assertEquals(1f, rates(1).moved, 0.05f)
    }
}
