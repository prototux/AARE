package net.prototux.aare.host

import androidx.car.app.model.Action
import androidx.car.app.model.Alert
import androidx.car.app.model.AlertCallback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The alert the app shows over its screen, one at a time, and how it ends. */
internal class CarAppAlerts(shared: CarAppShared) : CarAppPart(shared) {
    private var alertState by mutableStateOf<Alert?>(null)
    var alert: Alert?
        get() = alertState
        private set(value) {
            if (value === alertState) return
            alertState = value
            env.alertChanged(app, value)
        }

    /** The app shows [a]. */
    fun show(a: Alert) { alert = a }

    /** The app takes back the alert with this id. */
    fun withdraw(alertId: Int) { if (alert?.id == alertId) alert = null }

    fun sessionEnded() { alert = null }

    fun dismiss() {
        val a = alert ?: return
        alert = null
        runCatching { a.callbackDelegate?.sendDismiss(CarAppConnection.templateDone) }
    }

    /** The driver picked [action] of alert [a] outside the app's screen (its heads-up notice). */
    fun act(a: Alert, action: Action) {
        if (alert !== a) return
        runCatching { action.onClickDelegate?.sendClick(CarAppConnection.templateDone) }
        dismiss()
    }

    /** Alert [a] ran out of time outside the app's screen. */
    fun timedOut(a: Alert) {
        if (alert !== a) return
        runCatching { a.callbackDelegate?.sendCancel(AlertCallback.REASON_TIMEOUT, CarAppConnection.templateDone) }
        dismiss()
    }
}
