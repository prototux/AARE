package net.prototux.aare.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where a head unit's identity is kept: the wireless address only for a `changingWifi` screen that announces none. */
class IdentityKeyTest {
    private val announced = "00:11:22:33:44:55"
    private val peer = "AA:BB:CC:DD:EE:FF"

    @Test fun theAnnouncedAddressAlwaysWins() {
        assertEquals(announced, identityKey(announced, peer, changingWifi = false))
        assertEquals(announced, identityKey(announced, peer, changingWifi = true))
    }

    @Test fun aChangingWifiScreenWithoutOneIsKeptByItsWirelessAddress() {
        assertEquals(peer, identityKey(null, peer, changingWifi = true))
    }

    @Test fun anyOtherCarWithoutOneKeepsNoIdentity() {
        // An adapter passing a head unit's identity through must not get the head unit's rules.
        assertNull(identityKey(null, peer, changingWifi = false))
        assertNull(identityKey(null, null, changingWifi = true))
    }
}
