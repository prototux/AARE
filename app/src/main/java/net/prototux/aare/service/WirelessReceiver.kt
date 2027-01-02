package net.prototux.aare.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.ParcelUuid
import androidx.core.content.IntentCompat
import net.prototux.aare.DiagAapLog
import net.prototux.aare.DiagLog
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.Settings
import net.prototux.aare.car.CarProtocols
import net.prototux.aare.car.QuirkChoice
import net.prototux.aare.transport.wireless.WirelessAutoStarter
import net.prototux.aare.transport.wireless.WirelessConnector

/**
 * A paired head unit offering wireless Android Auto just connected over Bluetooth (or its
 * services were refreshed): start the projection service, which runs the Wi-Fi bootstrap.
 *
 * Both `ACL_CONNECTED` and `ACTION_UUID` are delivered to this manifest receiver, so SDP
 * refreshes triggered on `ACL_CONNECTED` are answered by a later `ACTION_UUID` broadcast
 * without registering a duplicate dynamic receiver. Non-AA devices next to one that offers it (like
 * a car's native HFP/A2DP Bluetooth) are throttled via [WirelessAutoStarter.querySdpIfNeeded] so their
 * connection doesn't collide with a wireless dongle's bootstrap.
 *
 * Its hands-free or music coming up starts it too, while the car arrives ([CarArrival]): by then a car
 * that wasn't ready at first may be.
 */
class WirelessReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        // These actions are the system's alone, but this receiver is exported: another app can
        // still send it an intent with some other action, or none, and extras AARE can't read.
        val profile = CarProfile.connected(intent.action, intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1))
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED && intent.action != BluetoothDevice.ACTION_UUID && profile == null) return
        if (!Settings(context).link.wireless) return
        val device = runCatching {
            IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        }.getOrNull() ?: return
        if (profile != null) { onProfile(context, device, profile); return }
        val label = WirelessAutoStarter.deviceLabel(device)
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                val cached = runCatching { device.uuids }.getOrNull()
                val uuidsText = WirelessAutoStarter.formatUuids(cached)
                if (!bonded(device)) {
                    DiagLog.add("wireless: ACL_CONNECTED $label bonded=false uuids=$uuidsText sdp=no -> ignored")
                    return
                }
                val headUnit = WirelessAutoStarter.headUnitIn(context, intent)
                if (headUnit != null) {
                    CarArrival(context).begins(headUnit.address)
                    DiagLog.add("wireless: ACL_CONNECTED $label uuids=$uuidsText sdp=no -> offers Android Auto wireless, connecting")
                    ProjectionService.startWireless(context, headUnit.address)
                } else if (!WirelessAutoStarter.querySdpIfNeeded(context, device, DiagAapLog, "ACL_CONNECTED", connected = true)) {
                    DiagLog.add("wireless: ACL_CONNECTED $label uuids=$uuidsText sdp=skipped (non-AA cached <24h)")
                }
            }
            BluetoothDevice.ACTION_UUID -> {
                val extra = IntentCompat.getParcelableArrayExtra(intent, BluetoothDevice.EXTRA_UUID, ParcelUuid::class.java)
                    ?.filterIsInstance<ParcelUuid>()?.toTypedArray()
                val uuidsText = WirelessAutoStarter.formatUuids(extra ?: runCatching { device.uuids }.getOrNull())
                val pending = WirelessAutoStarter.isSdpPending(context, device.address)
                WirelessAutoStarter.clearSdpPending(context, device.address)
                val connected = WirelessConnector.isConnected(device)
                val headUnit = WirelessAutoStarter.headUnitIn(context, intent)
                if (headUnit != null && (connected || pending)) {
                    DiagLog.add("wireless: ACTION_UUID $label acl=$connected pendingSdp=$pending uuids=$uuidsText -> offers Android Auto wireless, connecting")
                    ProjectionService.startWireless(context, headUnit.address)
                } else if (pending || connected) {
                    DiagLog.add("wireless: ACTION_UUID $label acl=$connected pendingSdp=$pending uuids=$uuidsText -> does not offer Android Auto wireless")
                }
            }
        }
    }

    private fun onProfile(context: Context, device: BluetoothDevice, profile: CarProfile) {
        if (!CarArrival(context).isOf(device.address) || !bonded(device) || !CarProtocols(context).isCar(device)) return
        // Said so once, when its Bluetooth link came up.
        if (KnownHeadUnits(context).quirks(device.address).wireless == QuirkChoice.OFF) return
        DiagLog.add("wireless: ${profile.label} of ${WirelessAutoStarter.deviceLabel(device)} connected -> connecting, unless it already is")
        ProjectionService.startWireless(context, device.address)
    }

    @SuppressLint("MissingPermission")
    private fun bonded(device: BluetoothDevice) = runCatching { device.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false)
}
