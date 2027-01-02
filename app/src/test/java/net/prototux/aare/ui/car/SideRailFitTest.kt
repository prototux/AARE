package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class SideRailFitTest {
    @Test
    fun tallRailShowsEverythingAndARecentApp() {
        assertEquals(SideRailFit(recentSlots = 1, status = true, settings = true), sideRailFit(768.dp))
    }

    @Test
    fun mediumRailKeepsEverythingButTheRecentApp() {
        assertEquals(SideRailFit(recentSlots = 0, status = true, settings = true), sideRailFit(660.dp))
    }

    /** Home and Apps are two buttons only where no app, widget or icon leaves for it: on 720 dp screens, not on 600. */
    @Test
    fun homeGetsAButtonWhereNothingHasToLeave() {
        assertEquals(true, homeFitsSideRail(688.dp))
        assertEquals(false, homeFitsSideRail(568.dp))
        assertEquals(false, homeFitsSideRail(448.dp))
        // Six apps chosen for the rail need the room themselves.
        assertEquals(false, homeFitsSideRail(688.dp, apps = 6))
        assertEquals(sideRailFit(688.dp).copy(recentSlots = 0), sideRailFit(688.dp - 84.dp))
    }

    @Test
    fun dockKeepsItsAppsInView() {
        assertEquals(true, dockHasHome(720.dp, horizontal = false))
        assertEquals(false, dockHasHome(600.dp, horizontal = false))
        assertEquals(true, dockHasHome(720.dp, horizontal = true))
        assertEquals(false, dockHasHome(480.dp, horizontal = true))
    }

    /** 1280x720 at 213 dpi: about 540 dp tall, 508 inside the padding (issue #68's size class). */
    @Test
    fun shortRailDropsStatusThenSettings() {
        assertEquals(SideRailFit(recentSlots = 0, status = false, settings = true), sideRailFit(600.dp))
        assertEquals(SideRailFit(recentSlots = 0, status = false, settings = false), sideRailFit(508.dp))
        assertEquals(SideRailFit(recentSlots = 0, status = false, settings = false, phone = false), sideRailFit(300.dp))
    }

    /** #269: an 800x480 unit leaves 448 dp; navigation, media and Phone need 480, so Phone goes. */
    @Test
    fun phoneLeavesOnA480dpScreen() {
        assertEquals(SideRailFit(recentSlots = 0, status = false, settings = false, phone = false), sideRailFit(448.dp))
        assertEquals(true, sideRailFit(480.dp).phone)
    }

    /** 480 dp at the car's 160 dpi are 768 dp at a layout's 100, where a button takes as many more. */
    @Test
    fun aLayoutsLowerDensityDoesntHoldMoreButtons() {
        for (height in listOf(300, 448, 480, 600, 700, 800)) assertEquals(sideRailFit(height.dp), sideRailFit(height.dp * 1.6f, touchScale = 1.6f))
    }
}
