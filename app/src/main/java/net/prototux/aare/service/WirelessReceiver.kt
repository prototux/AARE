package net.prototux.aare.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import net.prototux.aare.DiagAapLog
import net.prototux.aare.DiagLog
import net.prototux.aare.Settings
import net.prototux.aare.transport.wireless.WirelessAutoStarter
import net.prototux.aare.transport.wireless.WirelessConnector

/**
 * A paired head unit offering wireless Android Auto just connected over Bluetooth (or its
 * services were refreshed): start the projection service, which runs the Wi-Fi bootstrap.
 *
 * Android caches a device's services from pairing time, and many cars only offer Android Auto
 * wireless later. So when a paired device connects without it, its services are queried again
 * (as Android Auto does) and the answer is awaited here.
 *
 * With the global "open automatically" option (on by default) no car rule is needed: the paired
 * Android Auto adapter is found by its service, whatever radio it came with. Car rules are only
 * consulted when that option is off.
 */
class WirelessReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val settings = Settings(context)
        if (!settings.wireless) return
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        // Diagnosing a locked phone: note every Bluetooth connection made with the screen off. If a
        // drive leaves nothing here, the broadcast never reached AARE (the phone blocked the
        // background start), which is a different problem from the connection itself failing.
        if (device != null && intent.action == BluetoothDevice.ACTION_ACL_CONNECTED && screenOff(context)) {
            DiagLog.add("wireless: ${nameOf(device)} connected with the screen off")
        }
        // Global auto-open: no car rule is needed. Any paired device that publishes the Android
        // Auto wireless service starts AARE by itself. Car rules are only used when the global
        // option is off, for someone who deliberately wants per-car control.
        if (device != null && !settings.autoOpenAnyBluetooth) {
            val car = settings.carConnectionFor(device.address)
            if (car != null) {
                when (intent.action) {
                    BluetoothDevice.ACTION_ACL_CONNECTED -> {
                        DiagLog.add("wireless: ${nameOf(device)} (${car.name}) connected, opening ${car.address}")
                        ProjectionService.startWireless(context, car.address)
                        return
                    }
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                        // Only the radio means the car left. The Android Auto adapter hangs up by
                        // itself once it has handed over to Wi-Fi (some drop and come back while we
                        // are still joining), so its drop must not end the session being set up.
                        if (car.separateTrigger && car.trigger.equals(device.address, ignoreCase = true)) {
                            DiagLog.add("wireless: ${nameOf(device)} (${car.name}) disconnected")
                            ProjectionService.wirelessLost(context, device.address)
                        }
                        return
                    }
                }
            }
        }
        WirelessAutoStarter.headUnitIn(intent)?.let { start(context, it); return }
        if (device != null && intent.action == BluetoothDevice.ACTION_ACL_CONNECTED && bonded(device)) refreshServices(context, device)
    }

    private fun start(context: Context, device: BluetoothDevice) {
        DiagLog.add("wireless: ${nameOf(device)} offers Android Auto wireless, connecting")
        ProjectionService.startWireless(context, device.address)
    }

    @SuppressLint("MissingPermission") // the broadcast itself needs BLUETOOTH_CONNECT
    private fun refreshServices(context: Context, device: BluetoothDevice) {
        val app = context.applicationContext
        val pending = goAsync()
        val main = Handler(Looper.getMainLooper())
        var done = false
        lateinit var answer: BroadcastReceiver
        fun finish(found: BluetoothDevice?) {
            if (done) return
            done = true
            main.removeCallbacksAndMessages(null)
            runCatching { app.unregisterReceiver(answer) }
            if (found != null) {
                start(app, found)
            } else if (Settings(app).autoOpenAnyBluetooth) {
                // Never dial a plain radio, watch or headphones: only devices advertising Android
                // Auto are head units. Ask every paired device for its services; the ACTION_UUID
                // answer comes back to this receiver and starts the one that is a head unit.
                DiagLog.add("wireless: ${nameOf(device)} connected, looking for an Android Auto head unit among paired devices")
                runCatching {
                    val connector = WirelessConnector(app, DiagAapLog)
                    val headUnits = connector.findHeadUnits(refresh = true)
                    headUnits.firstOrNull()?.let { start(app, it) }
                }
            } else {
                DiagLog.add("wireless: ${nameOf(device)} connected over Bluetooth but doesn't offer Android Auto wireless")
            }
            pending.finish()
        }
        answer = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val d = IntentCompat.getParcelableExtra(i, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                if (d?.address == device.address) finish(WirelessAutoStarter.headUnitIn(i))
            }
        }
        // Sent by the Bluetooth stack, which is not our uid: exported.
        ContextCompat.registerReceiver(app, answer, IntentFilter(BluetoothDevice.ACTION_UUID), ContextCompat.RECEIVER_EXPORTED)
        main.postDelayed({ finish(null) }, SDP_TIMEOUT_MS)
        if (!runCatching { device.fetchUuidsWithSdp() }.getOrDefault(false)) finish(null)
    }

    @SuppressLint("MissingPermission")
    private fun bonded(device: BluetoothDevice) = runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false)

    private fun screenOff(context: Context): Boolean =
        runCatching { !context.getSystemService(PowerManager::class.java).isInteractive }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    private fun nameOf(device: BluetoothDevice) = runCatching { device.name }.getOrNull() ?: device.address

    private companion object {
        /** A receiver may run for about 10 s; SDP answers in a few. */
        const val SDP_TIMEOUT_MS = 8_000L
    }
}
