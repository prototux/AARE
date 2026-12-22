package net.prototux.aare.transport

import android.app.Activity
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.core.content.IntentCompat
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
        }.getOrNull() ?: return
        ProjectionService.startUsb(this, accessory)
    }
}
