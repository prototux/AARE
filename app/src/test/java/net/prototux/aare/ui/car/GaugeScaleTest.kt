package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GaugeScaleTest {
    private fun GaugeScale.texts() = marks.map { it.text }

    @Test fun speedInKilometres() {
        val s = speedScale(miles = false, value = 52f)
        assertEquals(220f, s.max)
        assertEquals((0..220 step 20).map { "$it" }, s.texts())
        assertEquals(180f, s.redFrom)
        assertEquals(s, speedScale(miles = false, value = null))
    }

    @Test fun speedInMiles() {
        val s = speedScale(miles = true, value = null)
        assertEquals(140f, s.max)
        assertEquals((0..140 step 20).map { "$it" }, s.texts())
    }

    @Test fun aFasterCarGetsALongerScaleWithFewerNumbers() {
        val s = speedScale(miles = false, value = 265f)
        assertEquals(320f, s.max)
        assertEquals((0..320 step 40).map { "$it" }, s.texts())
        assertEquals(180f, speedScale(miles = true, value = 150f).max)
    }

    @Test fun revsInThousandsWithTheirRedLine() {
        val s = revScale(8000f, 6500f)
        assertEquals((0..8).map { "$it" }, s.texts())
        assertEquals(6500f, s.redFrom)
        assertEquals(8000f, revScale(7500f, null).max)
        // A red line past the end of the scale marks nothing.
        assertNull(revScale(6000f, 7000f).redFrom)
        assertEquals((0..16 step 2).map { "$it" }, revScale(15_000f, null).texts())
    }

    @Test fun theOtherScales() {
        assertEquals(listOf("E", "½", "F"), fuelScale().texts())
        assertEquals(listOf("50", "90", "130"), coolantScale(fahrenheit = false).texts())
        assertEquals(listOf("100", "190", "280"), coolantScale(fahrenheit = true).texts())
        assertEquals(listOf("-1", "0", "1", "2"), boostScale(psi = false).texts())
        assertEquals(listOf("-15", "0", "15", "30"), boostScale(psi = true).texts())
    }

    @Test fun rangeHasNoKnownMaximum() {
        assertEquals(600f, rangeScale(miles = false, value = null).max)
        assertEquals(600f, rangeScale(miles = false, value = 40f).max)
        assertEquals(1200f, rangeScale(miles = false, value = 1010f).max)
        assertEquals(400f, rangeScale(miles = true, value = 300f).max)
    }

    @Test fun fractionStaysOnTheScale() {
        val s = boostScale(psi = false)
        assertEquals(0f, s.fraction(-3f))
        assertEquals(1f, s.fraction(5f))
        assertEquals(0.5f, s.fraction(0.5f), 0.001f)
    }

    @Test fun roundSteps() {
        assertEquals(1000f, niceStep(8000f))
        assertEquals(0.5f, niceStep(3f, 6), 0.001f)
        assertEquals(1f, niceStep(0f))
    }

    @Test fun theNeedleMovesByWholePixels() {
        // A radius of 100 px over 270 degrees: 472 places.
        assertEquals(needleStep(0.5f, 100f), needleStep(0.5005f, 100f))
        assertTrue(needleStep(0.5f, 100f) != needleStep(0.505f, 100f))
    }

    @Test fun blocks() {
        assertEquals(MIN_BLOCKS, blockCount(20f, 12f, 5f))
        assertEquals(MAX_BLOCKS, blockCount(4000f, 12f, 5f))
        assertEquals(21, blockCount(352f, 12f, 5f))
        assertEquals(5, litBlocks(0.5f, 10))
        assertEquals(1f, blockHeight(1f), 0.001f)
        assertTrue(blockHeight(0.2f) < blockHeight(0.8f))
        assertEquals(BlockZone.RED, blockZone(0.9f, 0.8f))
        assertEquals(BlockZone.AMBER, blockZone(0.7f, 0.8f))
        assertEquals(BlockZone.NORMAL, blockZone(0.9f, null))
    }

    @Test fun smallPlacesKeepThePlainNumber() {
        assertFalse(dialFits(300.dp, 90.dp))
        assertTrue(dialFits(120.dp, 120.dp))
        assertFalse(blocksFit(120.dp, 200.dp))
    }
}
