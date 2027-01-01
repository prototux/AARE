package net.prototux.aare.service

import org.junit.Assert.assertEquals
import org.junit.Test

/** Whether a session's start has Shizuku or root start the location bridge, and why not. */
class BridgeStartTest {
    @Test fun startsWhenWantedPossibleAndPermitted() {
        assertEquals(BridgeStart.START, bridgeStart(enabled = true, privileged = true, locationPermission = true))
    }

    @Test fun offInTheSettings() {
        for (privileged in listOf(true, false)) for (permission in listOf(true, false))
            assertEquals(BridgeStart.OFF, bridgeStart(enabled = false, privileged = privileged, locationPermission = permission))
    }

    @Test fun needsShizukuOrRoot() {
        assertEquals(BridgeStart.NO_ROUTE, bridgeStart(enabled = true, privileged = false, locationPermission = true))
        assertEquals(BridgeStart.NO_ROUTE, bridgeStart(enabled = true, privileged = false, locationPermission = false))
    }

    @Test fun needsAaresLocationPermission() {
        // Android refuses the location type without it: the bridge could only stop again.
        assertEquals(BridgeStart.NO_PERMISSION, bridgeStart(enabled = true, privileged = true, locationPermission = false))
    }
}
