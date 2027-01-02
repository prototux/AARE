package net.prototux.aare.ui.car

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.BarForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarShapeTest {
    private val touch = 76.dp

    private fun side(wanted: BarForm, height: Int = 720, width: Int = 96) =
        barShape(wanted, BarEdge.START, height.dp, width.dp, touch, strip = 16.dp, counted = RAIL_PADDING)

    private fun bottom(wanted: BarForm, width: Int = 1280, height: Int = 96) =
        barShape(wanted, BarEdge.BOTTOM, width.dp, height.dp, touch, strip = 16.dp, counted = RAIL_PADDING)

    /** What every theme draws that names nothing: the padding it always had, and nothing taken from the rules. */
    @Test
    fun aStripKeepsItsPaddingAndItsLength() {
        val strip = side(BarForm.STRIP)
        assertEquals(BarInsets(status = 16.dp, buttons = 16.dp), strip.insets)
        assertEquals(0.dp, strip.shorter)
        val compact = barShape(BarForm.STRIP, BarEdge.START, 720.dp, 80.dp, touch, strip = 10.dp, counted = RAIL_PADDING)
        assertEquals(0.dp, compact.shorter)
    }

    @Test
    fun aPillFloatsWithAWholeButtonInside() {
        for (shape in listOf(side(BarForm.PILL), bottom(BarForm.PILL))) {
            assertEquals(BarForm.PILL, shape.form)
            assertEquals(12.dp, shape.insets.edge)
            assertEquals(12.dp, shape.insets.ends)
            assertTrue(96.dp - shape.insets.edge >= touch)
            assertTrue(shape.shorter > 0.dp)
        }
    }

    /** The compact bar is only 4 dp wider than its buttons: the pill comes closer to the edge, the buttons stay. */
    @Test
    fun aCompactPillHasASmallerMargin() {
        assertEquals(4.dp, side(BarForm.PILL, width = 80).insets.edge)
    }

    /** With the smallest controls, or a layout of a lower density, the bar is as wide as a button. */
    @Test
    fun withNothingToSpareItStaysAStrip() {
        assertEquals(BarForm.STRIP, side(BarForm.PILL, width = 76).form)
        assertEquals(BarForm.STRIP, bottom(BarForm.SHELF, height = 76).form)
    }

    @Test
    fun aShelfOnlyRunsAlongTheBottom() {
        assertEquals(BarForm.SHELF, bottom(BarForm.SHELF).form)
        assertEquals(BarForm.STRIP, side(BarForm.SHELF).form)
        // Its front and a button fit its height, and it runs back less on a narrow screen.
        assertTrue(96.dp - bottom(BarForm.SHELF).insets.edge >= touch)
        assertTrue(bottom(BarForm.SHELF, width = 600).insets.ends < bottom(BarForm.SHELF).insets.ends)
    }

    /** On the usual screens a pill's shorter room costs nothing: the same things as in a strip. */
    @Test
    fun aPillShowsWhatAStripShowsOnUsualScreens() {
        // As the rail does: a button for Home where it fits, then the rest.
        fun fit(room: Dp) = homeFitsSideRail(room).let { home -> home to sideRailFit(if (home) room - 84.dp else room) }
        for (height in listOf(480, 540, 600, 720, 1080)) {
            val strip = height.dp - RAIL_PADDING
            assertEquals("$height dp", fit(strip), fit(strip - side(BarForm.PILL, height).shorter))
        }
        // 800 dp is just enough for a strip's recent app, and not for a pill's.
        assertEquals(1, fit(800.dp - RAIL_PADDING).second.recentSlots)
        assertEquals(0, fit(800.dp - RAIL_PADDING - side(BarForm.PILL, 800).shorter).second.recentSlots)
    }

    @Test
    fun aFloatingBarCoversWhatsUnderIt() {
        val map = Color.White
        val own = Color(0xFF0B0C0E)
        assertEquals(own, floatingBarColor(own, Color.Gray, map, glass = false, overContent = true))
        // A theme whose strip is transparent: the cards' colour, or the pill couldn't be seen.
        assertEquals(1f, floatingBarColor(Color.Transparent, Color(0x80202020), map, glass = false, overContent = true).alpha)
        val glass = floatingBarColor(Color(0x40101010), Color.Gray, Color.Black, glass = true, overContent = true)
        assertEquals(0.8f, glass.alpha, 0.01f)
        // Beside the content, over the theme's own background, as see-through as the theme made it.
        assertEquals(Color(0x40101010), floatingBarColor(Color(0x40101010), Color.Gray, Color.Black, glass = true, overContent = false))
    }

    @Test
    fun onlyADockThatFloatsFollowsTheDay() {
        for (form in listOf(BarForm.STRIP, BarForm.SHELF)) assertTrue(dockNight(form, night = false))
        assertFalse(dockNight(BarForm.PILL, night = false))
        assertTrue(dockNight(BarForm.PILL, night = true))
        assertTrue(dockNight(BarForm.PILL, night = false, darkBar = true))
    }

    private val button = Size(76f, 76f)

    @Test
    fun theTickIsNextToTheScreensEdge() {
        assertEquals(0f, tickMark(button, BarEdge.START, rtl = false).left)
        assertEquals(76f, tickMark(button, BarEdge.END, rtl = false).right)
        assertEquals(76f, tickMark(button, BarEdge.START, rtl = true).right)
        assertEquals(76f, tickMark(button, BarEdge.BOTTOM, rtl = false).bottom)
    }

    /** Without its colour too: an unlit light is shorter and thinner. */
    @Test
    fun marksStayInsideTheButtonAndDifferInShape() {
        val lit = lightMark(button, lit = true)
        val unlit = lightMark(button, lit = false)
        assertTrue(lit.width > unlit.width * 1.5f && lit.height > unlit.height)
        for (mark in listOf(lit, unlit, lineMark(button))) assertTrue(mark.bottom <= 76f && mark.top > 62f)
    }
}
