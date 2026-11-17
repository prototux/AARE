package net.prototux.aare.transport

import android.app.Activity
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import androidx.core.content.IntentCompat
import net.prototux.aare.service.ProjectionService

/**
 * Receives USB_ACCESSORY_ATTACHED when a head unit switches the phone to accessory mode, hands
 * the accessory to the projection service and goes away. (An activity, because Android only
 * delivers accessory attachment, with permission granted, to activities.)
 *
 * It shows over the keyguard without turning the screen on, so a car can connect with the phone
 * locked in a pocket, as Android Auto does: the car screen is drawn on its own virtual display.
 */
class UsbAccessoryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(false)
        }
        forward(intent)
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        forward(intent)
        finish()
    }

    private fun forward(intent: Intent?) {
        val accessory = intent?.let { IntentCompat.getParcelableExtra(it, UsbManager.EXTRA_ACCESSORY, android.hardware.usb.UsbAccessory::class.java) } ?: return
        ProjectionService.startUsb(this, accessory)
    }
}
