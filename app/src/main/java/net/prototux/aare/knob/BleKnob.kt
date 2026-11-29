package net.prototux.aare.knob

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import net.prototux.aare.DiagLog

/**
 * A Bluetooth LE knob (docs/ble-knob.md), for head units with no knob of their own: AARE connects
 * to the one paired in the settings, by its address, and hands its events to [onEvent] (on a
 * Binder thread). It connects with autoConnect, so the knob may be switched on before or after
 * the session starts, and connects again after it goes away, until [stop].
 */
@SuppressLint("MissingPermission") // checked in start()
internal class BleKnob(context: Context, private val address: String, private val onEvent: (KnobEvent) -> Unit) {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var stopped = false

    fun start() {
        if (!permitted(context)) {
            DiagLog.add("knob: no Bluetooth permission, not connecting")
            return
        }
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        DiagLog.add("knob: waiting for ${device.address}")
        gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            device.connectGatt(context, true, callback, BluetoothDevice.TRANSPORT_LE)
        } else {
            device.connectGatt(context, true, callback)
        }
    }

    fun stop() {
        stopped = true
        main.removeCallbacksAndMessages(null)
        gatt?.let { g -> runCatching { g.disconnect() }; runCatching { g.close() } }
        gatt = null
        status.value = false
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, gattStatus: Int, newState: Int) {
            if (stopped) return
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    DiagLog.add("knob: connected")
                    // Short connection interval: a turn shows on the screen at once.
                    g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                    g.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (status.value) DiagLog.add("knob: disconnected (status $gattStatus)")
                    status.value = false
                    // autoConnect waits for it again only after a connect() on the same client.
                    main.postDelayed({ if (!stopped) runCatching { gatt?.connect() } }, RECONNECT_DELAY_MS)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, gattStatus: Int) {
            val events = g.getService(KnobProtocol.SERVICE)?.getCharacteristic(KnobProtocol.EVENTS)
            if (gattStatus != BluetoothGatt.GATT_SUCCESS || events == null) {
                DiagLog.add("knob: ${g.device.address} has no knob service (status $gattStatus)")
                return
            }
            g.setCharacteristicNotification(events, true)
            val cccd = events.getDescriptor(KnobProtocol.CCCD) ?: return
            val enable = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, enable)
            } else {
                @Suppress("DEPRECATION")
                cccd.value = enable
                @Suppress("DEPRECATION")
                g.writeDescriptor(cccd)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, gattStatus: Int) {
            if (d.uuid != KnobProtocol.CCCD) return
            val ok = gattStatus == BluetoothGatt.GATT_SUCCESS
            status.value = ok
            DiagLog.add(if (ok) "knob: ready" else "knob: couldn't turn its notifications on (status $gattStatus)")
        }

        // Android 13+ calls this one only; earlier versions call the deprecated one below.
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            if (c.uuid == KnobProtocol.EVENTS) KnobProtocol.parse(value)?.let(onEvent)
        }

        @Deprecated("Android 12 and earlier")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && c.uuid == KnobProtocol.EVENTS) {
                KnobProtocol.parse(c.value)?.let(onEvent)
            }
        }
    }

    companion object {
        private const val RECONNECT_DELAY_MS = 2_000L
        private val status = MutableStateFlow(false)
        /** Whether a knob is connected and sending, for the settings page. */
        val connected: StateFlow<Boolean> = status

        /** Connecting needs BLUETOOTH_CONNECT from Android 12; before, the install-time BLUETOOTH. */
        fun permitted(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }
}
