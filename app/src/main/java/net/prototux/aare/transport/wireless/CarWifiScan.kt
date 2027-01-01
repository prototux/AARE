package net.prototux.aare.transport.wireless

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.SystemClock
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import net.prototux.aare.aap.AapLog

/**
 * Looks for a car's Wi-Fi in a scan, without connecting to it: AARE's own scan where Android lets it see the results, else
 * one by the shell through Shizuku. Started by the car's Bluetooth, AARE sees none without "Allow all the time" for the
 * location. One per wait; [close] ends the helper.
 */
@Suppress("DEPRECATION") // startScan: still the only way for an app
internal class CarWifiScan(context: Context, private val log: AapLog) : AutoCloseable {
    private val context = context.applicationContext
    private val wifi = context.getSystemService(WifiManager::class.java)
    @Volatile private var shell: ShellWifi.Scanner? = null
    private var shellTried = false

    suspend fun look(car: CarWifi): CarLook = withContext(Dispatchers.IO) {
        if (wifi?.isWifiEnabled != true) CarLook.Blind else own(car) ?: throughShell(car) ?: CarLook.Blind
    }

    override fun close() {
        shell?.close()
        shell = null
    }

    /** Null: no results for AARE, or no new ones. */
    @SuppressLint("MissingPermission") // asked for below, and an empty list without it
    private suspend fun own(car: CarWifi): CarLook? {
        val wm = wifi ?: return null
        val precise = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val locationOn = runCatching { LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java)) }.getOrDefault(true)
        if (scanUnusable(precise, locationOn) != null) return null
        val asked = SystemClock.elapsedRealtime()
        // Refused when AARE scanned often: then what others found a moment ago will do.
        val scanning = runCatching { wm.startScan() }.getOrDefault(false)
        val since = if (scanning) asked else asked - RECENT_MS
        while (true) {
            val results = runCatching { wm.scanResults }.getOrNull().orEmpty()
            if (results.isEmpty()) return null
            val fresh = results.filter { it.timestamp / 1_000 >= since }
            fresh.filter { if (car.bssid != null) it.BSSID.equals(car.bssid, ignoreCase = true) else it.SSID == car.ssid }
                .map { it.level }.filter(::isSignal).maxOrNull()?.let { return CarLook.Heard(it) }
            // The results come when the scan is done, those of all channels together.
            if (fresh.isNotEmpty()) return CarLook.Silent
            if (!scanning || SystemClock.elapsedRealtime() - asked >= SCAN_MAX_MS) return null
            delay(LOOK_MS)
        }
    }

    private fun throughShell(car: CarWifi): CarLook? {
        if (!shellTried) {
            shellTried = true
            shell = ShellWifi.scanner(context, log)
        }
        return shell?.look(car.ssid, car.bssid)
    }

    private companion object {
        const val RECENT_MS = 20_000L
        const val SCAN_MAX_MS = 8_000L
        const val LOOK_MS = 300L
    }
}
