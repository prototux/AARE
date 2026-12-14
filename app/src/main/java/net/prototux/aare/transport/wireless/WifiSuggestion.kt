package net.prototux.aare.transport.wireless

import android.annotation.SuppressLint
import android.content.Context
import android.net.MacAddress
import android.net.wifi.WifiManager
import android.os.Build
import android.net.wifi.WifiNetworkSuggestion
import net.prototux.aare.aap.AapLog
import net.prototux.aare.aap.wireless.WifiCredentials
import net.prototux.aare.aap.wireless.WifiSecurity

/**
 * The head unit's access point as a [WifiNetworkSuggestion]: a network Android may join by itself,
 * with no "connect to device" dialog. The specifier path ([HeadUnitNetwork]) needs someone to
 * approve its dialog, which cannot happen while the phone sits locked in a pocket, so the phone
 * ended up on mobile data until it was unlocked.
 *
 * A suggestion is remembered by the Wi-Fi service and matches on scan results, so once it is
 * approved (Android 10 asks once, with a notification) the phone auto-joins the car's Wi-Fi as
 * soon as the car is on. [HeadUnitNetwork] then finds that network with its normal lookup and
 * needs no request at all. The suggestion is local to the app (never the default route), and
 * adding it again is harmless.
 *
 * Android 10+ only; below that [HeadUnitNetwork.joinLegacy] adds a normal configuration.
 */
@SuppressLint("MissingPermission") // a missing location permission fails the call and is logged, not thrown
internal object WifiSuggestion {

    /**
     * Offers [credentials] to Android as a network suggestion. Returns whether the network is now
     * known to the Wi-Fi service (added now or already there), so the caller can wait a moment for
     * it to auto-join before falling back to a specifier request.
     */
    fun suggest(context: Context, credentials: WifiCredentials, log: AapLog): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val wifi = context.getSystemService(WifiManager::class.java) ?: return false
        val suggestion = runCatching { build(credentials) }.getOrElse {
            log.w("wireless: can't suggest \"${credentials.ssid}\": ${it.message}")
            return false
        }
        val status = runCatching { wifi.addNetworkSuggestions(listOf(suggestion)) }.getOrElse {
            log.w("wireless: Android refused the suggestion for \"${credentials.ssid}\": ${it.message}")
            return false
        }
        log.i("wireless: Wi-Fi suggestion for \"${credentials.ssid}\": ${statusName(status)}")
        remember(context, credentials)
        // A scan right away lets the Wi-Fi service match the new suggestion. On Android 10 the first
        // match is also what brings up the one-time "allow this app's suggested networks" notice.
        runCatching {
            @Suppress("DEPRECATION") // still the only way for an app to ask; the service may throttle it
            wifi.startScan()
        }
        return status == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS ||
            status == WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE
    }

    /**
     * Stops suggesting the network added last, for when the user turns the option off: a leftover
     * suggestion would keep pulling the phone onto the car's Wi-Fi even with the option disabled.
     */
    fun forgetLast(context: Context, log: AapLog) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ssid = prefs.getString("ssid", null) ?: return
        val security = runCatching { WifiSecurity.valueOf(prefs.getString("security", "").orEmpty()) }
            .getOrDefault(WifiSecurity.WPA2_PERSONAL)
        val credentials = WifiCredentials(
            ssid = ssid,
            password = prefs.getString("password", "").orEmpty(),
            bssid = prefs.getString("bssid", null),
            security = security,
            securityMode = 0,
            accessPointType = null,
        )
        val wifi = context.getSystemService(WifiManager::class.java)
        if (wifi != null) {
            runCatching { wifi.removeNetworkSuggestions(listOf(build(credentials))) }
                .onFailure { log.w("wireless: can't remove the Wi-Fi suggestion for \"$ssid\": ${it.message}") }
                .onSuccess { log.i("wireless: removed the Wi-Fi suggestion for \"$ssid\"") }
        }
        prefs.edit().clear().apply()
    }

    /** Keeps the last suggestion, so [forgetLast] can remove exactly what was added. */
    private fun remember(context: Context, c: WifiCredentials) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("ssid", c.ssid)
            .putString("password", c.password)
            .putString("bssid", c.bssid)
            .putString("security", c.security.name)
            .apply()
    }

    private fun build(c: WifiCredentials): WifiNetworkSuggestion {
        val builder = WifiNetworkSuggestion.Builder().setSsid(c.ssid)
        // Pin the BSSID the car sent, like the specifier: a look-alike AP with the same SSID is never reused.
        c.bssid?.let { runCatching { builder.setBssid(MacAddress.fromString(it)) } }
        when (c.security) {
            WifiSecurity.OPEN -> {}
            // A transition-mode (WPA2/WPA3) access point accepts a WPA2 PSK.
            WifiSecurity.WPA2_PERSONAL, WifiSecurity.WPA2_WPA3_PERSONAL -> builder.setWpa2Passphrase(c.password)
            WifiSecurity.WPA3_PERSONAL -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    throw IllegalArgumentException("WPA3-only networks need Android 11 or newer for suggestions")
                }
                builder.setWpa3Passphrase(c.password)
            }
            WifiSecurity.UNSUPPORTED -> throw IllegalArgumentException("security mode ${c.securityMode} is not supported")
        }
        return builder.build()
    }

    private fun statusName(status: Int): String = when (status) {
        WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS -> "added"
        WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE -> "already added"
        WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_APP_DISALLOWED -> "the app may not suggest networks (was it denied?)"
        WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_NOT_ALLOWED -> "not allowed now"
        WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_EXCEEDS_MAX_PER_APP -> "too many suggestions for this app"
        WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_INTERNAL -> "internal Wi-Fi error"
        else -> "status $status"
    }

    private const val PREFS = "wifi_suggestion"
}
