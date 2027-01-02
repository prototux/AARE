package net.prototux.aare.service

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.prototux.aare.DiagAapLog
import net.prototux.aare.DiagLog
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.aap.wireless.WirelessBootstrapException
import net.prototux.aare.aap.wireless.WppCertificateRefusedException
import net.prototux.aare.car.CarProtocol
import net.prototux.aare.car.CarProtocols
import net.prototux.aare.car.VehicleOverride
import net.prototux.aare.car.VehicleOverrides
import net.prototux.aare.car.WirelessUse
import net.prototux.aare.transport.wireless.WirelessConnector
import net.prototux.aare.transport.wireless.WirelessException
import net.prototux.aare.transport.wireless.WirelessRetry

/** How one protocol makes its wireless connections, for [WirelessConnection], which has the retries. */
internal interface WirelessProtocol {
    /** Gets ready to connect to [device]. Null: not to this car; why is in the log. */
    fun prepare(adapter: BluetoothAdapter, device: BluetoothDevice): WirelessSeries?

    /** The service ends. */
    fun close() {}
}

/** A connection to one car, for as many attempts as it takes. */
internal class WirelessSeries(
    /** Nothing is tried without these. */
    val missingPermissions: List<String>,
    /** See [changingWifi]. */
    val changingWifi: Boolean,
    /** Whether the car took the first Bluetooth dial, once that is known ([FirstDial]). Null: it isn't to wait for anything. */
    val firstDialWorked: (() -> Boolean?)? = null,
    /** One attempt: connects and starts the session, or throws. */
    val connect: suspend () -> Unit,
)

/**
 * Wireless: Bluetooth first, then the car's Wi-Fi. Runs in the foreground service because Android
 * only lets foreground apps request Wi-Fi networks. A link that drops later is [ReconnectSeries]'s.
 */
internal class WirelessConnection(
    private val shared: ServiceShared,
    private val current: CurrentSession,
    private val awake: ServiceWakeLocks,
    private val approval: CarWifiApproval,
    /** A connection is about to be made: a Bluetooth link still open to the car would be in its way. */
    private val onConnecting: () -> Unit,
    private val protocols: (CarProtocol) -> WirelessProtocol,
) : ServicePart(shared) {
    private var job: Job? = null

    /** The head unit of the last wireless connection, the one a certificate download reconnects to. */
    var lastAddress: String? = null
        private set

    /** How the last attempt of the last connection failed; null when it didn't, or hasn't yet. */
    var lastFailure: WirelessRetry.Failure? = null
        private set

    /**
     * The car the user tapped Connect for, until its screen has shown: some cars close their first session while they
     * are still starting, and trying again then is still what was asked for.
     */
    private var asked: String? = null
    private var askedAt = 0L

    val connecting: Boolean get() = job?.isActive == true

    /**
     * [asked]: the user tapped Connect for this car. [sameDrive]: the car's screen was up before its link dropped.
     * Everything else is AARE's own doing, which the user can switch off for a car.
     */
    fun connect(address: String, retryWhenNotReady: Boolean = true, asked: Boolean = false, sameDrive: Boolean = false) {
        if (current.occupied || connecting) return
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        if (!mayConnectWirelessly(context, address, asked, sameDrive)) return
        if (asked) {
            askedFor(address)
            state.update { it.copy(lastError = null) }
        }
        val series = protocols(CarProtocols(context).of(address)).prepare(adapter, device) ?: return
        if (series.missingPermissions.isNotEmpty()) {
            log("wireless: missing permissions ${series.missingPermissions.joinToString { it.substringAfterLast('.') }}")
            // Whoever tapped waits for an answer.
            if (asked) state.update { it.copy(lastError = context.getString(R.string.home_fix_permissions)) }
            return
        }
        start(adapter, device, series, retryWhenNotReady)
    }

    /** One wireless connection, with its retries. */
    private fun start(adapter: BluetoothAdapter, device: BluetoothDevice, series: WirelessSeries, retryWhenNotReady: Boolean) {
        val address = device.address
        lastAddress = address
        lastFailure = null
        onConnecting()
        log("wireless: connecting to $address")
        state.update { it.copy(status = context.getString(R.string.notif_status_connecting_wirelessly)) }
        val lock = awake.connecting()
        val profiles = CarProfiles(shared, device).also { it.open(adapter) }
        // To reconnect isn't the first dial, the car had a session already; and a car that isn't connected
        // over Bluetooth, which the user may still pick, doesn't tell whether it was dialled too early.
        val first = if (retryWhenNotReady && series.firstDialWorked != null && bluetoothConnected(address)) {
            FirstDial(KnownHeadUnits(context), address, profiles::up, profiles::arrives, ::log)
        } else null
        job = scope.launch {
            lock.acquire(ServiceWakeLocks.CONNECTING_AWAKE_MS)
            first?.whenReady()
            // The car may have been plugged in meanwhile.
            if (current.occupied) return@launch
            // Right after the Bluetooth link comes up some cars accept the connection but don't
            // start projecting yet (the Mach-E hangs up after a few silent seconds, #74); a
            // little later they do. The retries run in this job, so the service stays up meanwhile.
            var retries = 0
            var restartRedials = 0
            var dialled = false
            while (true) {
                lock.acquire(ServiceWakeLocks.CONNECTING_AWAKE_MS)
                approval.newAttempt()
                // Beside the dial, which doesn't wait for Android's answer.
                val redial = dialled
                dialled = true
                scope.launch {
                    val up = profiles.up()
                    if (!redial) first?.dialledWith(up)
                    log("wireless: dialling with ${CarProfile.describe(up)}")
                }
                try {
                    series.connect()
                    lastFailure = null
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("wireless: ${e.message}")
                    val failure = WirelessRetry.classify(e, series.changingWifi, approval.mayHaveAsked).also { lastFailure = it }
                    val step = WirelessRetry.next(failure, retries, restartRedials, retryWhenNotReady,
                        hasSession = { current.occupied },
                        budget = { wirelessRetryBudget(series.changingWifi) { WirelessConnector.isConnected(device) } },
                        carConnected = { bluetoothConnected(address) })
                    when (step) {
                        // An adapter's quick first try is there to be redialled: at once, and not as one of the retries.
                        WirelessRetry.Step.RedialNow -> {
                            log("wireless: redialling the adapter after its quick first try")
                            continue
                        }
                        // The head unit started its setup over while we dialled the server it had
                        // announced: dial again at once, to its new one, rather than after a reconnect wait.
                        WirelessRetry.Step.RedialCountingRestart -> {
                            restartRedials++
                            log("wireless: redialling at once ($restartRedials/${WirelessRetry.RESTART_REDIALS})")
                            continue
                        }
                        is WirelessRetry.Step.RetryAfter -> {
                            retries++
                            log("wireless: the car isn't ready yet; trying again in ${step.waitMs / 1000} s ($retries/${step.budget})")
                            // The car's hands-free or music coming up says more than any wait. That dial isn't counted,
                            // so that none of the later ones is lost.
                            if (profiles.arrives(step.waitMs)) {
                                retries--
                                log("wireless: the car's hands-free or music has connected, trying now")
                            }
                            if (!current.occupied) continue
                            return@launch
                        }
                        is WirelessRetry.Step.GiveUp -> {
                            // The VPN case has its own words: the raw reason (a refused bind) says nothing to the driver.
                            val why = if (step.vpnBlocked) context.getString(R.string.wireless_error_vpn_blocks_car_wifi) else trustNeeded(e) ?: e.message
                            val byHand = wifiToJoinByHand(e, approval.asked)
                            state.update { it.copy(status = context.getString(R.string.notif_status_not_connected), lastError = why, joinByHand = byHand) }
                            if (byHand != null) notifications.offerJoinByHand(byHand) else notifications.clearJoinByHand()
                            // No idle stop here, nor on the early returns above, for now: the next try would then mostly start
                            // from the Bluetooth receiver with the service stopped, which nobody has checked on a phone.
                            return@launch
                        }
                    }
                }
            }
        }.releasing(lock).also {
            it.invokeOnCompletion {
                first?.went(series.firstDialWorked?.invoke())
                profiles.close()
            }
        }
    }

    /** What the driver has to do when [e] is the car's setup certificate not being trusted (yet); null for any other failure. */
    private fun trustNeeded(e: Throwable): String? = generateSequence(e) { it.cause }.filterIsInstance<WppCertificateRefusedException>().firstOrNull()
        ?.let { context.getString(if (it.refusal.changed) R.string.notif_cert_changed_message else R.string.notif_cert_untrusted_message) }

    /**
     * The car was already connected over Bluetooth when AARE opened, so the ACL-connect broadcast
     * that normally starts wireless never fired (#56). Find a connected wireless head unit and
     * start the flow. No-op (with a clear log) if a session is up or nothing is connected.
     */
    fun probeConnected() {
        if (!settings.link.wireless || connecting) { scheduleIdleStop(); return }
        if (current.occupied) { log("wireless: already connected; unplug USB first to connect wirelessly"); scheduleIdleStop(); return }
        val connector = WirelessConnector(context, DiagAapLog)
        if (connector.missingPermissions().isNotEmpty()) { scheduleIdleStop(); return }
        val device = runCatching { connector.findConnectedHeadUnits() }.getOrDefault(emptyList())
            .firstOrNull { mayConnectWirelessly(context, it.address, asked = stillAsked(it.address)) }
        if (device == null) {
            log("wireless: no Android Auto car connected over Bluetooth to probe")
            scheduleIdleStop()
            return
        }
        log("wireless: ${device.address} already connected over Bluetooth, connecting")
        connect(device.address, asked = stillAsked(device.address))
    }

    /**
     * The person was in Android's Wi-Fi settings to join the car's network ([WifiToJoin]): connect. An
     * attempt that still waits for Android to join it ends first, a new one finds the phone on it.
     */
    fun joinedByHand() {
        val waiting = job
        scope.launch {
            waiting?.cancelAndJoin()
            probeConnected()
        }
    }

    /**
     * Whether the car's Bluetooth link is up. When Android won't say (no adapter, or a ROM that
     * blocks the hidden call), it counts as up: an unknown answer must not end the reconnects.
     */
    fun bluetoothConnected(address: String): Boolean = bluetoothLink(address) ?: true

    /** The same, null when Android won't say. */
    fun bluetoothLink(address: String): Boolean? = runCatching {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(address)
    }.getOrNull()?.let(WirelessConnector::connectedOrUnknown)

    /** The user's tap on Connect for the car at [address] still stands: what follows from it isn't AARE's own doing. */
    fun stillAsked(address: String): Boolean = address.equals(asked, ignoreCase = true) && SystemClock.elapsedRealtime() - askedAt < ASKED_MS

    /** The car's screen has shown, or the user ended it: a tap on Connect is used up. */
    fun askedIsDone() { asked = null }

    /** Somebody asked for the car at [address], on the phone or in the car. */
    fun askedFor(address: String) {
        asked = address
        askedAt = SystemClock.elapsedRealtime()
    }

    /** Waits for the connection on its way, if there is one, however it ends. */
    suspend fun join() {
        job?.join()
    }

    fun cancel() {
        job?.cancel()
    }

    /** The user turned wireless off: a connection on its way ends now. */
    fun wirelessTurnedOff() {
        if (!connecting) return
        log("wireless: turned off, cancelling the connection")
        cancel()
        if (!current.running) state.update { it.copy(status = context.getString(R.string.notif_status_not_connected)) }
        scheduleIdleStop()
    }

    fun close() = CarProtocol.entries.forEach { protocols(it).close() }
}

/** How long after the tap a car may still be starting, or be the one to call back. */
private const val ASKED_MS = 3 * 60_000L

/**
 * Whether AARE may connect to the car at [address], by the choice on its page ([WirelessUse]). If not, the log says why:
 * also why a car nearby is left alone.
 */
internal fun mayConnectWirelessly(context: Context, address: String, asked: Boolean, sameDrive: Boolean = false): Boolean {
    val known = KnownHeadUnits(context)
    val use = known.wirelessUse(address)
    if (use.allows(asked, sameDrive)) return true
    val why = if (use == WirelessUse.NEVER) "is never connected to wirelessly" else "is only connected to when asked"
    DiagLog.add("wireless: ${known.carName(address) ?: address} $why (the choice on its page), not connecting")
    return false
}

/** vehicles.json and the "Car quirks" page for the car at [address], before its session: from who it said it was last time. */
internal fun rulesBeforeSession(context: Context, address: String): VehicleOverride? {
    val known = KnownHeadUnits(context)
    return VehicleOverrides.effective(known.get(address)?.let { VehicleOverrides.forHeadUnit(context, it) }, known.quirks(address))
}

/** Whether the car at [address] is an aftermarket screen that names its Wi-Fi anew each time (vehicles.json `changingWifi`). */
internal fun changingWifi(context: Context, address: String): Boolean = rulesBeforeSession(context, address)?.changingWifi == true

/** Wireless attempts after a car that wasn't ready yet, each after its wait ([WirelessRetry.WAITS_MS]). */
internal const val WIRELESS_RETRIES = 3

/** The same for a `changingWifi` screen that stays connected over Bluetooth: about three minutes in all. */
internal const val WIRELESS_RETRIES_WHILE_CONNECTED = 10

/**
 * Whether a failed wireless attempt was a car that isn't ready yet, which is retried: it hung up or
 * stayed silent while negotiating. For a `changingWifi` screen, also when nothing on it took the
 * Bluetooth connection: those screens are often still starting up then. For other cars that is a
 * failed link, retried less often ([WirelessRetry.Failure.linkFailed]).
 */
internal fun wirelessCarNotReady(e: Throwable, changingWifi: Boolean): Boolean =
    generateSequence(e) { it.cause }.any { it is WirelessBootstrapException && it.whileNegotiating } ||
        (changingWifi && e is WirelessException && e.serviceUnreachable)

/**
 * How many times a car that isn't ready yet is retried. A `changingWifi` screen still connected
 * over Bluetooth is switched on, only slow to start (some take minutes), so it gets more tries;
 * [bluetoothConnected] is only asked for those screens. Every other car keeps the usual count.
 */
internal fun wirelessRetryBudget(changingWifi: Boolean, bluetoothConnected: () -> Boolean): Int =
    if (changingWifi && bluetoothConnected()) WIRELESS_RETRIES_WHILE_CONNECTED else WIRELESS_RETRIES
