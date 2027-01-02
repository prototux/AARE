package net.prototux.aare.transport.carplay

import java.net.InetAddress
import net.prototux.aare.aap.wireless.WifiSecurity as Joined
import net.prototux.aare.car.PhoneBluetoothAddress
import net.prototux.aare.carplay.accessory.CarWifi
import net.prototux.aare.carplay.accessory.WifiSecurity
import net.prototux.aare.transport.carplay.CarPlayWireless.Companion.credentials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarPlayWirelessTest {
    private fun address(text: String) = InetAddress.getByName(text)

    @Test
    fun thePhonesWifiAddress() {
        assertEquals("AA:BB:CC:01:02:03", wifiAddressFrom(listOf(address("192.168.1.5"), address("fe80::a8bb:ccff:fe01:203"))))
        assertNull("not made from it", wifiAddressFrom(listOf(address("fe80::1234:5678:9abc:def0"))))
        assertNull(wifiAddressFrom(listOf(address("192.168.1.5"))))
    }

    @Test
    fun theCarsWifi() {
        fun of(security: WifiSecurity, passphrase: String = "a secret") = CarWifi("Car", passphrase, security, 36).credentials()
        assertEquals(Joined.WPA2_PERSONAL, of(WifiSecurity.WPA2).security)
        assertEquals(Joined.WPA2_WPA3_PERSONAL, of(WifiSecurity.WPA3_OR_WPA2).security)
        assertEquals(Joined.WPA3_PERSONAL, of(WifiSecurity.WPA3).security)
        assertEquals(Joined.OPEN, of(WifiSecurity.OPEN, "").security)
        assertEquals("a secret", of(WifiSecurity.WPA2).password)
    }

    @Test
    fun thePhonesBluetoothAddress() {
        assertTrue(PhoneBluetoothAddress.isReal("aa:BB:cc:00:11:22"))
        for (no in listOf(null, "", "02:00:00:00:00:00", "AA:BB:CC:00:11", "AA-BB-CC-00-11-22")) assertFalse("$no", PhoneBluetoothAddress.isReal(no))
    }
}
