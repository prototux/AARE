package net.prototux.aare.service

import android.os.Build
import net.prototux.aare.aap.wireless.WifiCredentials
import net.prototux.aare.aap.wireless.WirelessBootstrapException

/** The car's Wi-Fi, for the person to join in Android's settings. In memory only, and never in a log: [toString] says nothing. */
class WifiToJoin(val ssid: String, val password: String) {
    override fun toString() = "WifiToJoin"
}

/**
 * The car's Wi-Fi to offer after an attempt failed with [e], or null. Only on Android 10: its dialog
 * doesn't find some cars' networks, whatever AARE asks for, while joining by hand works (#347).
 * [asked]: what Android was asked to join, null when it came to nothing before that.
 */
internal fun wifiToJoinByHand(e: Throwable, asked: WifiCredentials?, sdk: Int = Build.VERSION.SDK_INT): WifiToJoin? {
    if (sdk != Build.VERSION_CODES.Q || asked == null || asked.password.isEmpty()) return null
    val failed = generateSequence(e) { it.cause }.any { it is WirelessBootstrapException && it.joinFailed }
    return if (failed) WifiToJoin(asked.ssid, asked.password) else null
}
