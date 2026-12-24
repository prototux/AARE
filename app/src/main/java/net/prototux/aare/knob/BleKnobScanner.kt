package net.prototux.aare.knob

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid

/**
 * Looks for knobs (devices advertising [KnobProtocol.SERVICE]) for [durationMs], for the settings
 * page to pick one. [onFound] gets each one once, address and name, on the main thread; [onDone]
 * when the scan ends, with false if it couldn't start.
 */
@SuppressLint("MissingPermission") // permissions() are requested by the settings page first
internal class BleKnobScanner(
    context: Context,
    private val onFound: (address: String, name: String?) -> Unit,
    private val onDone: (started: Boolean) -> Unit,
) {
    private val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
    private val main = Handler(Looper.getMainLooper())
    private val seen = HashSet<String>()

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val address = result.device.address
            val name = result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull()
            main.post { if (seen.add(address)) onFound(address, name) }
        }
        override fun onScanFailed(errorCode: Int) {
            main.post { stop(started = false) }
        }
    }

    fun start(durationMs: Long = 10_000L) {
        val s = scanner ?: return onDone(false)
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(KnobProtocol.SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        if (runCatching { s.startScan(listOf(filter), settings, callback) }.isFailure) return onDone(false)
        main.postDelayed({ stop() }, durationMs)
    }

    fun stop(started: Boolean = true) {
        main.removeCallbacksAndMessages(null)
        runCatching { scanner?.stopScan(callback) }
        onDone(started)
    }

    companion object {
        /** What scanning needs: BLUETOOTH_SCAN and CONNECT from Android 12, the location before. */
        fun permissions(): Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        fun permitted(context: Context) = permissions().all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }
}
