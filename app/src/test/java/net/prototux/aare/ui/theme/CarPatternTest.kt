package net.prototux.aare.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarPatternTest {
    @Test fun marksAreLightOnDarkAndDarkOnLight() {
        assertEquals(Color.White, patternInk(Color(0xFF14141B)))
        assertEquals(Color.Black, patternInk(Color(0xFFEFF1F5)))
    }

    @Test fun everyPatternStaysFaint() {
        assertEquals(0f, patternAlpha(Pattern.NONE))
        for (p in Pattern.entries) assertTrue("$p", patternAlpha(p) <= 0.07f)
    }

    @Test fun contourRingsAreBoundedWhateverTheSize() {
        assertEquals(2 * MAX_RINGS, contourRings(3840f, 1440f, 10f).size)
        assertTrue(contourRings(100f, 60f, 44f).isNotEmpty())
        assertTrue(contourRings(0f, 100f, 44f).isEmpty())
        assertTrue(contourRings(100f, 100f, 0f).isEmpty())
    }
}
