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
 * Binder thread, or the caller's for [stop]). It connects with autoConnect, so the knob may be
 * switched on before or after the session starts, and connects again after it goes away, until
 * [stop].
 *
 * Events only from a bonded knob ([BleKnobPairing]), and only over an encrypted link: Android
 * doesn't encrypt a link to a bonded device by itself, only when the device asks for it (the knob
 * does as it connects, and its characteristic needs it), so a device that copies the knob's
 * address gets a connection, just not an encrypted one. Its events are dropped until the link is
 * encrypted ([linkEncrypted]), which needs the key from pairing.
 */
@SuppressLint("MissingPermission") // checked in start()
internal class BleKnob(context: Context, private val address: String, private val onEvent: (KnobEvent) -> Unit) {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var stopped = false
    /** Counts connections, so a discovery retry from an earlier one doesn't run on the next. */
    @Volatile private var link = 0
    @Volatile private var discoveryTries = 0
    private val held = HeldKeys()
    /** This connection is encrypted and the knob bonded, checked at its first event; per connection. */
    @Volatile private var trusted = false
    @Volatile private var droppedUntrusted = false

    fun start() {
        if (!permitted(context)) {
            DiagLog.add("knob: no Bluetooth permission, not connecting")
            return
        }
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        // Its events are dropped until it is (deliver): connecting anyway lets a knob paired again
        // while projecting work at once.
        if (device.bondState != BluetoothDevice.BOND_BONDED) {
            DiagLog.add("knob: ${device.address} isn't paired: pair it in the settings")
        }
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
        release()
    }

    private fun deliver(g: BluetoothGatt, e: KnobEvent) {
        if (!trusted) {
            trusted = g.device.bondState == BluetoothDevice.BOND_BONDED && linkEncrypted(g.device) == true
            if (trusted) status.value = true
            if (!trusted) {
                if (!droppedUntrusted) DiagLog.add("knob: the link isn't encrypted with a paired knob, dropping its events")
                droppedUntrusted = true
                return
            }
        }
        synchronized(held) { held.track(e) }
        onEvent(e)
    }

    /** Key-ups for the keys still down: a knob that goes away never sends them. */
    private fun release() {
        synchronized(held) { held.releaseAll() }.forEach(onEvent)
    }

    private fun discover(g: BluetoothGatt) {
        if (!g.discoverServices()) retryDiscovery(g)
    }

    /** Discovery failed: again in a moment, and after a few tries a new connection, by autoConnect. */
    private fun retryDiscovery(g: BluetoothGatt) {
        if (++discoveryTries > DISCOVERY_TRIES) {
            DiagLog.add("knob: couldn't read its services, connecting again")
            runCatching { g.disconnect() }
            return
        }
        val l = link
        main.postDelayed({ if (!stopped && link == l) discover(g) }, DISCOVERY_RETRY_MS)
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, gattStatus: Int, newState: Int) {
            if (stopped) return
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    DiagLog.add("knob: connected")
                    link++
                    discoveryTries = 0
                    trusted = false
                    droppedUntrusted = false
                    // Short connection interval: a turn shows on the screen at once.
                    g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                    discover(g)
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (status.value) DiagLog.add("knob: disconnected (status $gattStatus)")
                    link++
                    status.value = false
                    release()
                    // autoConnect waits for it again only after a connect() on the same client.
                    main.postDelayed({ if (!stopped) runCatching { gatt?.connect() } }, RECONNECT_DELAY_MS)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, gattStatus: Int) {
            if (gattStatus != BluetoothGatt.GATT_SUCCESS) {
                DiagLog.add("knob: service discovery failed (status $gattStatus), trying again")
                retryDiscovery(g)
                return
            }
            val events = g.getService(KnobProtocol.SERVICE)?.getCharacteristic(KnobProtocol.EVENTS)
            if (events == null) {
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
            // "Connected" in the settings only for a knob whose events go through (deliver).
            val usable = ok && g.device.bondState == BluetoothDevice.BOND_BONDED && linkEncrypted(g.device) == true
            status.value = usable
            // Ready, but not yet usable: the link may still get encrypted (the knob asks), and
            // deliver() says it if its events are dropped.
            DiagLog.add(when {
                !ok -> "knob: couldn't turn its notifications on (status $gattStatus)"
                usable -> "knob: ready"
                else -> "knob: ready, but its link isn't encrypted with a paired knob yet: its events are dropped until it is"
            })
        }

        // Android 13+ calls this one only; earlier versions call the deprecated one below.
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            if (c.uuid == KnobProtocol.EVENTS) KnobProtocol.parse(value)?.let { deliver(g, it) }
        }

        @Deprecated("Android 12 and earlier")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && c.uuid == KnobProtocol.EVENTS) {
                KnobProtocol.parse(c.value)?.let { deliver(g, it) }
            }
        }
    }

    companion object {
        private const val RECONNECT_DELAY_MS = 2_000L
        private const val DISCOVERY_TRIES = 3
        private const val DISCOVERY_RETRY_MS = 1_000L
        private val status = MutableStateFlow(false)
        /** Whether a knob is connected and sending, for the settings page. */
        val connected: StateFlow<Boolean> = status

        /** Connecting needs BLUETOOTH_CONNECT from Android 12; before, the install-time BLUETOOTH. */
        fun permitted(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        /**
         * Whether the LE link to [device] is encrypted, or null if that can't be told. From Android
         * 16 QPR1 (API 36.1) it's the public `getEncryptionStatus`; before, `isEncrypted()`, a
         * system API that apps can only call by reflection. Null counts as not encrypted, so a
         * phone that blocks the call drops the knob's events rather than take them from anyone at
         * its address. A failure is logged once per run.
         */
        fun linkEncrypted(device: BluetoothDevice): Boolean? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1)
                encryptionStatus(device)
            else BluetoothDevice::class.java.getMethod("isEncrypted").invoke(device) as Boolean
        }.onFailure { if (!encryptionCheckFailed) { encryptionCheckFailed = true; DiagLog.add("knob: can't tell whether the link is encrypted, so its events are dropped ($it)") } }.getOrNull()

        @Volatile private var encryptionCheckFailed = false

        @SuppressLint("NewApi") // API 36.1, which linkEncrypted checks: a minor version @RequiresApi can't say
        private fun encryptionStatus(device: BluetoothDevice): Boolean? =
            device.getEncryptionStatus(BluetoothDevice.TRANSPORT_LE)?.let { it.algorithm != BluetoothDevice.ENCRYPTION_ALGORITHM_NONE }

        /** Whether the knob at [address] is bonded, as AARE needs; false without the permission to tell. */
        fun bonded(context: Context, address: String): Boolean = permitted(context) && runCatching {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(address)?.bondState ==
                BluetoothDevice.BOND_BONDED
        }.getOrDefault(false)
    }
}
