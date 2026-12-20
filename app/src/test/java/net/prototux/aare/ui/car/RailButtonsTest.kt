package net.prototux.aare.ui.car

import net.prototux.aare.ui.car.RailEndButton.APPS
import net.prototux.aare.ui.car.RailEndButton.LAYOUTS
import net.prototux.aare.ui.car.RailEndButton.MIC
import org.junit.Assert.assertEquals
import org.junit.Test

class RailButtonsTest {
    @Test
    fun theDefaultIsTheVoiceButtonInTheCornerThenApps() {
        assertEquals(listOf(MIC, APPS), RailEndButton.DEFAULT)
        assertEquals(RailEndButton.DEFAULT, RailEndButton.parse(listOf("mic", "apps")))
    }

    @Test
    fun appsIsAlwaysThereTheOnlyWayHomeByTouch() {
        assertEquals(listOf(APPS), RailEndButton.parse(emptyList()))
        assertEquals(listOf(LAYOUTS, APPS), RailEndButton.parse(listOf("layouts", "gone", "layouts")))
        assertEquals(listOf(MIC, APPS), listOf(MIC, APPS).withButton(APPS, false))
        assertEquals(listOf(APPS), listOf(MIC, APPS).withButton(MIC, false))
        assertEquals(listOf(APPS, LAYOUTS), listOf(APPS).withButton(LAYOUTS, true))
    }

    @Test
    fun theLayoutButtonNeedsALayoutToPick() {
        assertEquals(listOf(APPS, LAYOUTS), listOf(APPS, LAYOUTS).forDisplay(canPickLayout = true, stopNeeded = false))
        assertEquals(listOf(APPS), listOf(APPS, LAYOUTS).forDisplay(canPickLayout = false, stopNeeded = false))
    }

    @Test
    fun aHiddenVoiceButtonComesBackToStopTheAssistant() {
        assertEquals(listOf(APPS, MIC), listOf(APPS).forDisplay(canPickLayout = true, stopNeeded = true))
        assertEquals(listOf(MIC, APPS), listOf(MIC, APPS).forDisplay(canPickLayout = true, stopNeeded = true))
    }
}
