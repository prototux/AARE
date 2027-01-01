package net.prototux.aare.ui.car

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bar along the bottom: how many apps fit beside the larger status items, and the battery's colors. */
class BarStatusTest {
    @Test
    fun theAppsStandAsFarApartAsAskedWhereThereIsRoom() {
        // The F-150 Lightning's bar: 869 dp inside its padding, the voice and menu buttons 160, the status about 305.
        assertEquals(0 to 12.dp, barFit(404.dp, 76.dp, 12.dp, fixed = 4, recent = 0))
        assertEquals(2 to 12.dp, barFit(900.dp, 76.dp, 12.dp, fixed = 4, recent = 2))
    }

    @Test
    fun theyComeCloserToLetARecentOneIn() {
        assertEquals(1 to 6.dp, barFit(404.dp, 76.dp, 12.dp, fixed = 4, recent = 2))
    }

    @Test
    fun aRecentOneIsLeftOutRatherThanCut() {
        assertEquals(0 to 12.dp, barFit(370.dp, 76.dp, 12.dp, fixed = 4, recent = 2))
        // The fixed ones stay (the row scrolls), side by side.
        assertEquals(0 to 0.dp, barFit(200.dp, 76.dp, 12.dp, fixed = 4, recent = 2))
        assertEquals(0 to 12.dp, barFit(50.dp, 76.dp, 12.dp, fixed = 1, recent = 0))
    }

    @Test
    fun chargingIsToldBeforeLow() {
        assertEquals(BatteryLook.CHARGING, batteryLook(5, charging = true))
        assertEquals(BatteryLook.CHARGING, batteryLook(100, charging = true))
        assertEquals(BatteryLook.LOW, batteryLook(15, charging = false))
        assertEquals(BatteryLook.PLAIN, batteryLook(16, charging = false))
    }

    @Test
    fun thePercentIsReadOnTheFullAndOnTheEmptyPart() {
        for ((text, bar) in listOf(Color.White to Color(0xFF101830), Color(0xFF171D1C) to Color.White)) for (look in BatteryLook.entries) {
            val colors = batteryColors(look, text)
            val full = colors.fill.compositeOver(bar)
            val empty = colors.edge.copy(alpha = 0.16f).compositeOver(bar)
            assertTrue("$look $text", contrast(text, full) >= 4f && contrast(text, empty) >= 7f)
            // How full it is, and its color, are told from the bar around it.
            assertTrue("$look $text", contrast(colors.edge.compositeOver(bar), bar) >= 3f)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }
}
