package net.prototux.aare.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.update
import net.prototux.aare.R
import net.prototux.aare.link.PhoneRefused

/**
 * Says to unplug the cable and plug it in again after a car on USB refused the phone's certificate: most of these cars
 * don't answer on that connection any more, whatever is offered next (#432, #626). Shown while the retries go on, until
 * the cable is out, a car connects ([CurrentSession] clears it then) or the user disconnects.
 */
internal class ReplugNotice(shared: ServiceShared) : ServicePart(shared) {
    private var cable: BroadcastReceiver? = null

    /** [text]: what to do, one of [replugAdvice]'s. */
    fun show(text: String) {
        state.update { it.copy(replug = text) }
        watchCable()
        notifications.showOngoing(state.value.status)
    }

    fun clear() {
        if (state.value.replug == null) return
        state.update { it.copy(replug = null) }
        notifications.showOngoing(state.value.status)
    }

    private fun watchCable() {
        if (cable != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { if (!destroyed) clear() }
        }
        // A protected system broadcast: delivered whatever the export flag.
        runCatching {
            ContextCompat.registerReceiver(context, receiver, IntentFilter(UsbManager.ACTION_USB_ACCESSORY_DETACHED), ContextCompat.RECEIVER_NOT_EXPORTED)
        }.onFailure { log("USB: can't tell when the cable is unplugged: ${it.message}"); return }
        cable = receiver
    }

    fun close() {
        cable?.let { runCatching { context.unregisterReceiver(it) } }
        cable = null
    }
}

/**
 * What to do with the cable after [refusal], or null for nothing: only for a car on USB that said no. One that only hung
 * up may just have lost its link. [sameNext]: there is no other certificate to offer, so one has to be downloaded first;
 * not when the car minds the dates, as its clock is the likelier problem.
 */
internal fun replugAdvice(kind: LinkKind?, refusal: PhoneRefused, sameNext: Boolean): Int? = when {
    kind != LinkKind.USB || !refusal.explicit -> null
    sameNext && !refusal.notYetValid && !refusal.expired -> R.string.notif_replug_download
    else -> R.string.notif_replug
}
