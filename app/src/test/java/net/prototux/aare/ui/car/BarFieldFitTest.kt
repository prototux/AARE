package net.prototux.aare.ui.car

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.BarField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarFieldFitTest {
    private val touch = 76.dp

    /** The taskbar's bottom bar as it usually is: two buttons, four apps, clock, battery, bell and signal. */
    private fun rest(field: BarField, ends: Int = 2, apps: Int = 4, fontScale: Float = 1f): Dp =
        RAIL_PADDING + buttonsLength(ends, touch, 8.dp) + buttonsLength(apps, touch, 12.dp) +
            barStatusLength(RailWidget.DEFAULT, network = true, touch, fontScale, litClock = field == BarField.DISPLAY) + FIELD_GAP * 2

    private val extras = listOf(RailExtra.WEATHER to barWeatherLength(1f), RailExtra.HOME to 84.dp, RailExtra.RECENT to 88.dp, RailExtra.RECENT to 88.dp)

    private fun taskbar(field: BarField, width: Int, apps: Int = 4) = fieldFit(field, width.dp, rest(field, apps = apps), touch, extras)

    /** The classic bar: home, the bell and the voice button, and the field. */
    private fun classic(field: BarField, width: Int) = fieldFit(field, width.dp, 24.dp + (touch + FIELD_GAP) * 3, touch)

    @Test
    fun noFieldUnlessTheThemeHasOne() {
        assertNull(taskbar(BarField.NONE, 1920))
        assertNull(classic(BarField.NONE, 1920))
    }

    @Test
    fun aClassicPillIsHalfTheScreen() {
        for (width in listOf(800, 1280, 1920)) assertEquals((width / 2).dp, classic(BarField.PILL, width)!!.width)
        assertNull(classic(BarField.PILL, 480))
    }

    @Test
    fun theDisplayHasRoomForTheLevelsOnAUsualScreen() {
        val fit = taskbar(BarField.DISPLAY, 1280)!!
        assertTrue(fieldHasLevels(fit.width, touch))
        // The weather, a second button for the home screen and the recent apps gave way.
        assertEquals(emptyList<RailExtra>(), fit.kept)
    }

    @Test
    fun everythingStaysOnAVeryWideScreen() {
        val fit = taskbar(BarField.DISPLAY, 1920)!!
        assertEquals(extras.map { it.first }, fit.kept)
        assertEquals(720.dp, fit.width)
    }

    /** The apps the user chose, and every button, stay: the field goes. */
    @Test
    fun noFieldWhereItWouldTakeTheAppsRoom() {
        assertNull(taskbar(BarField.DISPLAY, 800))
        assertNull(taskbar(BarField.PILL, 800))
        assertNull(taskbar(BarField.DISPLAY, 1280, apps = 7))
    }

    /** Never wider than what's left of the bar, whatever the text size. */
    @Test
    fun theFieldFitsBesideTheRest() {
        for (width in 480..2400 step 40) for (scale in listOf(0.7f, 1f, 1.3f)) for (field in listOf(BarField.PILL, BarField.DISPLAY)) {
            val rest = rest(field, fontScale = scale)
            val fit = fieldFit(field, width.dp, rest, touch, extras) ?: continue
            val kept = extras.take(fit.kept.size).fold(0.dp) { sum, e -> sum + e.second }
            assertTrue("$field on $width dp", fit.width + rest + kept <= width.dp + 0.1.dp)
            assertTrue(fit.width >= touch * 3)
        }
    }

    @Test
    fun aNarrowPillLosesPrevious() {
        assertTrue(fieldHasPrevious(400.dp, touch))
        assertFalse(fieldHasPrevious(280.dp, touch))
    }

    @Test
    fun theCallComesFirstThenTheTurnThenTheMusic() {
        fun pill(call: Boolean, guiding: Boolean, map: Boolean) = fieldShows(BarField.PILL, call, guiding, map, media = true)
        assertEquals(FieldShows.CALL, pill(call = true, guiding = true, map = false))
        assertEquals(FieldShows.TURN, pill(call = false, guiding = true, map = false))
        assertEquals(FieldShows.MUSIC, pill(call = false, guiding = true, map = true))
        assertEquals(FieldShows.MUSIC, pill(call = false, guiding = false, map = false))
    }

    @Test
    fun aStereosDisplayKeepsToTheMusic() {
        assertEquals(FieldShows.MUSIC, fieldShows(BarField.DISPLAY, call = false, guiding = true, mapShown = false, media = true))
        assertEquals(FieldShows.TURN, fieldShows(BarField.DISPLAY, call = false, guiding = true, mapShown = false, media = false))
        assertEquals(FieldShows.CALL, fieldShows(BarField.DISPLAY, call = true, guiding = true, mapShown = false, media = true))
    }

    @Test
    fun theMapIsOnTheScreenWithItsAppOrOnTheDashboard() {
        assertTrue(mapOnScreen(CarScreen.App("nav"), "nav", null, dashboardMap = false))
        assertTrue(mapOnScreen(CarScreen.App("music"), "nav", "nav", dashboardMap = false))
        assertFalse(mapOnScreen(CarScreen.App("music"), "nav", null, dashboardMap = true))
        assertFalse(mapOnScreen(CarScreen.App("music"), null, null, dashboardMap = true))
        assertTrue(mapOnScreen(CarScreen.Dashboard, "nav", null, dashboardMap = true))
        assertFalse(mapOnScreen(CarScreen.Launcher, "nav", null, dashboardMap = true))
    }
}
