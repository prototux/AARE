package net.prototux.aare.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.os.SystemClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.prototux.aare.R
import net.prototux.aare.link.LinkEnd
import net.prototux.aare.link.LinkStage
import net.prototux.aare.transport.wireless.WirelessReconnect
import net.prototux.aare.transport.wireless.WirelessRetry

/** Reconnects a wireless session whose link dropped mid-drive, and decides when not to ([WirelessReconnect]). */
internal class ReconnectSeries(
    shared: ServiceShared,
    private val current: CurrentSession,
    private val wireless: WirelessConnection,
    private val awake: ServiceWakeLocks,
) : ServicePart(shared) {
    private var job: Job? = null
    /** Reconnect attempts used in the current series ([WirelessReconnect]); 0 when not reconnecting. */
    private var used = 0
    /** When the dropped link that started the current series went down (elapsedRealtime). */
    private var droppedAt = 0L
    /** The car's screen was up before the link dropped: this series goes on with that drive ([net.prototux.aare.car.WirelessUse]). */
    private var sameDrive = false
    /** The user stopped AARE: nothing reconnects by itself after that. */
    private var userEnded = false
    private val bluetooth = CarBluetoothWatch(shared, onDown = ::onBluetoothDown)

    val running: Boolean get() = job?.isActive == true

    fun onSessionStarting(kind: LinkKind, peerKey: String) {
        userEnded = false
        if (!peerKey.equals(bluetooth.address, ignoreCase = true)) sameDrive = false
        // A wireless head unit's Bluetooth link, watched so a drop later can tell an ignition off.
        if (kind.watchesBluetooth(peerKey, BluetoothAdapter::checkBluetoothAddress)) bluetooth.start(peerKey) else bluetooth.stop()
    }

    /**
     * After a session, whatever it ran over. [phoneRefused]: the head unit turned the phone's certificate
     * down, which another try won't change. [restart]: the car asked to start again ([CarConnectButton]),
     * and AARE ended the session for it. The usual wait is right for that too: some cars ask while they
     * restart their own Bluetooth, which ends the series here and starts AARE once it's back (#421).
     */
    fun onSessionEnded(end: LinkEnd, phoneRefused: Boolean, restart: Boolean) {
        val address = bluetooth.address
        // Somebody pressed the car's button: as good as a tap on Connect.
        if (restart && address != null) wireless.askedFor(address) else if (end.during == LinkStage.RUNNING) wireless.askedIsDone()
        if (address == null) return
        if (end.during == LinkStage.RUNNING) sameDrive = true
        used = WirelessReconnect.usedAfter(SystemClock.elapsedRealtime() - current.startedAt,
            onCarScreen = end.during == LinkStage.RUNNING, used = used)
        val dropped = restart || WirelessReconnect.linkDropped(end.error, goodbye = end.carSaidGoodbye, refused = end.carRefused || phoneRefused)
        if (dropped && used == 0) droppedAt = SystemClock.elapsedRealtime()
        if (wanted(address, dropped)) start(address) else if (!running) finish(null)
    }

    /**
     * Whether a wireless session to [address] that ended ([linkDropped] says how) should be
     * reconnected, or a reconnect series go on. See [WirelessReconnect].
     */
    @SuppressLint("MissingPermission") // wrapped: without BLUETOOTH_CONNECT it isn't bonded as far as we know
    private fun wanted(address: String, linkDropped: Boolean): Boolean {
        val bonded = runCatching {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(address)?.bondState ==
                BluetoothDevice.BOND_BONDED
        }.getOrDefault(false)
        return WirelessReconnect.shouldReconnect(linkDropped, userEnded, settings.link.wireless, bonded,
            bluetoothDisconnected = WirelessReconnect.bluetoothWentDown(bluetooth.downAt, droppedAt)) &&
            mayConnectWirelessly(context, address, asked = wireless.stillAsked(address), sameDrive)
    }

    /**
     * One connection attempt (without the "car not ready" retries, which have their own budget)
     * after each growing wait, until a session starts, the budget is spent, the user stops AARE, the
     * car's Bluetooth disconnects or nothing there takes the dial. While its Bluetooth stays up, the
     * attempts go on after the budget for some minutes. A session that starts ends the series only once it has run
     * for a while: if it drops again soon, its onEnded continues this one.
     */
    private fun start(address: String) {
        job?.cancel()
        val lock = awake.connecting()
        job = scope.launch {
            // How the last attempt of this series failed; null before one did.
            var failure: WirelessRetry.Failure? = null
            while (true) {
                lock.acquire(ServiceWakeLocks.CONNECTING_AWAKE_MS)
                // Checked before each announce and wait too: wireless turned off during an attempt
                // ends the series now, so the idle stop can run, instead of after one more wait.
                if (!current.running && !wanted(address, linkDropped = true)) { finish("the car went away or wireless was turned off"); return@launch }
                val attempt = used + 1
                val inBudget = attempt <= WirelessReconnect.ATTEMPTS
                val wait = (if (inBudget) WirelessReconnect.delayBefore(attempt) else delayWhileThere(address, failure)) ?: break
                used = attempt
                log(if (inBudget) "wireless: the link to the car dropped; reconnecting in ${wait / 1000} s ($attempt/${WirelessReconnect.ATTEMPTS})"
                    else "wireless: the car is still there over Bluetooth; trying again in ${wait / 1000} s")
                val status = if (inBudget) context.getString(R.string.notif_status_reconnecting, attempt, WirelessReconnect.ATTEMPTS)
                    else context.getString(R.string.notif_status_connecting_wirelessly)
                state.update { it.copy(status = status) }
                notifications.showOngoing(status)
                delay(wait)
                if (!current.running && !wanted(address, linkDropped = true)) { finish("the car went away or wireless was turned off"); return@launch }
                // The disconnect may have come before the watch started: look at the link itself.
                if (!current.running && reconnectEndsWithoutBluetooth(changingWifi(context, address)) { wireless.bluetoothConnected(address) }) {
                    finish("the car's Bluetooth is not connected"); return@launch
                }
                if (!current.running) {
                    wireless.connect(address, retryWhenNotReady = false, asked = wireless.stillAsked(address), sameDrive)
                    wireless.join()
                }
                if (current.running) return@launch
                failure = wireless.lastFailure
                if (WirelessReconnect.gone(failure?.unreachable == true, wireless.bluetoothLink(address), overWifiToo = settings.link.wppOverTcp)) {
                    finish("the car is gone, its Bluetooth is off or out of reach"); return@launch
                }
            }
            finish("no link after $used attempts")
        }.releasing(lock)
    }

    private fun delayWhileThere(address: String, failure: WirelessRetry.Failure?): Long? = WirelessReconnect.delayWhileThere(
        wireless.bluetoothLink(address), mayPass = failure?.mayPass == true, sinceDropMs = SystemClock.elapsedRealtime() - droppedAt)

    /** Ends a reconnect series (or the watch of a session not reconnected); [why] is logged if there was one. */
    private fun finish(why: String?) {
        val wasReconnecting = used > 0
        job?.cancel()
        job = null
        used = 0
        sameDrive = false
        if (!current.running) bluetooth.stop()
        if (!wasReconnecting) return
        why?.let { log("wireless: not reconnecting: $it") }
        if (!current.running) {
            state.update { it.copy(status = context.getString(R.string.notif_status_not_connected)) }
            notifications.showOngoing(context.getString(R.string.notif_status_not_connected))
            scheduleIdleStop()
        }
    }

    private fun onBluetoothDown(address: String) {
        if (!running || current.running) return
        // Waiting for the next attempt: stop now. An attempt under way fails by itself, and the next is not made.
        if (!wireless.connecting) { finish("the car's Bluetooth disconnected"); return }
        // A changingWifi screen switched off (ignition off): its attempt would only go through
        // a minute of Bluetooth timeouts, with "reconnecting" up all along. Stop it too.
        if (changingWifi(context, address)) {
            log("wireless: the car's Bluetooth disconnected, cancelling the reconnect attempt")
            wireless.cancel()
            finish("the car's Bluetooth disconnected")
        }
    }

    /** The user ended the connection: nothing reconnects until the next session. */
    fun endedByUser() {
        userEnded = true
        wireless.askedIsDone()
        finish(null)
    }

    /** The user turned wireless off: a series waiting between attempts stops now, not after its wait. */
    fun wirelessTurnedOff() {
        if (running && !current.running) finish("wireless was turned off")
    }

    fun close() {
        job?.cancel()
        bluetooth.stop()
    }
}

/**
 * Whether a reconnect series ends before its next attempt because the car has no Bluetooth link.
 * Only for a `changingWifi` screen, which keeps Bluetooth up while it's on: with none it was
 * switched off, and an attempt would only go through its Bluetooth timeouts. Other cars and
 * adapters may drop Bluetooth once Wi-Fi is up and still reconnect, so [bluetoothConnected] isn't
 * even asked for them and they're dialled as before.
 */
internal fun reconnectEndsWithoutBluetooth(changingWifi: Boolean, bluetoothConnected: () -> Boolean): Boolean =
    changingWifi && !bluetoothConnected()
