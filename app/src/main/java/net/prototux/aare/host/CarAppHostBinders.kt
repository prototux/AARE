package net.prototux.aare.host

import android.content.Intent
import android.location.Location
import android.media.session.MediaSession
import android.os.IBinder
import android.support.v4.media.session.MediaSessionCompat
import androidx.car.app.IAppHost
import androidx.car.app.ICarHost
import androidx.car.app.ISurfaceCallback
import androidx.car.app.constraints.IConstraintHost
import androidx.car.app.media.IMediaPlaybackHost
import androidx.car.app.model.Alert
import androidx.car.app.navigation.INavigationHost
import androidx.car.app.navigation.model.Trip
import androidx.car.app.serialization.Bundleable

/**
 * What the app calls in us. Its calls arrive on binder threads: each is passed on to the part it is for, on
 * the main thread, except the ones the app waits for (the microphone, a limit) and its car hardware.
 *
 * Each session has its own set ([forSession]): an app that is being restarted can still call in what its ended session
 * was given, and that must not change the new one (its map would go to a callback nobody answers).
 */
internal class CarAppHostBinders(
    shared: CarAppShared,
    private val replies: ReplyGate,
    private val templates: CarAppTemplates,
    private val mapSurface: CarAppMapSurface,
    private val alerts: CarAppAlerts,
    private val guidance: CarAppGuidance,
    private val microphone: CarAppMicrophone,
    private val hardware: CarAppHardware,
    private val onMediaSession: (MediaSession.Token) -> Unit,
) : CarAppPart(shared) {
    /** What the app is created with in the running session. */
    fun forSession(): ICarHost = Session(replies.current).carHost

    private inner class Session(private val session: ReplyGate.Token?) {
        /** The one the app is created with: it asks it for the others. */
        val carHost = object : ICarHost.Stub() {
            override fun getInterfaceVersion(): Int = ICarHost.VERSION

            override fun startCarApp(intent: Intent) {
                post { env.startCarApp(app, intent) }
            }

            override fun getHost(type: String): IBinder = when (type) {
                "app" -> appHost.asBinder()
                "navigation" -> navigationHost.asBinder()
                "constraints" -> constraintHost.asBinder()
                "hardware" -> hardware.host.asBinder()
                "media_playback" -> mediaPlaybackHost.asBinder()
                else -> throw IllegalArgumentException("Unknown host type: $type")
            }

            override fun finish() {
                post { env.finish(app) }
            }
        }

        private val appHost = object : IAppHost.Stub() {
            override fun getInterfaceVersion(): Int = IAppHost.VERSION

            override fun invalidate() {
                post { templates.fetch() }
            }

            override fun showToast(text: CharSequence, duration: Int) {
                post { env.toast(app, text, duration == 1) }
            }

            override fun setSurfaceCallback(callback: ISurfaceCallback?) {
                post { mapSurface.setCallback(callback) }
            }

            override fun sendLocation(location: Location) = Unit

            override fun showAlert(alertBundle: Bundleable) {
                val a = runCatching { alertBundle.get() as Alert }.getOrNull() ?: return
                post { alerts.show(a) }
            }

            override fun dismissAlert(alertId: Int) {
                post { alerts.withdraw(alertId) }
            }

            override fun openMicrophone(request: Bundleable): Bundleable? =
                if (replies.isCurrent(session)) microphone.open(request) else null
        }

        private val navigationHost = object : INavigationHost.Stub() {
            override fun getInterfaceVersion(): Int = INavigationHost.VERSION

            override fun navigationStarted() {
                post { guidance.started() }
            }

            override fun navigationEnded() {
                post { guidance.ended() }
            }

            override fun updateTrip(tripBundle: Bundleable) {
                val t = runCatching { tripBundle.get() as Trip }.getOrNull() ?: return
                post { guidance.tripUpdated(t) }
            }
        }

        private val constraintHost = object : IConstraintHost.Stub() {
            override fun getInterfaceVersion(): Int = IConstraintHost.VERSION

            override fun getContentLimit(contentType: Int): Int = env.contentLimit(contentType)
            override fun isAppDrivenRefreshEnabled(): Boolean = false
        }

        private val mediaPlaybackHost = object : IMediaPlaybackHost.Stub() {
            override fun getInterfaceVersion(): Int = IMediaPlaybackHost.VERSION

            override fun registerMediaSessionToken(token: Bundleable) {
                val sessionToken = runCatching { (token.get() as? MediaSessionCompat.Token)?.token as? MediaSession.Token }
                    .getOrNull() ?: return
                post { onMediaSession(sessionToken) }
            }
        }

        /** Runs [call] on the main thread, unless the session is over by then. */
        private fun post(call: () -> Unit) {
            main.post { if (replies.isCurrent(session)) call() }
        }
    }
}
