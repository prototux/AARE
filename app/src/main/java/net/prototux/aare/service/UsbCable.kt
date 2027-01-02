package net.prototux.aare.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.BatteryManager
import android.os.SystemClock
import androidx.core.content.ContextCompat

/**
 * What the phone can tell of the USB cable. Hears Android take the head unit's accessory away: the cable is out, or the
 * head unit restarts its USB. And logs, around a lost link, what tells these apart: a pulled cable takes the power with
 * it, a head unit that cuts the link usually doesn't (#182).
 */
internal class UsbCable(shared: ServiceShared, private val onUnplugged: () -> Unit) : ServicePart(shared) {
    private var receiver: BroadcastReceiver? = null
    /** When the last link was lost (elapsedRealtime), until Android says "unplugged" for it. */
    private var lostAt: Long? = null

    fun watch() {
        if (receiver != null) return
        val detached = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (destroyed) return
                log(unpluggedLine(lostAt?.let { SystemClock.elapsedRealtime() - it }))
                lostAt = null
                onUnplugged()
            }
        }
        // A protected system broadcast: delivered whatever the export flag.
        runCatching {
            ContextCompat.registerReceiver(context, detached, IntentFilter(UsbManager.ACTION_USB_ACCESSORY_DETACHED), ContextCompat.RECEIVER_NOT_EXPORTED)
        }.onFailure { log("USB: can't tell when the cable is unplugged: ${it.message}"); return }
        receiver = detached
    }

    /** A read or a write on the link failed. The power is looked at twice: Android may notice a moment later that it is gone. */
    fun linkLost() {
        lostAt = SystemClock.elapsedRealtime()
        log("USB: link lost, power: ${powerSource(plugged())}")
        main.postDelayed({ if (!destroyed) log("USB: $SECOND_LOOK_MS ms after the lost link, power: ${powerSource(plugged())}") }, SECOND_LOOK_MS)
    }

    /** Where the phone gets its power from: [BatteryManager.EXTRA_PLUGGED], or null when Android doesn't say. */
    private fun plugged(): Int? = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
    }.getOrNull()?.takeIf { it >= 0 }

    fun close() {
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
    }

    private companion object {
        const val SECOND_LOOK_MS = 1_000L
    }
}

/** What the log says of [BatteryManager.EXTRA_PLUGGED]. A head unit's USB can count as either of the first two; a charging pad says nothing of the cable. */
internal fun powerSource(plugged: Int?): String = when (plugged) {
    null -> "unknown"
    0 -> "none"
    BatteryManager.BATTERY_PLUGGED_USB -> "USB"
    BatteryManager.BATTERY_PLUGGED_AC -> "charger"
    BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless charger"
    else -> "other ($plugged)"
}

/** What the log says when Android takes the accessory away, [sinceLostMs] after the last lost link. Android takes up to 3 s for it: much later, it is about another link. */
internal fun unpluggedLine(sinceLostMs: Long?): String =
    "USB: unplugged" + if (sinceLostMs != null && sinceLostMs <= 10_000) ", $sinceLostMs ms after the lost link" else ""
