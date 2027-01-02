package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashCardLinesTest {
    @Test fun noLineOfTheTripIsCutOff() {
        for (font in listOf(1f, 1.15f, 1.3f)) for (h in 60..400 step 7) for ((lines, gaps) in listOf(0.77f to 4f, 0.89f to 6f)) {
            val used = h * lines * 1.18f * font * tripLinesFit(h.toFloat(), lines, gaps, font) + gaps
            assertTrue("$h dp, text $font: $used", used <= h + 0.01f)
        }
    }

    @Test fun whatFitsIsNotMadeSmaller() = assertEquals(1f, tripLinesFit(100f, 0.77f, 4f, 1f))

    @Test fun aLineThatIsCutOffIsNotShown() {
        assertEquals(3, linesThatFit(listOf(20, 20, 20), 6, 72))
        assertEquals(2, linesThatFit(listOf(20, 20, 20), 6, 71))
        assertEquals(0, linesThatFit(listOf(20), 6, 10))
        assertEquals(0, linesThatFit(emptyList(), 6, 10))
    }
}
