package net.prototux.aare.host

import android.content.Intent
import android.location.Location
import android.os.IBinder
import androidx.car.app.IAppHost
import androidx.car.app.ICarHost
import androidx.car.app.ISurfaceCallback
import androidx.car.app.constraints.IConstraintHost
import androidx.car.app.model.Alert
import androidx.car.app.navigation.INavigationHost
import androidx.car.app.navigation.model.Trip
import androidx.car.app.serialization.Bundleable

/**
 * What the app calls in us. Its calls arrive on binder threads: each is passed on to the part it is for, on
 * the main thread, except the ones the app waits for (the microphone, a limit) and its car hardware.
 */
internal class CarAppHostBinders(
    shared: CarAppShared,
    private val templates: CarAppTemplates,
    private val mapSurface: CarAppMapSurface,
    private val alerts: CarAppAlerts,
    private val guidance: CarAppGuidance,
    private val microphone: CarAppMicrophone,
    private val hardware: CarAppHardware,
) : CarAppPart(shared) {
    /** The one the app is created with: it asks it for the others. */
    val carHost = object : ICarHost.Stub() {
        override fun getInterfaceVersion(): Int = ICarHost.VERSION

        override fun startCarApp(intent: Intent) {
            main.post { env.startCarApp(app, intent) }
        }

        override fun getHost(type: String): IBinder = when (type) {
            "app" -> appHost.asBinder()
            "navigation" -> navigationHost.asBinder()
            "constraints" -> constraintHost.asBinder()
            "hardware" -> hardware.host.asBinder()
            else -> throw IllegalArgumentException("Unknown host type: $type")
        }

        override fun finish() {
            main.post { env.finish(app) }
        }
    }

    private val appHost = object : IAppHost.Stub() {
        override fun getInterfaceVersion(): Int = IAppHost.VERSION

        override fun invalidate() {
            main.post { templates.fetch() }
        }

        override fun showToast(text: CharSequence, duration: Int) {
            main.post { env.toast(app, text, duration == 1) }
        }

        override fun setSurfaceCallback(callback: ISurfaceCallback?) {
            main.post { mapSurface.setCallback(callback) }
        }

        override fun sendLocation(location: Location) = Unit

        override fun showAlert(alertBundle: Bundleable) {
            val a = runCatching { alertBundle.get() as Alert }.getOrNull() ?: return
            main.post { alerts.show(a) }
        }

        override fun dismissAlert(alertId: Int) {
            main.post { alerts.withdraw(alertId) }
        }

        override fun openMicrophone(request: Bundleable): Bundleable? = microphone.open(request)
    }

    private val navigationHost = object : INavigationHost.Stub() {
        override fun getInterfaceVersion(): Int = INavigationHost.VERSION

        override fun navigationStarted() {
            main.post { guidance.started() }
        }

        override fun navigationEnded() {
            main.post { guidance.ended() }
        }

        override fun updateTrip(tripBundle: Bundleable) {
            val t = runCatching { tripBundle.get() as Trip }.getOrNull() ?: return
            main.post { guidance.tripUpdated(t) }
        }
    }

    private val constraintHost = object : IConstraintHost.Stub() {
        override fun getInterfaceVersion(): Int = IConstraintHost.VERSION

        override fun getContentLimit(contentType: Int): Int = env.contentLimit(contentType)
        override fun isAppDrivenRefreshEnabled(): Boolean = false
    }
}
