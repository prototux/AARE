package net.prototux.aare.car

import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the phone calls its mobile network, as the car screen shows it. */
class MobileNetworkTest {
    @Test
    @Suppress("DEPRECATION")
    fun theOldNetworks() {
        assertEquals("G", label(TelephonyManager.NETWORK_TYPE_GPRS))
        assertEquals("G", label(TelephonyManager.NETWORK_TYPE_GSM))
        assertEquals("E", label(TelephonyManager.NETWORK_TYPE_EDGE))
        assertEquals("1X", label(TelephonyManager.NETWORK_TYPE_1xRTT))
        assertEquals("3G", label(TelephonyManager.NETWORK_TYPE_UMTS))
        assertEquals("3G", label(TelephonyManager.NETWORK_TYPE_EVDO_A))
        assertEquals("H", label(TelephonyManager.NETWORK_TYPE_HSDPA))
        assertEquals("H+", label(TelephonyManager.NETWORK_TYPE_HSPAP))
    }

    @Test
    fun lteWithWhatItComesWith() {
        val lte = TelephonyManager.NETWORK_TYPE_LTE
        assertEquals("4G", label(lte))
        assertEquals("4G+", label(lte, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_CA))
        assertEquals("4G+", label(lte, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_ADVANCED_PRO))
        // 5G beside a 4G network, as every network in Europe starts with it.
        assertEquals("5G", label(lte, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA))
        assertEquals("5G+", label(lte, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED))
        // Android's own number for 4G on more than one band.
        assertEquals("4G+", label(19))
    }

    @Test
    fun fiveG() {
        assertEquals("5G", label(TelephonyManager.NETWORK_TYPE_NR))
        assertEquals("5G+", label(TelephonyManager.NETWORK_TYPE_NR, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED))
    }

    @Test
    fun nothingWithoutAMobileNetwork() {
        assertNull(label(TelephonyManager.NETWORK_TYPE_UNKNOWN))
        assertNull(label(TelephonyManager.NETWORK_TYPE_IWLAN))
        assertNull(label(99))
    }

    @Test
    fun only2GIsSlow() {
        assertEquals(listOf("G", "E", "1X"), MobileNetwork.entries.filter { it.slow }.map { it.label })
    }

    private fun label(type: Int, shown: Int = TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NONE) = MobileNetwork.of(type, shown)?.label
}
