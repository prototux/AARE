package net.prototux.aare.ui.car

import net.prototux.aare.ui.theme.Numbers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkinDigitsTest {
    private fun runs(s: String) = digitRuns(s).map { it.text to it.segments }

    @Test fun unitsStayInTheThemesFont() {
        assertEquals(listOf("300" to true, " m" to false), runs("300 m"))
        assertEquals(listOf("1" to true, " h " to false, "05" to true, " min" to false), runs("1 h 05 min"))
        assertEquals(listOf("9:53" to true, " PM" to false), runs("9:53 PM"))
    }

    @Test fun aDecimalCommaBecomesTheFontsPoint() {
        assertEquals(listOf("4.8" to true, " km" to false), runs("4,8 km"))
        assertEquals(listOf("Arrival, " to false, "9" to true), runs("Arrival, 9"))
    }

    @Test fun signsAndMissingValues() {
        assertEquals(listOf("-5" to true), runs("-5"))
        assertEquals(listOf("-" to true), runs("–"))
        assertEquals(listOf("--" to true), runs("--"))
        assertEquals(listOf("A - B" to false), runs("A - B"))
    }

    @Test fun unlitShowsEveryPlace() {
        assertEquals("88:88", unlit("!9:41"))
        assertEquals("8.8", unlit("4.8"))
    }

    @Test fun onlySegmentThemesAndOnlyNumbers() {
        assertTrue(inSegments(Numbers.SEGMENTS, "12 min"))
        assertFalse(inSegments(Numbers.TEXT, "12 min"))
        assertFalse(inSegments(Numbers.SEGMENTS, "Station Road"))
    }
}
