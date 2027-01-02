package net.prototux.aare.ui.car

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardSurfaceTest {
    private val base = Color(0xFF101010)

    @Test fun glassOverAMapIsNearlyOpaqueWhateverTheThemeSays() {
        assertEquals(GLASS_OVER_MAP, glassColor(Color.White.copy(alpha = 0.1f), base, overMap = true).alpha, 0.01f)
        assertEquals(GLASS_OVER_MAP, glassColor(Color(0xFF202020), base, overMap = true).alpha, 0.01f)
    }

    @Test fun glassOverOurOwnBackgroundKeepsAThemesOwnTransparency() {
        val faint = Color.White.copy(alpha = 0.1f)
        assertEquals(faint, glassColor(faint, base, overMap = false))
        assertEquals(GLASS_OVER_OWN, glassColor(Color(0xFF202020), base, overMap = false).alpha, 0.01f)
    }

    @Test fun cornerMarksStayApart() {
        assertEquals(24f, markLength(400f, 300f, 24f))
        assertEquals(20f, markLength(400f, 60f, 24f))
    }

    @Test fun aLowCardHasNoStrip() {
        assertFalse(titleStripFits(120.dp, 36.dp))
        assertTrue(titleStripFits(200.dp, 36.dp))
        assertFalse(titleStripFits(200.dp, 50.dp))
    }
}
