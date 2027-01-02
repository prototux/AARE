package net.prototux.aare.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat

/** Hears Android take the head unit's accessory away: the cable is out, or the head unit restarts its USB. */
internal class UsbCable(shared: ServiceShared, private val onUnplugged: () -> Unit) : ServicePart(shared) {
    private var receiver: BroadcastReceiver? = null

    fun watch() {
        if (receiver != null) return
        val detached = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { if (!destroyed) onUnplugged() }
        }
        // A protected system broadcast: delivered whatever the export flag.
        runCatching {
            ContextCompat.registerReceiver(context, detached, IntentFilter(UsbManager.ACTION_USB_ACCESSORY_DETACHED), ContextCompat.RECEIVER_NOT_EXPORTED)
        }.onFailure { log("USB: can't tell when the cable is unplugged: ${it.message}"); return }
        receiver = detached
    }

    fun close() {
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
    }
}
