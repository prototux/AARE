package net.prototux.aare.transport

import org.junit.Assert.assertEquals
import org.junit.Test

class UsbPeerKeyTest {
    /** Cars trusted today keep the same key: a real serial is unchanged. */
    @Test fun aRealSerialIsKept() {
        assertEquals("usb:Renault|Easylink|0123ABCD", UsbPeerKey.of("Renault", "Easylink", "0123ABCD"))
    }

    @Test fun noSerialIsAnEmptyOne() {
        assertEquals("usb:Dacia|Media|", UsbPeerKey.of("Dacia", "Media", null))
        assertEquals("usb:Dacia|Media|", UsbPeerKey.of("Dacia", "Media", ""))
    }

    /** #452: an array reference changes at each connection, so the car must get the same key anyway. */
    @Test fun anArrayReferenceSerialIsLeftOut() {
        val first = UsbPeerKey.of("Dacia", "Media", "[B@5f3a2c1")
        assertEquals("usb:Dacia|Media|", first)
        assertEquals(first, UsbPeerKey.of("Dacia", "Media", "[B@9e8d7a6"))
    }

    /** Only a whole array reference is left out, not a serial that merely contains one. */
    @Test fun aSerialContainingAnArrayReferenceIsKept() {
        assertEquals("usb:X|Y|SN[B@12]", UsbPeerKey.of("X", "Y", "SN[B@12]"))
    }
}
