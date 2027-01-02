package net.prototux.aare.service

import net.prototux.aare.aap.wireless.WppStartReason.AUTO_LAUNCH
import net.prototux.aare.aap.wireless.WppStartReason.USER_REQUEST
import net.prototux.aare.transport.wireless.FakeSetupLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The car asks to start over the setup link: what ends, what connects, and what keeps the link and the service. */
class CarConnectButtonTest {
    private val car = "00:11:22:33:44:55"
    private var now = 1_000_000L
    private val done = mutableListOf<String>()

    private val service = object : CarConnectButton.Service {
        var startedAt = 0L
        var pictureShown = false
        var running: String? = null
        var awake = false
        var bluetoothDown: () -> Unit = {}
        override val session get() = running?.let { CarConnectButton.Session(it, now - startedAt, pictureShown) }
        override fun endSession() { done += "end session" }
        override fun connect(address: String) { done += "connect $address" }
        override fun keepAlive(address: String, onBluetoothDown: () -> Unit) { awake = true; bluetoothDown = onBluetoothDown }
        override fun letSleep() { awake = false }
        override fun showWaiting(waiting: Boolean) { done += if (waiting) "show waiting" else "show not connected" }
        override fun waitedEnough() { done += "waited enough" }
        override fun onMain(action: () -> Unit) = action()
        override fun note(line: String) = println(line)
    }
    private val button = CarConnectButton(service) { now }

    /** A session over [setup] that has run for a minute. */
    private fun sessionOver(setup: FakeSetupLink, pictureShown: Boolean = false) {
        service.running = car
        service.startedAt = now
        service.pictureShown = pictureShown
        button.watch(car, setup.link)
        now += 60_000
    }

    private fun sessionEnds() {
        service.running = null
        if (button.restarts()) done += "reconnect"
        button.onSessionEnded()
    }

    /** A session that was disconnected on the phone a minute ago. */
    private fun disconnected(setup: FakeSetupLink) {
        sessionOver(setup, pictureShown = true)
        button.disconnected()
        sessionEnds()
        now += 60_000
        done.clear()
    }

    private fun FakeSetupLink.asks(reason: Int?) = link.onStartRequest(reason)

    @Test fun theCarsButtonWhileItShowsItsOwnScreenStartsTheSessionAfresh() {
        val setup = FakeSetupLink()
        sessionOver(setup)
        setup.asks(AUTO_LAUNCH)
        assertEquals("the car is answered before the session ends", emptyList<String>(), done)
        setup.link.ended()
        assertEquals(listOf("end session"), done)
        sessionEnds()
        assertEquals(listOf("end session", "reconnect"), done)
        assertFalse("once: what ends later reconnects nothing", button.restarts())
    }

    @Test fun aCarThatEndsTheSessionItselfAfterAskingIsReconnectedOnce() {
        val setup = FakeSetupLink()
        sessionOver(setup)
        setup.asks(null)
        sessionEnds()
        setup.link.ended()
        assertEquals(listOf("reconnect"), done)
    }

    @Test fun whileTheCarShowsAareNothingHappens() {
        val setup = FakeSetupLink()
        sessionOver(setup, pictureShown = true)
        setup.asks(USER_REQUEST)
        setup.link.ended()
        sessionEnds()
        assertEquals(emptyList<String>(), done)
    }

    @Test fun afterADisconnectTheLinkIsKeptForTheCarsButton() {
        val setup = FakeSetupLink()
        sessionOver(setup, pictureShown = true)
        button.disconnected()
        assertTrue(button.waiting)
        assertTrue(service.awake)
        sessionEnds()
        assertEquals(listOf("show waiting"), done)

        now += 60_000
        setup.asks(AUTO_LAUNCH)
        setup.asks(null)
        assertEquals("only the person undoes a Disconnect", listOf("show waiting"), done)
        setup.asks(USER_REQUEST)
        setup.link.ended()
        assertEquals(listOf("show waiting", "connect $car"), done)
        assertEquals("the old link is closed before the car is dialled", 1, setup.closed)
        assertFalse(button.waiting)
        assertFalse(service.awake)
    }

    @Test fun aCarThatIsGoneLeavesNothingBehind() {
        val setup = FakeSetupLink()
        disconnected(setup)
        setup.link.ended()
        assertEquals(1, setup.closed)
        assertFalse(button.waiting)
        assertFalse(service.awake)
        assertEquals(listOf("show not connected", "waited enough"), done)
    }

    @Test fun theLinkIsClosedWhenTheCarsBluetoothGoes() {
        val setup = FakeSetupLink()
        disconnected(setup)
        service.bluetoothDown()
        assertEquals(1, setup.closed)
    }

    @Test fun stoppingAareClosesTheKeptLink() {
        val setup = FakeSetupLink()
        disconnected(setup)
        button.letGo()
        assertEquals(1, setup.closed)
        assertFalse(button.waiting)
        assertFalse(service.awake)
        // The car's last words on it start nothing.
        setup.asks(USER_REQUEST)
        setup.link.ended()
        assertEquals(listOf("show not connected", "waited enough"), done)
    }

    @Test fun aStopWhileTheSessionStartsAfreshConnectsNothing() {
        val setup = FakeSetupLink()
        sessionOver(setup)
        setup.asks(USER_REQUEST)
        setup.link.ended()
        button.letGo()
        sessionEnds()
        assertEquals("nothing reconnects", listOf("end session"), done)
    }

    @Test fun aDisconnectWhileTheSessionStartsAfreshConnectsNothing() {
        val setup = FakeSetupLink()
        sessionOver(setup)
        setup.asks(USER_REQUEST)
        button.disconnected()
        sessionEnds()
        setup.link.ended()
        assertFalse(done.any { "connect $car" in it || it == "reconnect" })
        assertFalse(button.waiting)
    }

    @Test fun anOrdinaryEndKeepsNothing() {
        val setup = FakeSetupLink()
        sessionOver(setup)
        sessionEnds()
        assertFalse(button.waiting)
        assertEquals(emptyList<String>(), done)
    }

    @Test fun aLinkOfAnotherSessionIsNotWatched() {
        val setup = FakeSetupLink()
        service.running = "usb"
        button.watch(car, setup.link)
        button.disconnected()
        assertFalse(button.waiting)
    }
}
