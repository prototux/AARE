package net.prototux.aare.media

import org.junit.Assert.assertEquals
import org.junit.Test

class KnobSeekTest {
    @Test fun aStepMovesTenSecondsEitherWay() {
        assertEquals(70_000L, knobSeekTarget(60_000L, 1, 200_000L))
        assertEquals(50_000L, knobSeekTarget(60_000L, -1, 200_000L))
    }

    @Test fun stepsStopAtTheTrackEnds() {
        assertEquals(0L, knobSeekTarget(4_000L, -1, 200_000L))
        assertEquals(200_000L, knobSeekTarget(195_000L, 1, 200_000L))
    }
}
