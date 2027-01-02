package net.prototux.aare.host

import android.os.IInterface
import androidx.car.app.navigation.INavigationManager
import androidx.car.app.navigation.model.Trip
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A navigation app's guidance: whether it guides now, and its trip, for the dashboard, the cluster and the car. */
internal class CarAppGuidance(shared: CarAppShared, private val calls: CarAppCalls) : CarAppPart(shared) {
    var navigating by mutableStateOf(false)
        private set
    var trip by mutableStateOf<Trip?>(null)
        private set
    private var navManager: INavigationManager? = null

    /** [manager] is the app's answer to getManager("navigation"). */
    fun managerAnswered(manager: Any?) {
        navManager = (manager as? IInterface)?.let { INavigationManager.Stub.asInterface(it.asBinder()) }
    }

    fun sessionEnded() {
        navManager = null
        navigating = false
    }

    /** The driver stopped navigation from the car UI. */
    fun stop() {
        val n = navManager ?: return
        calls.call("onStopNavigation") { n.onStopNavigation(it) }
    }

    fun started() { navigating = true; env.navigationStarted(app) }

    fun ended() { navigating = false; trip = null; env.navigationEnded(app) }

    /** Ends the guidance of an app that can't say so itself any more: its trip would stay on the dashboard and cluster. */
    fun endIfNavigating() { if (navigating) ended() }

    fun tripUpdated(t: Trip) { trip = t; env.tripUpdated(app, t) }
}
