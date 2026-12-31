package net.prototux.aare.transport.wireless

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.MacAddress
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import net.prototux.aare.aap.AapLog
import net.prototux.aare.aap.wireless.JoinResult
import net.prototux.aare.aap.wireless.WifiCredentials
import net.prototux.aare.aap.wireless.WifiSecurity
import net.prototux.aare.aap.wireless.WppStatus
import net.prototux.aare.devlog.DevLog
import java.net.Inet4Address
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * The head unit's Wi-Fi network for one session: joined with a [WifiNetworkSpecifier] request,
 * which gives an app-private, local-only network (no internet, never the default route) that
 * lasts as long as the request is registered. Sockets must be bound to [network].
 *
 * Android 10+ shows a system "connect to device" dialog for such a request, unless this app
 * already got approval for the same SSID *and* BSSID (hence passing the BSSID when known). The
 * request is only accepted from a foreground app (or, on newer versions, a foreground service).
 * On single-radio phones, joining drops the phone's normal Wi-Fi for the session.
 */
@SuppressLint("MissingPermission") // checked by WirelessConnector before use
internal class HeadUnitNetwork(
    context: Context,
    private val log: AapLog,
    /** How long the request may take, user approval included. */
    private val timeoutMs: Long,
    private val matchBssid: Boolean = true,
    /** Called right before the network request; the handle it returns is closed (in a finally) once the request is answered. */
    private val preApprove: ((WifiCredentials) -> AutoCloseable?)? = null,
    /** Android 10+: wait for the network to show up in a scan before the request ([awaitVisible]). */
    private val awaitScan: Boolean = false,
    /** See [WirelessConnector.Options.onWifiSignal]. */
    private val onSignal: ((ssid: String, bssid: String?, dbm: Int) -> Unit)? = null,
) {
    private val context = context.applicationContext
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val wifi = context.getSystemService(WifiManager::class.java)

    /** The joined network; null until [join] succeeded. */
    @Volatile var network: Network? = null
        private set
    @Volatile var ssid: String? = null
        private set
    /** The joined network going away, reported on a ConnectivityManager thread. */
    val loss = Loss()

    private var callback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var pending: CompletableFuture<JoinResult>? = null
    @Volatile private var released = false

    /**
     * Held while on the head unit's network: asks Android to keep the Wi-Fi radio out of power
     * save. Without it the phone drops into power save as the screen turns off or on (lock and
     * unlock), and for about a second audio and video to the car stall (2026-11-21 car logs).
     * Low latency is the mode that works on Android 14+ (high perf is ignored there), but Android
     * honours it only while the app counts as in the foreground; high perf covers older phones.
     */
    private val radioLocks = listOfNotNull(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) lock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "low latency") else null,
        @Suppress("DEPRECATION") lock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "high perf"),
    )

    private fun lock(mode: Int, name: String): Pair<WifiManager.WifiLock, String>? =
        runCatching { wifi?.createWifiLock(mode, "AARE:car")?.apply { setReferenceCounted(false) } }
            .getOrNull()?.let { it to name }

    // Synchronized: a release racing a join must not leave a lock held.
    @Synchronized
    private fun holdRadio() {
        // Joined can be reported twice (an existing network, then its callback): once is enough.
        if (released || radioLocks.isNotEmpty() && radioLocks.all { it.first.isHeld }) return
        val held = radioLocks.mapNotNull { (lock, name) ->
            runCatching { lock.acquire() }.fold({ name }, { e -> log.w("wireless: Wi-Fi $name lock refused: ${e.message}"); null })
        }
        log.i("wireless: holding Wi-Fi out of power save (${held.ifEmpty { listOf("no lock") }.joinToString()})")
    }

    @Synchronized
    private fun letRadioGo() {
        radioLocks.forEach { (lock, _) -> runCatching { if (lock.isHeld) lock.release() } }
    }

    /** Blocks until the phone has an IPv4 address on the head unit's network, or fails. */
    fun join(credentials: WifiCredentials): JoinResult {
        if (released) return JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE, "cancelled")
        if (wifi?.isWifiEnabled != true) {
            // Apps cannot turn Wi-Fi on since Android 10; the head unit shows its own hint for this status.
            return JoinResult.Failed(WppStatus.PHONE_WIFI_DISABLED, "Wi-Fi is turned off on the phone")
        }
        ssid = credentials.ssid
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) DevLog.learn(credentials.ssid)
        findExisting(credentials)?.let { return it }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return joinLegacy(credentials)
        if (awaitScan) awaitVisible(credentials.ssid)
        if (released) return JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE, "cancelled")

        val specifier = try {
            specifier(credentials)
        } catch (e: IllegalArgumentException) {
            return JoinResult.Failed(WppStatus.WIFI_INCORRECT_CREDENTIALS, "unusable credentials: ${e.message}")
        }
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(specifier)
            .build()
        val result = CompletableFuture<JoinResult>()
        pending = result
        val askedAt = SystemClock.elapsedRealtime()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) {
                log.i("wireless: the car's Wi-Fi available as $n")
                network = n
                connectivity.getLinkProperties(n)?.let { if (ipv4(it) != null) result.complete(joined(it)) }
            }

            // onAvailable can come before DHCP results are visible; wait for an IPv4 address.
            override fun onLinkPropertiesChanged(n: Network, lp: LinkProperties) {
                if (n == network && ipv4(lp) != null) result.complete(joined(lp))
            }

            override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) = heard(credentials, caps)

            // Not found within the timeout. Before it, the network was found but didn't let the phone on, or the
            // user declined the dialog: Android doesn't say which.
            override fun onUnavailable() {
                val tookMs = SystemClock.elapsedRealtime() - askedAt
                result.complete(JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE,
                    if (tookMs >= timeoutMs) "network \"${credentials.ssid}\" not found within ${timeoutMs / 1000} s"
                    else "network \"${credentials.ssid}\" didn't let the phone on after ${tookMs / 1000} s (weak signal, or it is just starting), " +
                        "or the connection request was declined"))
            }

            override fun onLost(n: Network) {
                if (n != network) return
                log.w("wireless: lost the head unit's network")
                if (result.isDone) loss.happened() else network = null
            }
        }
        callback = cb
        val approval = preApprove?.let { runCatching { it(credentials) }.onFailure { e -> log.w("wireless: pre-approval failed", e) }.getOrNull() }
        try {
            log.i("wireless: requesting the car's Wi-Fi (${credentials.security}); Android may ask the user to approve")
            connectivity.requestNetwork(request, cb, timeoutMs.toInt())
            if (released) { // raced with release()
                runCatching { connectivity.unregisterNetworkCallback(cb) }
                return JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE, "cancelled")
            }
            return try {
                result.get(timeoutMs + 5_000, TimeUnit.MILLISECONDS)
            } catch (e: TimeoutException) {
                JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE, "no address on \"${credentials.ssid}\" after ${timeoutMs / 1000} s")
            }
        } finally {
            // The approval covers every AARE request while it is on: only this join needed it.
            approval?.let { runCatching { it.close() } }
        }
    }

    /** Drops the network request (Android then disconnects from the head unit). Idempotent. */
    fun release() {
        released = true
        letRadioGo()
        pending?.complete(JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE, "cancelled"))
        callback?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
        callback = null
        network = null
        // Android 8/9: forget the network AARE added for this session.
        legacyNetworkId?.let { id -> @Suppress("DEPRECATION") runCatching { wifi?.removeNetwork(id) } }
        legacyNetworkId = null
    }

    /** The Wi-Fi configuration added by [joinLegacy], removed again by [release]. */
    @Volatile private var legacyNetworkId: Int? = null

    /**
     * Android 8 and 9 have no network specifier: add the head unit's network as an app-added Wi-Fi
     * configuration, connect to it, and wait for an IPv4 address on it.
     */
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission") // CHANGE_WIFI_STATE is a normal permission; SSIDs need location, asked at setup
    private fun joinLegacy(c: WifiCredentials): JoinResult {
        val wm = wifi ?: return JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE, "no Wi-Fi on this phone")
        val conf = android.net.wifi.WifiConfiguration().apply {
            SSID = "\"${c.ssid}\""
            if (matchBssid && c.bssid != null) BSSID = c.bssid
            when (c.security) {
                WifiSecurity.OPEN -> allowedKeyManagement.set(android.net.wifi.WifiConfiguration.KeyMgmt.NONE)
                // A transition-mode (WPA2/WPA3) access point accepts a WPA2 PSK.
                WifiSecurity.WPA2_PERSONAL, WifiSecurity.WPA2_WPA3_PERSONAL -> {
                    allowedKeyManagement.set(android.net.wifi.WifiConfiguration.KeyMgmt.WPA_PSK)
                    preSharedKey = "\"${c.password}\""
                }
                WifiSecurity.WPA3_PERSONAL ->
                    return JoinResult.Failed(WppStatus.WIFI_INCORRECT_CREDENTIALS, "WPA3-only networks need Android 10 or newer")
                WifiSecurity.UNSUPPORTED ->
                    return JoinResult.Failed(WppStatus.WIFI_INCORRECT_CREDENTIALS, "security mode ${c.securityMode} is not supported")
            }
        }
        val id = wm.addNetwork(conf)
        if (id == -1) return JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE, "Android refused to add \"${c.ssid}\"")
        legacyNetworkId = id
        log.i("wireless: joining the car's Wi-Fi (Android 8/9)")

        val result = CompletableFuture<JoinResult>()
        pending = result
        val listen = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            // The network id, not the SSID: Android 9 reports "<unknown ssid>" without location services.
            private fun ours() = wm.connectionInfo?.networkId == id

            override fun onAvailable(n: Network) {
                if (!ours()) return
                network = n
                connectivity.getLinkProperties(n)?.let { if (ipv4(it) != null) result.complete(joined(it)) }
            }

            override fun onLinkPropertiesChanged(n: Network, lp: LinkProperties) {
                if (network == null && ours()) network = n
                if (n == network && ipv4(lp) != null) result.complete(joined(lp))
            }

            override fun onLost(n: Network) {
                if (n != network) return
                log.w("wireless: lost the head unit's network")
                if (result.isDone) loss.happened() else network = null
            }
        }
        callback = cb
        connectivity.registerNetworkCallback(listen, cb)
        wm.disconnect()
        wm.enableNetwork(id, true)
        wm.reconnect()
        return try {
            result.get(timeoutMs + 5_000, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE, "no address on \"${c.ssid}\" after ${timeoutMs / 1000} s")
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun specifier(c: WifiCredentials): WifiNetworkSpecifier {
        val builder = WifiNetworkSpecifier.Builder().setSsid(c.ssid)
        val bssid = c.bssid
        if (matchBssid && bssid != null) builder.setBssid(MacAddress.fromString(bssid))
        when (c.security) {
            WifiSecurity.OPEN -> {}
            // A transition-mode (WPA2/WPA3) access point accepts a WPA2 PSK, also from phones without SAE.
            WifiSecurity.WPA2_PERSONAL, WifiSecurity.WPA2_WPA3_PERSONAL -> builder.setWpa2Passphrase(c.password)
            WifiSecurity.WPA3_PERSONAL -> builder.setWpa3Passphrase(c.password)
            WifiSecurity.UNSUPPORTED -> throw IllegalArgumentException("security mode ${c.securityMode} is not supported")
        }
        return builder.build()
    }

    /**
     * Waits (up to [VISIBLE_WAIT_MS]) until the head unit's network shows up in a Wi-Fi scan, for
     * head units with the `changingWifi` quirk (vehicles.json). Android's "connect to device"
     * dialog scans once when the request is made and then only every 10 s: a head unit that turns
     * its access point on a moment after sending the credentials is missed by the first scan, and
     * the dialog stays empty for ~10 s more. Aftermarket screens that name their network anew each
     * time also start their setup over after ~16 s without the phone, so that wait made them miss
     * the connection again and again. Scanning ourselves until the network is there lets the
     * dialog's first scan find it. When a scan can't show it ([scanUnusable]) the request is made
     * at once, and when it doesn't show up in time the request goes ahead as before.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    @Suppress("DEPRECATION") // startScan and scanResults: still the only way for an app, and allowed while in the foreground
    private fun awaitVisible(ssid: String) {
        val wm = wifi ?: return
        val fineLocation = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        // Not knowing counts as on: the wait then runs as it would have.
        val locationOn = runCatching { context.getSystemService(LocationManager::class.java)?.isLocationEnabled }.getOrNull() ?: true
        scanUnusable(fineLocation, locationOn)?.let {
            log.w("wireless: not waiting for the car's Wi-Fi in a scan ($it); asking Android at once")
            return
        }
        fun visible() = runCatching { wm.scanResults }.getOrNull().orEmpty().any { it.SSID == ssid }
        val start = System.currentTimeMillis()
        var nextScan = start
        while (!released) {
            if (visible()) {
                val waited = System.currentTimeMillis() - start
                if (waited > 0) log.i("wireless: the car's Wi-Fi showed up in a scan after ${waited} ms")
                return
            }
            val now = System.currentTimeMillis()
            if (now - start >= VISIBLE_WAIT_MS) {
                log.w("wireless: the car's Wi-Fi didn't show up in a scan within ${VISIBLE_WAIT_MS / 1000} s; asking Android anyway")
                return
            }
            // Apps may scan 4 times in 2 minutes; Android's own scans fill scanResults as well.
            if (now >= nextScan) {
                runCatching { wm.startScan() }
                nextScan = now + SCAN_EVERY_MS
            }
            Thread.sleep(VISIBLE_POLL_MS)
        }
    }

    /**
     * If the phone already is on that SSID (a saved network, or a previous session's request still
     * up), a specifier request could make Android tear that connection down and rebuild it; use
     * the existing network instead. Reading SSIDs needs the location permission; without it we
     * just make the request. When the head unit gave a BSSID the network must match it too, so a
     * look-alike access point with the same SSID is never reused.
     */
    private fun findExisting(c: WifiCredentials): JoinResult? {
        val ssid = c.ssid
        val wantBssid = if (matchBssid) c.bssid else null
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        // On no Wi-Fi at all, as usual on the road: nothing to look for, and the request goes out at once.
        if (!onWifi()) return null
        val found = CompletableFuture<Network>()
        val listen = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Since Android 12 the SSID is only in the capabilities' WifiInfo, and only with this flag.
            object : ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
                override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) {
                    val info = caps.transportInfo as? WifiInfo ?: return
                    if (unquote(info.ssid) == ssid && bssidMatches(info.bssid, wantBssid)) {
                        found.complete(n)
                        heard(c, caps)
                    }
                }
                override fun onLost(n: Network) = onExistingLost(n, found)
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                @Suppress("DEPRECATION") // the only way to read the SSID on Android 10/11
                override fun onAvailable(n: Network) {
                    val info = wifi?.connectionInfo
                    if (unquote(info?.ssid) == ssid && bssidMatches(info?.bssid, wantBssid)) found.complete(n)
                }
                override fun onLost(n: Network) = onExistingLost(n, found)
            }
        }
        connectivity.registerNetworkCallback(listen, cb)
        // Callbacks for networks that are already up arrive right after registration.
        val n = runCatching { found.get(EXISTING_LOOKUP_MS, TimeUnit.MILLISECONDS) }.getOrNull()
        val lp = n?.let { connectivity.getLinkProperties(it) }
        if (n == null || lp == null || ipv4(lp) == null || released) {
            runCatching { connectivity.unregisterNetworkCallback(cb) }
            return null
        }
        // Keep the listen callback for the session: it reports when that network goes away.
        log.i("wireless: already connected to the car's Wi-Fi, using that network")
        network = n
        callback = cb
        return joined(lp)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun heard(c: WifiCredentials, caps: NetworkCapabilities) {
        val dbm = caps.signalStrength
        if (isSignal(dbm)) onSignal?.invoke(c.ssid, c.bssid, dbm)
    }

    /** Whether the phone is on any Wi-Fi; true when that can't be told. */
    @Suppress("DEPRECATION") // allNetworks: what replaces it is the callback this saves waiting for
    private fun onWifi(): Boolean = runCatching {
        connectivity.allNetworks.any { connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
    }.getOrDefault(true)

    private fun onExistingLost(n: Network, found: CompletableFuture<Network>) {
        if (n != network || !found.isDone) return
        log.w("wireless: lost the head unit's network")
        loss.happened()
    }

    private fun joined(lp: LinkProperties): JoinResult.Joined {
        holdRadio()
        val gateway = lp.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway
            ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) lp.dhcpServerAddress else null
        return JoinResult.Joined(localAddress = ipv4(lp)?.hostAddress, gateway = gateway?.hostAddress)
    }

    private fun ipv4(lp: LinkProperties) = lp.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address }

    /** No BSSID wanted matches anything; otherwise the phone must know the current one and it must be equal. */
    private fun bssidMatches(actual: String?, wanted: String?) =
        wanted == null || actual.equals(wanted, ignoreCase = true)

    private fun unquote(s: String?) = s?.removeSurrounding("\"")

    private companion object {
        const val EXISTING_LOOKUP_MS = 700L
        const val VISIBLE_WAIT_MS = 10_000L
        const val VISIBLE_POLL_MS = 300L
        const val SCAN_EVERY_MS = 3_500L
    }
}

/** Something that may be lost before anybody can be told: who asks to be told after that hears at once. */
internal class Loss {
    private var lost = false
    private var tell: (() -> Unit)? = null

    /** [action] is run when it is lost, at once if it is already. */
    fun then(action: () -> Unit) {
        val now = synchronized(this) { tell = action; lost }
        if (now) action()
    }

    fun happened() {
        val action = synchronized(this) { lost = true; tell }
        action?.invoke()
    }
}

/**
 * Why a Wi-Fi scan can't show the head unit's network, or null when it can. Android gives an app
 * scan results only with the precise location permission and with Location switched on; without
 * either, [HeadUnitNetwork]'s wait for the network would see nothing and only use up the few
 * seconds the head unit waits for the phone.
 */
internal fun scanUnusable(fineLocation: Boolean, locationOn: Boolean): String? = when {
    !fineLocation -> "no precise location permission"
    !locationOn -> "Location is off"
    else -> null
}
