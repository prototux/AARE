package net.prototux.aare.service

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat

/**
 * Watches the Bluetooth link of one head unit, from a session's start until it is no longer
 * reconnected: an ignition off ends the reconnecting at once instead of after its budget.
 */
internal class CarBluetoothWatch(
    shared: ServiceShared,
    /** It disconnected; called with the head unit's address. */
    private val onDown: (String) -> Unit,
) : ServicePart(shared) {
    private var receiver: BroadcastReceiver? = null

    /** The head unit watched; null when none is. */
    var address: String? = null
        private set
    /** When its Bluetooth last disconnected (elapsedRealtime), null if it didn't. */
    var downAt: Long? = null
        private set

    fun start(address: String) {
        stop()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                if (destroyed || device?.address?.equals(address, ignoreCase = true) != true) return
                downAt = SystemClock.elapsedRealtime()
                onDown(address)
            }
        }
        // Sent by the Bluetooth stack, which is not our uid: exported.
        runCatching {
            ContextCompat.registerReceiver(context, receiver, IntentFilter(BluetoothDevice.ACTION_ACL_DISCONNECTED), ContextCompat.RECEIVER_EXPORTED)
        }.onFailure { log("wireless: can't watch the car's Bluetooth: ${it.message}"); return }
        this.receiver = receiver
        this.address = address
        downAt = null
    }

    fun stop() {
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
        address = null
        downAt = null
    }
}
