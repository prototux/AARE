package net.prototux.aare.knob

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat

/**
 * Pairs (bonds) with the knob at [address] when it's picked in the settings: Android asks the
 * user once and keeps the key, which later connections are encrypted with, as [BleKnob] needs.
 * [onDone] gets true once it's bonded, false if pairing failed or was refused, on the main thread;
 * not at all after [cancel].
 */
@SuppressLint("MissingPermission") // the settings page holds BLUETOOTH_CONNECT before it scans
internal class BleKnobPairing(context: Context, private val address: String, private val onDone: (Boolean) -> Unit) {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var registered = false
    private var cancelled = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val device = IntentCompat.getParcelableExtra(i, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            if (device?.address != address) return
            when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)) {
                BluetoothDevice.BOND_BONDED -> finish(true)
                BluetoothDevice.BOND_NONE -> finish(false)
            }
        }
    }

    fun start() {
        val device = runCatching {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(address)
        }.getOrNull() ?: return later(false)
        if (device.bondState == BluetoothDevice.BOND_BONDED) return later(true)
        // A protected system broadcast: only the Bluetooth stack can send it.
        ContextCompat.registerReceiver(context, receiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED)
        registered = true
        if (device.bondState == BluetoothDevice.BOND_BONDING) return // already under way: wait for it
        if (!runCatching { device.createBond() }.getOrDefault(false)) {
            runCatching { context.unregisterReceiver(receiver) }
            registered = false
            later(false)
        }
    }

    fun cancel() {
        cancelled = true
        if (registered) runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }

    private fun finish(bonded: Boolean) {
        if (!registered) return
        cancel()
        onDone(bonded)
    }

    /** A result known in [start]: posted, so the caller has the instance before [onDone] runs. */
    private fun later(bonded: Boolean) {
        main.post { if (!cancelled) onDone(bonded) }
    }
}
