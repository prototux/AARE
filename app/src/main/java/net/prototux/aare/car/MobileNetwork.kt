package net.prototux.aare.car

import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager

/** The kind of mobile network the phone uses for data, slowest first, with the [label] a phone's status bar shows for it. */
enum class MobileNetwork(val label: String) {
    GPRS("G"), EDGE("E"), CDMA("1X"), UMTS("3G"), HSPA("H"), HSPA_PLUS("H+"), LTE("4G"), LTE_PLUS("4G+"), NR("5G"), NR_PLUS("5G+");

    /** 2G: the network answers, but maps, music and the weather hardly load over it. */
    val slow: Boolean get() = this <= CDMA

    /** Which of the G's it is, for the log: the kinds within one change all the time. */
    val generation: String get() = when {
        this <= CDMA -> "2G"
        this <= HSPA_PLUS -> "3G"
        this <= LTE_PLUS -> "4G"
        else -> "5G"
    }

    companion object {
        /**
         * The network of a TelephonyManager.NETWORK_TYPE_[type], with the TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_[shown]
         * that tells what it comes with (more bands at once, 5G beside 4G). Null for none, and for calls over Wi-Fi.
         */
        @Suppress("DEPRECATION") // the old kinds are still what an old network answers
        fun of(type: Int, shown: Int = TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NONE): MobileNetwork? = when (type) {
            TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_GSM -> GPRS
            TelephonyManager.NETWORK_TYPE_EDGE -> EDGE
            TelephonyManager.NETWORK_TYPE_CDMA, TelephonyManager.NETWORK_TYPE_1xRTT, TelephonyManager.NETWORK_TYPE_IDEN -> CDMA
            TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_TD_SCDMA, TelephonyManager.NETWORK_TYPE_EHRPD,
            TelephonyManager.NETWORK_TYPE_EVDO_0, TelephonyManager.NETWORK_TYPE_EVDO_A, TelephonyManager.NETWORK_TYPE_EVDO_B -> UMTS
            TelephonyManager.NETWORK_TYPE_HSDPA, TelephonyManager.NETWORK_TYPE_HSUPA, TelephonyManager.NETWORK_TYPE_HSPA -> HSPA
            TelephonyManager.NETWORK_TYPE_HSPAP -> HSPA_PLUS
            TelephonyManager.NETWORK_TYPE_LTE, LTE_CA -> when (shown) {
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_CA, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_ADVANCED_PRO -> LTE_PLUS
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA -> NR
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA_MMWAVE, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED -> NR_PLUS
                else -> if (type == LTE_CA) LTE_PLUS else LTE
            }
            TelephonyManager.NETWORK_TYPE_NR -> when (shown) {
                TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA_MMWAVE, TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED -> NR_PLUS
                else -> NR
            }
            else -> null
        }

        /** TelephonyManager.NETWORK_TYPE_LTE_CA, which Android keeps to itself. */
        private const val LTE_CA = 19
    }
}

/** The phone's mobile network as its status bar shows it: [bars], 0 to 4 (null without a SIM), and what [network] it is (null without one). */
data class MobileSignal(val bars: Int?, val network: MobileNetwork?)
