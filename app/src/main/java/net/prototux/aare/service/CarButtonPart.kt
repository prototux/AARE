package net.prototux.aare.service

import android.os.SystemClock
import kotlinx.coroutines.flow.update
import net.prototux.aare.R

/** The service's side of [CarConnectButton]: the session, the phone kept awake for the link, and what it shows. */
internal class CarButtonPart(
    shared: ServiceShared,
    private val current: CurrentSession,
    awake: ServiceWakeLocks,
    private val connectTo: (String) -> Unit,
) : ServicePart(shared), CarConnectButton.Service {
    private val lock = awake.waiting()
    private var onBluetoothDown: () -> Unit = {}
    private val bluetooth = CarBluetoothWatch(shared, onDown = { onBluetoothDown() })

    override val session: CarConnectButton.Session?
        get() = current.session?.let {
            CarConnectButton.Session(current.info?.peerKey.orEmpty(), SystemClock.elapsedRealtime() - current.startedAt, it.pictureShown)
        }

    override fun endSession() = current.stop()

    override fun connect(address: String) {
        connectTo(address)
        // It may turn out that this car can't be connected to (blocked, a permission gone).
        scheduleIdleStop()
    }

    override fun keepAlive(address: String, onBluetoothDown: () -> Unit) {
        this.onBluetoothDown = onBluetoothDown
        bluetooth.start(address)
        lock.acquire(ServiceWakeLocks.WAITING_AWAKE_MS)
    }

    override fun letSleep() {
        bluetooth.stop()
        if (lock.isHeld) lock.release()
    }

    override fun showWaiting(waiting: Boolean) {
        if (destroyed) return
        val status = context.getString(if (waiting) R.string.notif_status_waiting_for_button else R.string.notif_status_not_connected)
        state.update { it.copy(status = status) }
        notifications.showOngoing(status)
    }

    override fun waitedEnough() {
        if (!destroyed) scheduleIdleStop()
    }

    override fun onMain(action: () -> Unit) {
        main.post { if (!destroyed) action() }
    }

    override fun note(line: String) = log(line)
}
