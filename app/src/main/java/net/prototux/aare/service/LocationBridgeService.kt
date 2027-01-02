package net.prototux.aare.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Gives AARE's process the while-in-use location during a drive when AARE started by itself (#424).
 *
 * A foreground service started from the background (the car's Bluetooth or USB, the phone in a
 * pocket) gets no while-in-use location, and car apps bound with BIND_INCLUDE_CAPABILITIES inherit
 * AARE's capabilities: their map has no position until AARE is opened. A location foreground
 * service started by the shell or root does get it, for the whole process. So [ProjectionService]
 * has the launcher's helper start this one (AppLauncher.startLocationBridge) at a session's start.
 *
 * Exported for that start, behind INTERACT_ACROSS_USERS_FULL (only the system, the shell and root
 * hold it), and it reads nothing of its intent: a start can only give AARE, during a drive, the
 * capability it should have then. Without a session it stops at once, never with the location type.
 *
 * It shows [ProjectionService]'s own notification, same id and channel: Android keeps a notification
 * that another foreground service of the app still uses, so there is one AARE notification
 * whichever of the two stops first. A silent channel of its own would make it two: Android always
 * lists a foreground service's notification.
 */
class LocationBridgeService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watch: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Started with startForegroundService: startForeground before anything else, even to stop at
        // once (stopping first crashes the app). Nothing of [intent] is read.
        val drive = ProjectionService.state.value.connected
        val located = foreground(location = drive)
        if (!drive || !located) {
            Log.i(TAG, if (!drive) "no car session: stopping" else "no location type: stopping")
            stop()
            return START_NOT_STICKY
        }
        // Ends with the session: ProjectionService's state goes unconnected at its end and its destruction.
        if (watch == null) watch = scope.launch {
            ProjectionService.state.first { !it.connected }
            Log.i(TAG, "car session ended: stopping")
            stop()
        }
        return START_NOT_STICKY
    }

    /**
     * Goes foreground with ProjectionService's notification: the location type when [location],
     * else (or when Android refuses it) the connected-device one, which only keeps the start's
     * promise. Whether it runs with the location type.
     */
    private fun foreground(location: Boolean): Boolean {
        val notification = ServiceNotifications.current(this)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // No types before Android 10, nor this rule before 11: just keep the start's promise.
            runCatching { startForeground(ServiceNotifications.ONGOING_ID, notification) }.onFailure { Log.w(TAG, "startForeground", it) }
            return false
        }
        val types = listOfNotNull(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION.takeIf { location }, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        for (type in types) {
            val ok = runCatching { startForeground(ServiceNotifications.ONGOING_ID, notification, type) }
                .onFailure { Log.w(TAG, "startForeground($type)", it) }.isSuccess
            if (ok) return type == ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        }
        return false
    }

    private fun stop() {
        // Removes the shared notification only when ProjectionService no longer runs in the foreground with it.
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "AareLocationBridge"
    }
}

/** Whether ProjectionService starts the location bridge at a session's start, or why not. */
internal enum class BridgeStart(val why: String) {
    START("started"),
    OFF("off in the settings"),
    NO_ROUTE("needs Shizuku or root"),
    NO_PERMISSION("AARE has no location permission"),
}

/**
 * The bridge starts when the user wants it ([enabled]), Shizuku or root can start it ([privileged],
 * PrivilegedState.locationBridge) and AARE may read the location at all ([locationPermission]):
 * without it Android refuses the location type. Whether AARE already has the capability isn't
 * asked: a second start changes nothing.
 */
internal fun bridgeStart(enabled: Boolean, privileged: Boolean, locationPermission: Boolean): BridgeStart = when {
    !enabled -> BridgeStart.OFF
    !privileged -> BridgeStart.NO_ROUTE
    !locationPermission -> BridgeStart.NO_PERMISSION
    else -> BridgeStart.START
}
