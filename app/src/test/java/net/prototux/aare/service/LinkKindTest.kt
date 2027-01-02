package net.prototux.aare.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Each kind of link answers the four questions the way the service's three callers did with their
 * booleans, before there was a kind.
 */
class LinkKindTest {
    /** What a caller passed to startSession and what followed from it: wireless, trustOnFirstUse, Bluetooth watched, ended by wireless off. */
    private data class Before(val wireless: Boolean, val trustOnFirstUse: Boolean, val watchesBluetooth: Boolean, val endedByWirelessOff: Boolean)

    private val address = "AA:BB:CC:DD:EE:FF"
    private fun isAddress(key: String) = Regex("([0-9A-F]{2}:){5}[0-9A-F]{2}").matches(key)

    private fun now(kind: LinkKind, peerKey: String) =
        Before(kind.notUsb, kind.trustOnFirstUse, kind.watchesBluetooth(peerKey, ::isAddress), kind.endedByWirelessOff)

    @Test fun usbIsWhatOpenUsbPassed() {
        assertEquals(Before(wireless = false, trustOnFirstUse = false, watchesBluetooth = false, endedByWirelessOff = false),
            now(LinkKind.USB, "usb:Maker:Model:serial"))
    }

    @Test fun wirelessIsWhatTheWirelessConnectionPassed() {
        assertEquals(Before(wireless = true, trustOnFirstUse = true, watchesBluetooth = true, endedByWirelessOff = true),
            now(LinkKind.WIRELESS, address))
    }

    @Test fun theHeadUnitServerCountsAsWirelessButIsNeitherTrustedAtOnceNorEndedByWirelessOff() {
        assertEquals(Before(wireless = true, trustOnFirstUse = false, watchesBluetooth = false, endedByWirelessOff = false),
            now(LinkKind.HEAD_UNIT_SERVER, "tcp"))
    }

    @Test fun theseAreAllTheKinds() {
        assertEquals(listOf(LinkKind.USB, LinkKind.WIRELESS, LinkKind.HEAD_UNIT_SERVER), LinkKind.entries)
    }

    @Test fun usbNeverAsksWhetherItsPeerKeyIsAnAddress() {
        assertFalse(LinkKind.USB.watchesBluetooth(address) { throw AssertionError("asked for USB") })
    }

    @Test fun onlyItsPeerKeyKeepsTheHeadUnitServerFromBeingWatched() {
        assertTrue(LinkKind.HEAD_UNIT_SERVER.watchesBluetooth(address, ::isAddress))
    }

    @Test fun settlingALanOneShotClearsOnlyItsFlag() {
        val plain = SessionInfo(LinkKind.HEAD_UNIT_SERVER, "tcp", startedAt = 10, certificateName = "c")
        assertFalse(plain.lanOneShot)
        assertEquals(plain, plain.copy(lanOneShot = true).settled())
        assertEquals(plain, plain.settled())
    }

    /** A head unit that opens USB long before it talks (25 s on a Mazda) must not lose its link to wireless. */
    @Test fun onlyAUsbLinkThatMayBeGoneGivesWayAndOnlyUntilTheHeadUnitAnswers() {
        val announced = SessionInfo(LinkKind.USB, "usb:x", startedAt = 10, certificateName = "c")
        assertFalse(announced.givesWay(reachedHeadUnit = false))
        val stillListed = announced.copy(maybeGone = true)
        assertTrue(stillListed.givesWay(reachedHeadUnit = false))
        assertFalse(stillListed.givesWay(reachedHeadUnit = true))
    }

    /** A plugged-in head unit that only checked the phone may start wirelessly instead (#274). */
    @Test fun aLinkThatOnlyWaitsAfterASupportCheckGivesWay() {
        val announced = SessionInfo(LinkKind.USB, "usb:x", startedAt = 10, certificateName = "c")
        assertTrue(announced.givesWay(reachedHeadUnit = false, onlyChecked = true))
        assertFalse(announced.givesWay(reachedHeadUnit = true, onlyChecked = false))
    }
}
