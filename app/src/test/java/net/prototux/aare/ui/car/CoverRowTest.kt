package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverRowTest {
    private fun places(size: Int, now: Int, each: Int, vararg without: Int) = rowPlaces(size, now, each) { it !in without }.map { it.slot to it.index }

    @Test fun theNearestCoversOnBothSides() {
        assertEquals(listOf(-2 to 3, -1 to 4, 0 to 5, 1 to 6, 2 to 7), places(10, 5, 2))
        assertEquals(listOf(0 to 0, 1 to 1, 2 to 2), places(10, 0, 2))
        assertEquals(listOf(-1 to 8, 0 to 9), places(10, 9, 1))
    }

    @Test fun tracksWithoutACoverLeaveNoGap() {
        assertEquals(listOf(-2 to 1, -1 to 3, 0 to 5, 1 to 8, 2 to 9), places(10, 5, 2, 2, 4, 6, 7))
        // The playing one is there either way.
        assertEquals(listOf(0 to 2), places(5, 2, 3, 0, 1, 2, 3, 4))
    }

    @Test fun aLongQueueIsNotTriedInFull() {
        var asked = 0
        rowPlaces(5_000, 2_500, 3) { asked++; false }
        assertTrue("$asked", asked <= 40)
    }

    @Test fun noQueueNoRow() {
        assertTrue(places(0, -1, 3).isEmpty())
        assertTrue(places(5, -1, 3).isEmpty())
    }

    @Test fun theRowMovesFromWhereTheLastTrackIs() {
        val keys = List(10) { "$it#0" }
        val row = rowPlaces(10, 5, 2) { true }
        assertEquals(-1f, rowStart(row, keys, "4#0"))
        assertEquals(2f, rowStart(row, keys, "7#0"))
        assertEquals(0f, rowStart(row, keys, "5#0"))
        // Another queue, or a jump further than the row reaches.
        assertEquals(0f, rowStart(row, keys, "0#0"))
        assertEquals(0f, rowStart(row, keys, null))
    }

    @Test fun onlyWholeCoversAtTheSides() {
        for (width in 150..1400 step 13) for (cover in 88..360 step 17) {
            val sides = rowSides(width.dp, cover.dp)
            assertTrue(sides in 1..4)
            // Turned away, a cover is less than 0.4 of its width wide.
            if (sides > 1) assertTrue("$width $cover", cover * (rowShift(sides.toFloat()) + 0.2f) <= width / 2f + 0.01f)
        }
        assertEquals(3, rowSides(432.dp, 142.dp))
        assertEquals(0, rowSides(100.dp, 0.dp))
    }

    @Test fun theNextCoversLieCloser() {
        assertEquals(0f, rowShift(0f), 0f)
        assertEquals(0.62f, rowShift(1f), 0.001f)
        assertEquals(-0.62f, rowShift(-1f), 0.001f)
        assertEquals(0.87f, rowShift(2f), 0.001f)
        assertEquals(0.31f, rowShift(0.5f), 0.001f)
    }
}
