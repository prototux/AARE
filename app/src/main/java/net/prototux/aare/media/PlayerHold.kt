package net.prototux.aare.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import android.service.media.MediaBrowserService
import net.prototux.aare.DiagLog

/**
 * Keeps AARE connected to the app whose music or video the car controls, for as long as it is that
 * app. Android 17 mutes an app that plays from the background, whatever its player says: one
 * started from the car with the phone in a pocket fell silent 5 s after AARE's short connection to
 * it ended (AudioHardening in the phone's log). An app that AARE, which runs for the car, is
 * connected to may be heard, as it is with Android Auto.
 *
 * The connection is to the app's media service, only to be there: it asks for nothing, so an app
 * that shows its library to known car apps alone (YouTube Music) allows it too. Main thread.
 */
internal class PlayerHold(
    private val context: Context,
    private val log: (String) -> Unit = DiagLog::add,
) {
    private var held: String? = null
    private var connection: ServiceConnection? = null

    /** The app to stay connected to; null for none. The same one again changes nothing. */
    fun hold(packageName: String?) {
        if (packageName == held) return
        release()
        held = packageName ?: return
        if (packageName == context.packageName) return
        val service = serviceOf(packageName)
        if (service == null) {
            log("music: $packageName has no media service to stay connected to: Android may mute it while it is in the background")
            return
        }
        val new = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) = Unit
            override fun onServiceDisconnected(name: ComponentName?) = Unit
            // An update of the app, or its service gone for good: Android never connects this one again.
            override fun onBindingDied(name: ComponentName?) {
                if (connection !== this) return
                release()
                hold(packageName)
            }
        }
        val bound = runCatching { context.bindService(service, new, FLAGS) }
            .onFailure { log("music: can't stay connected to $packageName: ${it.message}") }.getOrDefault(false)
        connection = new
        log(if (bound) "music: connected to $packageName, so that Android lets it be heard from the background"
            else "music: $packageName refused the connection: Android may mute it while it is in the background")
    }

    fun release() {
        // Also after a refused one, as bindService asks for.
        connection?.let { runCatching { context.unbindService(it) } }
        connection = null
        held = null
    }

    private fun serviceOf(packageName: String): Intent? = ACTIONS.firstNotNullOfOrNull { action ->
        runCatching { context.packageManager.queryIntentServices(Intent(action).setPackage(packageName), 0) }.getOrNull().orEmpty()
            .mapNotNull { it.serviceInfo }.firstOrNull { it.exported && it.permission == null }
            ?.let { Intent(action).setComponent(ComponentName(it.packageName, it.name)) }
    }

    private companion object {
        val ACTIONS = listOf(
            MediaBrowserService.SERVICE_INTERFACE,
            "androidx.media3.session.MediaLibraryService",
            "androidx.media3.session.MediaSessionService",
        )

        /** With what AARE may do while the phone is locked, sound included. */
        val FLAGS = Context.BIND_AUTO_CREATE or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Context.BIND_INCLUDE_CAPABILITIES else 0
    }
}
