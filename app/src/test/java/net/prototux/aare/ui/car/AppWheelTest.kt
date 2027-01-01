package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppWheelTest {

    @Test fun anUnknownStyleIsTheGrid() {
        assertEquals(AppListStyle.LIST, AppListStyle.byId("list"))
        assertEquals(AppListStyle.GRID, AppListStyle.byId(null))
        assertEquals(AppListStyle.GRID, AppListStyle.byId("carousel"))
    }

    @Test fun theMiddleRowIsFullSizeAndTheOthersShrinkBothWays() {
        assertEquals(1f, wheelScale(0f), 0f)
        assertEquals(1f, wheelAlpha(0f), 0f)
        for (n in 0..2) {
            assertTrue(wheelScale(n + 1f) < wheelScale(n.toFloat()))
            assertTrue(wheelAlpha(n + 1f) < wheelAlpha(n.toFloat()))
            assertEquals(wheelScale(n + 1f), wheelScale(-n - 1f), 0f)
        }
        // Far away they stop shrinking: still readable.
        assertEquals(0.55f, wheelScale(40f), 0.001f)
        assertEquals(0.4f, wheelAlpha(-40f), 0.001f)
    }

    @Test fun theListStopsOnARow() {
        assertEquals(0f, wheelSnap(49f, 100f), 0f)
        assertEquals(100f, wheelSnap(51f, 100f), 0f)
        assertEquals(300f, wheelSnap(300f, 100f), 0f)
        assertEquals(30f, wheelSnap(30f, 0f), 0f)
    }

    @Test fun rowsStayReadableOnShortAndTallScreens() {
        assertEquals(76.dp, wheelRowHeight(240.dp, touch = 76.dp))
        assertEquals(100.dp, wheelRowHeight(550.dp, touch = 76.dp))
        assertEquals(116.dp, wheelRowHeight(1200.dp, touch = 76.dp))
        // Larger targets, as on a layout with a lower density: never under one, however large.
        assertEquals(110.dp, wheelRowHeight(550.dp, touch = 110.dp))
        assertEquals(150.dp, wheelRowHeight(1200.dp, touch = 150.dp))
    }

    @Test fun aLookIsKeptAsOneSettingAndUnknownPartsFallBack() {
        for (look in AppListLook.PRESETS) assertEquals(look, AppListLook.parse(look.id))
        assertEquals(AppListLook.PLAIN, AppListLook.parse(null))
        assertEquals(AppListLook.PLAIN, AppListLook.parse(""))
        assertEquals(AppListLook(AppListShape.ARC, AppListBackground.THEME, AppListHighlight.BAR), AppListLook.parse("arc,stars,bar"))
        assertEquals(AppListShape.CAROUSEL, AppListLook.parse("carousel").shape)
    }

    @Test fun onTheDialTheRowsCurveAwayFromTheMiddleOne() {
        assertEquals(0f, arcShift(0f, 400f), 0f)
        assertTrue(arcShift(200f, 400f) < arcShift(100f, 400f))
        assertEquals(arcShift(150f, 400f), arcShift(-150f, 400f), 0f)
        // Past the dial's top or bottom: at its side, not a crash.
        assertEquals(-400f, arcShift(900f, 400f), 0f)
        assertEquals(0f, arcShift(50f, 0f), 0f)
    }

    @Test fun aLookKeepsItsOwnColorsAndIsStillTheReadyMadeOne() {
        val look = AppListLook.DIAL.copy(backAccent = "blue", markAccent = "red")
        assertEquals("arc,glow,bar,blue,red", look.id)
        assertEquals(look, AppListLook.parse(look.id))
        assertEquals(AppListLook.DIAL, look.base)
        assertEquals("arc,glow,bar", look.base.id)
        assertEquals(AppListLook.DIAL.copy(markAccent = "red"), AppListLook.parse("arc,glow,bar,plaid,red"))
    }

    @Test fun theRingTurnsTheShortWayRound() {
        assertEquals(0f, orbitOffset(3, 3f, 8), 0.001f)
        assertEquals(1f, orbitOffset(0, 7f, 8), 0.001f)
        assertEquals(-1f, orbitOffset(7, 0f, 8), 0.001f)
        // However many times it has gone round already.
        assertEquals(1f, orbitOffset(0, 23f, 8), 0.001f)
        assertEquals(2f, orbitOffset(1, -1f, 28), 0.001f)
        assertEquals(0f, orbitOffset(0, 5f, 1), 0.001f)
    }

    @Test fun theRingHoldsNineAppsAndHidesTheRest() {
        assertTrue(orbitAngle(4f, 28) < Math.PI)
        assertTrue(orbitAngle(5f, 28) > Math.PI)
        // With fewer they spread over the whole ring.
        assertEquals(Math.PI.toFloat(), orbitAngle(2f, 4), 0.001f)
    }

    @Test fun aMenuOnlyScrollsOncePastItsMiddle() {
        assertEquals(0, menuScroll(0f, 60f, 24f, 500f))
        assertEquals(0, menuScroll(3f, 60f, 24f, 500f))
        // From there on the marked app is in the middle: 24 + 60 * 10.5 - 250.
        assertEquals(404, menuScroll(10f, 60f, 24f, 500f))
    }

    @Test fun theRoundGlassShowsFiveAppsTheChosenOneBigger() {
        assertEquals(1f, lensScale(0f), 0.001f)
        assertEquals(lensScale(1f), lensScale(-2f), 0.001f)
        assertTrue(lensScale(1f) < 1f)
        assertEquals(lensAlpha(1f), lensAlpha(-2f), 0.001f)
        assertEquals(0f, lensAlpha(3f), 0.001f)
    }
}
