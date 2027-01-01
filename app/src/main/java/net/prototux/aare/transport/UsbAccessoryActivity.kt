package net.prototux.aare.transport

import android.app.Activity
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.core.content.IntentCompat
import net.prototux.aare.DiagLog
import net.prototux.aare.service.ProjectionService

/**
 * Receives USB_ACCESSORY_ATTACHED when a head unit switches the phone to accessory mode, hands
 * the accessory to the projection service and goes away. (An activity, because Android only
 * delivers accessory attachment, with permission granted, to activities.)
 */
class UsbAccessoryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        forward(intent)
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        forward(intent)
        finish()
    }

    private fun forward(intent: Intent?) {
        // Any app can start this activity, with an extra of a class AARE doesn't have: reading it throws.
        val accessory = runCatching {
            intent?.let { IntentCompat.getParcelableExtra(it, UsbManager.EXTRA_ACCESSORY, android.hardware.usb.UsbAccessory::class.java) }
        }.getOrNull()
        if (accessory != null) {
            ProjectionService.startUsb(this, accessory)
            return
        }
        // Started without saying which accessory: Android still lists the one that is plugged in.
        val attached = ProjectionService.attachedHeadUnit(this)
        DiagLog.add("USB: attached without naming the accessory; Android lists ${if (attached != null) "a head unit" else "no head unit"}")
        // As when the app is opened: a running session keeps its link.
        if (attached != null && !ProjectionService.state.value.connected) ProjectionService.startUsb(this, attached)
    }
}
