package net.prototux.aare.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Re-arms wireless listening after a reboot, if the user enabled it. Also runs after an update:
 * some phones (EMUI) take a replaced app out of their background-start list, and this at least
 * brings the service back up so the next Bluetooth trigger is heard.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED ->
                ProjectionService.startIdleIfEnabled(context)
        }
    }
}
