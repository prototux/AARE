package net.prototux.aare.transport.wireless

import org.junit.Assert.assertEquals
import org.junit.Test

/** What the shell's list of Wi-Fi networks says about one of them (Android 17; the names and addresses are made up). */
class ScanTableTest {
    private val table = """
            BSSID              Frequency      RSSI           Age(sec)     SSID                                 Flags
          02:00:00:00:00:01       2412        -63              0,366    Home                              [WPA2-PSK-CCMP-128][RSN-PSK-CCMP-128][ESS]
          02:00:00:00:00:02       5180        -81              0,371    CAR 1                             [RSN-PSK-CCMP-128][ESS][WPS]
          02:00:00:00:00:03       5180        -77              0,371    CAR 1                             [ESS]
          02:00:00:00:00:04       2462        -40             95,366    Parked                            [ESS]
          02:00:00:00:00:05       2462        -41            >1000.0    Old                               [ESS]
          02:00:00:00:00:06       2462        -42            ___?___    Unknown                           [ESS]
          02:00:00:00:00:07       2462        -58(0:-60/1:-58)  0.366                                     [ESS]
          02:00:00:00:00:08       2412          0              0,366    Unmeasured                        [ESS]
    """.trimIndent()

    private fun find(ssid: String, bssid: String? = null, maxAgeMs: Long = 3_000) = ScanTable.find(table, ssid, bssid, maxAgeMs)

    @Test fun byItsAddressOrItsName() {
        assertEquals(-81, find("CAR 1", "02:00:00:00:00:02"))
        assertEquals(-81, find("CAR 1", "02:00:00:00:00:02".uppercase()))
        assertEquals("the strongest of that name", -77, find("CAR 1"))
        assertEquals(-58, find("hidden", "02:00:00:00:00:07"))
    }

    /** Read as a signal, it would be the strongest there is. */
    @Test fun zeroIsNotASignal() = assertEquals(IShellWifi.NOT_HEARD, find("Unmeasured"))

    /** Heard in an earlier scan: that is where the phone was. */
    @Test fun anOldLineIsNotHeard() {
        for (name in listOf("Parked", "Old", "Unknown", "CAR")) assertEquals(name, IShellWifi.NOT_HEARD, find(name))
        assertEquals(-40, find("Parked", maxAgeMs = 96_000))
    }

    @Test fun nothingNewIsNoScan() {
        assertEquals(IShellWifi.NO_SCAN, find("Home", maxAgeMs = 100))
        assertEquals(IShellWifi.NO_SCAN, ScanTable.find("", "Home", null, 3_000))
        assertEquals(IShellWifi.NO_SCAN, ScanTable.find("No scan results", "Home", null, 3_000))
    }
}
