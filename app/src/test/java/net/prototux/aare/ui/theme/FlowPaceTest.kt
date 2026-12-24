package net.prototux.aare.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [FlowPace]: how often the moving colors have the car's screen drawn, alone and with an app's map. */
class FlowPaceTest {
    private class Rates(val steps: Int, val drawn: Int, val moved: Float)

    /** Over ten seconds of the car's 60 frames: the colors' own steps and all frames drawn, a second. A map is drawn in [mapFrames]. */
    private fun rates(lateNs: Long = 0, mapFrames: (Int) -> Boolean = { false }): Rates {
        val beat = 1_000_000_000L / 60
        val pace = FlowPace(0)
        var pictureAt = -beat * 10
        var steps = 0
        var drawn = 0
        var moved = 0L
        repeat(600) { i ->
            val at = (i + 1) * beat + if (i % 7 == 0) lateNs else 0
            // The colors come first in a frame: they only know of the maps in the ones before.
            val by = pace.step(at, pictureAt)
            val map = mapFrames(i)
            if (by > 0) { steps++; moved += by }
            if (map) pictureAt = at
            if (by > 0 || map) drawn++
        }
        return Rates(steps / 10, drawn / 10, moved / 1e9f)
    }

    @Test
    fun aloneTheyMoveInEveryOtherFrame() {
        val alone = rates()
        assertEquals(30, alone.steps)
        assertEquals("as far as with every frame", 10f, alone.moved, 0.1f)
    }

    @Test
    fun theyMoveInTheFramesOfTheMap() {
        for (first in 0..1) {
            val withMap = rates { it % 2 == first }
            assertTrue("30 of the map's and hardly one more: ${withMap.drawn}", withMap.drawn in 30..31)
            assertTrue("${withMap.steps}", withMap.steps in 29..30)
        }
    }

    @Test
    fun aMapInEveryFrameDoesNotStopThem() {
        val busy = rates { true }
        assertTrue("${busy.steps}", busy.steps >= 20)
        assertEquals(10f, busy.moved, 0.1f)
    }

    @Test
    fun framesALittleLateKeepThePace() = assertTrue(rates(lateNs = 2_000_000).steps in 28..31)
}
