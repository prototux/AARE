package net.prototux.aare.transport.wireless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which setup links can outlive their session, for the car's connect button. */
class SetupLinkTest {
    @Test fun aBluetoothLinkIsKeptUntilItIsClosed() {
        val car = FakeSetupLink()
        assertFalse(car.link.kept)
        assertTrue(car.link.keep())
        assertTrue(car.link.kept)
        assertEquals(0, car.closed)
        car.link.close()
        assertEquals(1, car.closed)
    }

    @Test fun aLinkOverTheCarsWifiCantBeKept() {
        val car = FakeSetupLink(overBluetooth = false)
        assertFalse(car.link.keep())
        assertFalse(car.link.kept)
    }

    @Test fun aLinkTheCarHungUpCantBeKept() {
        val car = FakeSetupLink()
        var gone = 0
        car.link.onGone = { gone++ }
        car.link.ended()
        assertEquals(1, gone)
        assertTrue(car.link.gone)
        assertFalse(car.link.keep())
        assertEquals("its session closes it", 0, car.closed)
    }

    @Test fun aKeptLinkThatEndsIsClosed() {
        val car = FakeSetupLink()
        var closedWhenGone = -1
        car.link.onGone = { closedWhenGone = car.closed }
        car.link.keep()
        car.link.ended()
        assertEquals("before anything dials again", 1, closedWhenGone)
    }
}
