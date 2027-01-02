package net.prototux.aare.ui.home

import net.prototux.aare.car.WirelessUse
import net.prototux.aare.ui.home.HowToConnect.CABLE
import net.prototux.aare.ui.home.HowToConnect.CABLE_OR_ASK
import net.prototux.aare.ui.home.HowToConnect.CABLE_OR_START
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the home screen says about getting a car connected: never that one connects by itself when it won't. */
class HomeConnectTest {
    @Test fun `a car that connects by itself only needs to be started`() {
        assertEquals(CABLE_OR_START, howToConnect(wireless = true, listOf(WirelessUse.BY_ITSELF)))
        assertEquals(CABLE_OR_START, howToConnect(wireless = true, listOf(WirelessUse.WHEN_ASKED, WirelessUse.BY_ITSELF_ANYWAY)))
        // Only ever over a cable, so nothing is known about its wireless.
        assertEquals(CABLE_OR_START, howToConnect(wireless = true, emptyList()))
    }

    @Test fun `a car that waits is asked for`() {
        assertEquals(CABLE_OR_ASK, howToConnect(wireless = true, listOf(WirelessUse.WHEN_ASKED)))
        assertEquals(CABLE_OR_ASK, howToConnect(wireless = true, listOf(WirelessUse.NEVER, WirelessUse.WHEN_ASKED)))
    }

    @Test fun `without wireless there is the cable`() {
        assertEquals(CABLE, howToConnect(wireless = false, listOf(WirelessUse.BY_ITSELF)))
        assertEquals(CABLE, howToConnect(wireless = true, listOf(WirelessUse.NEVER)))
    }
}
