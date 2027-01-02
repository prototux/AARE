package net.prototux.aare.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.prototux.aare.DiagAapLog
import net.prototux.aare.DiagLog
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.PinnedHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.link.LinkEnd
import net.prototux.aare.link.LinkStage
import net.prototux.aare.link.PhoneRefused
import net.prototux.aare.link.UntrustedCar
import net.prototux.aare.aap.Transport
import net.prototux.aare.aap.ProtocolTrace
import net.prototux.aare.aap.wireless.WirelessBootstrap
import net.prototux.aare.aap.wireless.WirelessBootstrapException
import net.prototux.aare.aap.wireless.WirelessHandshake
import net.prototux.aare.car.AapConnector
import net.prototux.aare.car.CarSession
import net.prototux.aare.car.DrivingMode
import net.prototux.aare.car.PhoneLocationFeed
import net.prototux.aare.car.QuirkChoice
import net.prototux.aare.car.VehicleOverrides
import net.prototux.aare.cert.CertificateDownload
import net.prototux.aare.cert.CertificateStore
import net.prototux.aare.cert.CertificateUpdates
import net.prototux.aare.media.MediaHub
import net.prototux.aare.launch.AppLauncher
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.settings.LinkPrefs
import net.prototux.aare.transport.LocalSocketTransport
import net.prototux.aare.transport.TcpServer
import net.prototux.aare.transport.UsbAccessoryTransport
import net.prototux.aare.transport.UsbPeerKey
import net.prototux.aare.transport.UsbReattach
import net.prototux.aare.aap.wireless.WifiCredentials
import net.prototux.aare.transport.wireless.CarCompanion
import net.prototux.aare.transport.wireless.ShellWifi
import net.prototux.aare.transport.wireless.WifiApproval
import net.prototux.aare.transport.wireless.HandshakeChoice
import net.prototux.aare.transport.wireless.WirelessConnector
import net.prototux.aare.transport.wireless.WirelessReconnect
import net.prototux.aare.transport.wireless.WirelessException
import net.prototux.aare.transport.wireless.WirelessRetry
import net.prototux.aare.ui.MainActivity
import kotlin.concurrent.thread
import kotlinx.coroutines.withContext
import net.prototux.aare.car.CarConnector
import net.prototux.aare.car.CarProtocol
import net.prototux.aare.car.CarProtocols
import net.prototux.aare.transport.carplay.CarPlayServices
import net.prototux.aare.transport.carplay.CarPlayStore
import net.prototux.aare.transport.carplay.CarPlayWireless

/**
 * Keeps the car connection alive: owns at most one [CarSession], the transports that can start
 * one (USB accessory, developer TCP server, wireless) and the audio-capture consent.
 */
class ProjectionService : Service() {

    data class State(
        val running: Boolean = false,
        val connected: Boolean = false,
        val status: String = "Not connected",
        val headUnit: String = "",
        val video: String = "",
        val transport: String = "",
        val certificate: String = "",
        val audioCapture: Boolean = false,
        val lastError: String? = null,
        /** The last head unit certificate refused as not trusted yet (new or changed), for the Trust button. */
        val pendingTrust: UntrustedCar? = null,
    )

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var settings: Settings
    private lateinit var certs: CertificateStore
    private lateinit var media: MediaHub
    private var session: CarSession? = null
    private var tcpServer: TcpServer? = null
    private var tcpServerLan = false
    private var tcpServerLocalhost = false
    /** Consecutive LAN sessions closed before the version exchange (the head unit's own dropped first try). */
    private var lanVersionDrops = 0
    private var projection: MediaProjection? = null
    private var usbAccessory: UsbAccessory? = null
    private var usbRetries = 0
    /** Waiting for the head unit of a dropped USB link to come back ([awaitUsbHeadUnit]). */
    private var usbWait: Runnable? = null
    /** The accessory whose USB permission dialog is showing; keeps the service alive until answered. */
    private var usbPermissionPending: UsbAccessory? = null
    private var usbPermissionReceiver: BroadcastReceiver? = null
    /** Certificate downloads on their way (main thread only); they keep the service alive until their result is in. */
    private var certDownloads = 0
    /**
     * The running session, or the last one once it ended: its kind, so a certificate download can
     * reconnect wireless (not USB, not the head unit server), and when it started, so a link that
     * worked for a while gets a fresh retry budget.
     */
    private var sessionInfo: SessionInfo? = null
    /** When the running or last session started (elapsedRealtime); 0 before the first. */
    private val sessionStart: Long get() = sessionInfo?.startedAt ?: 0L

    /** The running session came in over the head unit server's LAN listener, which turns off after it. */
    private val lanSession: Boolean get() = sessionInfo?.lanOneShot == true

    /** What follows the LAN session is decided: nothing later (a session's end, the service's) decides it again. */
    private fun lanSessionSettled() {
        sessionInfo = sessionInfo?.settled()
    }
    private var wakeLock: PowerManager.WakeLock? = null
    private var wirelessJob: Job? = null
    private var carPlay: CarPlayServices? = null
    /** onDestroy ran: a session closing late must not touch this instance any more. */
    private var destroyed = false
    /** The download prompt is shown at most once per service lifetime, until a Google cert arrives. */
    private var certDownloadPrompted = false
    /** Hang-ups in a row during the TLS handshake while a valid Google-issued certificate was offered. */
    private var handshakeHangUps = 0
    /** The head unit of the last wireless connection, the one a certificate download reconnects to. */
    private var lastWirelessAddress: String? = null
    /** Kept in a field: SharedPreferences holds its listeners weakly. */
    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == LinkPrefs.WIRELESS_KEY && !settings.link.wireless) wirelessTurnedOff()
    }
    /** Reconnecting a wireless link that dropped mid-drive ([reconnectWireless]). */
    private var reconnectJob: Job? = null
    /** Reconnect attempts used in the current series ([WirelessReconnect]); 0 when not reconnecting. */
    private var reconnectsUsed = 0
    /** When the dropped link that started the current reconnect series went down (elapsedRealtime). */
    private var reconnectDroppedAt = 0L
    /** The user stopped AARE: nothing reconnects by itself after that. */
    private var userEnded = false
    /** Watches the Bluetooth link of the wireless head unit [watchedAddress], see [watchBluetooth]. */
    private var bluetoothWatch: BroadcastReceiver? = null
    private var watchedAddress: String? = null
    /** When that head unit's Bluetooth last disconnected (elapsedRealtime), null if it didn't. */
    private var bluetoothDownAt: Long? = null
    /** The running wireless session's head unit address and handshake, until it is remembered at service discovery. */
    private var sessionHandshake: Pair<String, WirelessHandshake>? = null
    /** Android may have shown its "connect to device" dialog in the current wireless attempt (set on the connect thread). */
    @Volatile private var wifiDialog = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        certs = CertificateStore(this)
        media = MediaHub(this, scope)
        // No session runs yet: undo a Do Not Disturb left on by a drive that crashed, now rather than at the next drive.
        DrivingMode.recover(this)
        net.prototux.aare.audio.PhoneMute.recover(this)
        // And the car's position left on the phone's location providers.
        PhoneLocationFeed.recover(this)
        // Likewise a Wi-Fi approval a join killed mid-way left on (it covers every AARE request).
        // Off the main thread: binding Shizuku's helper waits for an answer that comes there.
        thread(name = "wifi-approval-recover", isDaemon = true) { ShellWifi.recover(this, DiagAapLog) }
        thread(name = "sound-output-recover", isDaemon = true) { net.prototux.aare.audio.ForcedOutput.recover(this) }
        createChannel()
        settings.registerListener(settingsListener)
        _state.update { it.copy(running = true) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        when (intent?.action) {
            ACTION_USB -> IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)?.let { openUsb(it) }
            ACTION_WIRELESS -> intent.getStringExtra(EXTRA_DEVICE)?.let { connectWireless(it) }
            ACTION_PROBE_WIRELESS -> probeConnectedWireless()
            ACTION_AUDIO_CONSENT -> acceptAudioConsent(intent)
            ACTION_DOWNLOAD_CERT -> downloadCertificate()
            ACTION_STOP -> { stopEverything(); return START_NOT_STICKY }
            ACTION_DISCONNECT -> disconnect()
        }
        applyListeners()
        // Nothing to do: go away (USB attach and the Bluetooth receiver start us again when needed).
        scheduleIdleStop()
        return START_STICKY
    }

    override fun onDestroy() {
        destroyed = true
        settings.unregisterListener(settingsListener)
        // Pending retries and idle checks would run on a dead instance.
        main.removeCallbacksAndMessages(null)
        wirelessJob?.cancel()
        reconnectJob?.cancel()
        unwatchBluetooth()
        usbPermissionReceiver?.let { runCatching { unregisterReceiver(it) } }
        usbPermissionReceiver = null
        usbPermissionPending = null
        // The session closes a moment later (after its bye-bye); forget it first so its onEnded is ignored.
        val s = session
        session = null
        s?.stop()
        // Its teardown would pause the music too, but only after the hub below is gone.
        s?.pauseMediaBeforeRelease()
        // Sessions borrow this hub (ownsMedia = false): only the service can release its browser and listeners.
        media.release()
        net.prototux.aare.mirror.PhoneMirror.release()
        // onEnded is ignored from here on: a LAN session must not leave the network listener on.
        if (lanSession) { lanSessionSettled(); settings.server.headUnitServerLan = false }
        tcpServer?.stop()
        carPlay?.close()
        projection?.stop()
        wakeLock?.takeIf { it.isHeld }?.release()
        scope.cancel()
        _state.value = State()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ transports

    /** Starts or stops the head unit server according to the settings. */
    private fun applyListeners() {
        val lan = settings.server.headUnitServer && settings.server.headUnitServerLan
        val localhost = settings.server.headUnitServer && settings.server.headUnitServerLocalhost
        // A scope option changed (or LAN switched itself off after a session): listen again with it.
        if (tcpServer != null && (tcpServerLan != lan || tcpServerLocalhost != localhost)) { tcpServer?.stop(); tcpServer = null }
        if (settings.server.headUnitServer && tcpServer == null) {
            tcpServerLan = lan
            tcpServerLocalhost = localhost
            tcpServer = runCatching {
                // Unless the user keeps network mode on, a LAN session clears the stored LAN option right away,
                // so a service killed mid-session does not come back listening on the network.
                TcpServer(lan = lan, localhost = localhost) { t ->
                    main.post {
                        // Accepted while onDestroy ran: a session here would hold a wake lock nothing releases.
                        if (destroyed) { t.close(); return@post }
                        // Only asked when this session will start: a refused one must not change the running one's.
                        val lanOneShot = session == null && lan && t !is LocalSocketTransport && settings.server.headUnitServerLanOnce
                        if (lanOneShot) settings.server.headUnitServerLan = false
                        startSession(t, LinkKind.HEAD_UNIT_SERVER, peerKey = "tcp", mirror = settings.server.headUnitServerMirror, lanOneShot = lanOneShot)
                    }
                }.also { it.start() }
            }.onFailure { log("can't listen for the head unit server: ${it.message}") }.getOrNull()
            if (tcpServer != null) log("head unit server listening on @${TcpServer.LOCAL_NAME} (adb)" +
                (if (lan) " and TCP ${TcpServer.PORT} (LAN)" else if (localhost) " and TCP ${TcpServer.PORT} (localhost)" else ""))
        } else if (!settings.server.headUnitServer && tcpServer != null) {
            tcpServer?.stop(); tcpServer = null
        }
    }

    /**
     * Wireless: Bluetooth bootstrap, join the car's Wi-Fi, TCP to its AAP server. Runs in the
     * foreground service because Android only lets foreground apps request Wi-Fi networks.
     */
    private fun connectWireless(address: String, retryWhenNotReady: Boolean = true) {
        if (session != null || wirelessJob?.isActive == true) return
        val adapter = getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter ?: return
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        // Blocked for this car on its "Car quirks" page: never wireless, whatever else says.
        val known = KnownHeadUnits(this)
        val quirks = known.quirks(address)
        if (quirks.wireless == QuirkChoice.OFF) {
            log("wireless: ${known.carName(address) ?: address} is blocked on its Car quirks page, not connecting")
            return
        }
        if (CarProtocols(this).of(address) == CarProtocol.CARPLAY) return connectCarPlay(adapter, device, retryWhenNotReady)
        // Wireless projection doesn't start with head units known not to support it, going by who
        // the head unit said it was last time (vehicles.json `wireless: false`, unless the car's
        // "Car quirks" page allows it); never with one that already worked wirelessly.
        known.skipWireless(address) {
            VehicleOverrides.effective(VehicleOverrides.forHeadUnit(this, it), quirks)?.wireless == false
        }?.let { denied ->
            log("wireless: ${denied.name.ifBlank { address }} doesn't do wireless Android Auto (vehicles.json), not connecting")
            return
        }
        val changingWifi = changingWifi(address)
        if (changingWifi) log("wireless: this car names its Wi-Fi anew each time: waiting for it in a scan, retrying longer while it is connected")
        val name = runCatching { device.name }.getOrNull()
        val handshake = wirelessHandshake(address)
        // One connector for the whole series of attempts below: it keeps what it learnt from one
        // attempt for the next (which head units wait for the phone to ask them to start, an
        // adapter's one quick first try), and the handshake stays the same throughout.
        val connector = wirelessConnector(address, handshake, runCatching { adapter.name }.getOrNull(), changingWifi)
        connectWirelessSeries(device, connector.missingPermissions(), changingWifi, retryWhenNotReady) {
            startSession(connector.connect(device), LinkKind.WIRELESS, peerKey = address, wirelessHandshake = handshake)
        }
    }

    /** As [connectWireless], in the other protocol. */
    private fun connectCarPlay(adapter: android.bluetooth.BluetoothAdapter, device: android.bluetooth.BluetoothDevice, retryWhenNotReady: Boolean) {
        val missing = WirelessConnector(this, DiagAapLog).missingPermissions()
        // Without them not even its services can be offered; the series says what is missing.
        val services = if (missing.isEmpty()) carPlayServices(adapter) else null
        connectWirelessSeries(device, missing, changingWifi = false, retryWhenNotReady) {
            val own = withContext(Dispatchers.IO) { CarPlayStore(this@ProjectionService).phoneAddress(this@ProjectionService, settings) }
                ?: throw WirelessException(getString(R.string.carplay_needs_bluetooth_address))
            val name = runCatching { adapter.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL
            val carPlay = CarPlayWireless(this, DiagAapLog, services!!, CarPlayWireless.Options(name, own) { credentials -> approveWifi(device.address, credentials) })
            val connector = carPlay.connect(adapter, device)
            if (!startSession(connector, certificateName = "", LinkKind.WIRELESS, peerKey = device.address)) connector.close()
        }
    }

    /** The phone's Bluetooth services for CarPlay cars, from the first connection until the service ends: some cars call again by themselves. */
    private fun carPlayServices(adapter: android.bluetooth.BluetoothAdapter): CarPlayServices = carPlay ?: CarPlayServices(adapter, ::logFromAnyThread) { caller ->
        main.post { if (!destroyed && settings.link.wireless && CarProtocols(this).of(caller.address) == CarProtocol.CARPLAY) connectWireless(caller.address) }
    }.also { carPlay = it; it.open() }

    private fun logFromAnyThread(line: String) { main.post { if (!destroyed) log("carplay: $line") } }

    /**
     * One wireless connection, with its retries: [connect] makes it and starts the session. Runs in
     * the foreground service because Android only lets foreground apps request Wi-Fi networks.
     */
    private fun connectWirelessSeries(device: android.bluetooth.BluetoothDevice, missing: List<String>, changingWifi: Boolean, retryWhenNotReady: Boolean, connect: suspend () -> Unit) {
        val address = device.address
        if (missing.isNotEmpty()) {
            log("wireless: missing permissions ${missing.joinToString { it.substringAfterLast('.') }}")
            return
        }
        lastWirelessAddress = address
        log("wireless: connecting to $address")
        _state.update { it.copy(status = getString(R.string.notif_status_connecting_wirelessly)) }
        val awake = connectingWakeLock()
        wirelessJob = scope.launch {
            // Right after the Bluetooth link comes up some cars accept the connection but don't
            // start Android Auto yet (the Mach-E hangs up after a few silent seconds, #74); a
            // little later they do. The retries run in this job, so the service stays up meanwhile.
            var retries = 0
            var restartRedials = 0
            while (true) {
                awake.acquire(CONNECTING_AWAKE_MS)
                wifiDialog = false
                try {
                    connect()
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("wireless: ${e.message}")
                    val step = WirelessRetry.next(WirelessRetry.classify(e, changingWifi, wifiDialog), retries, restartRedials, retryWhenNotReady,
                        hasSession = { session != null },
                        budget = { wirelessRetryBudget(changingWifi) { WirelessConnector.isConnected(device) } },
                        carConnected = { carBluetoothConnected(address) })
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
                            delay(step.waitMs)
                            if (session == null) continue
                            return@launch
                        }
                        is WirelessRetry.Step.GiveUp -> {
                            // The VPN case has its own words: the raw reason (a refused bind) says nothing to the driver.
                            val why = if (step.vpnBlocked) getString(R.string.wireless_error_vpn_blocks_car_wifi) else e.message
                            _state.update { it.copy(status = getString(R.string.notif_status_not_connected), lastError = why) }
                            // No idle stop here, nor on the early returns above, for now: see "Service idle" in docs/decisions.md.
                            return@launch
                        }
                    }
                }
            }
        }.releasing(awake)
    }

    /** The frequencies of the Wi-Fi bands this phone supports, for the bootstrap's (logged only) channel check. */
    private fun phoneWifiFrequencies(): Set<Int>? {
        val wifi = getSystemService(WifiManager::class.java) ?: return null
        return runCatching {
            net.prototux.aare.aap.wireless.WirelessBootstrap.bandFrequencies(
                band24GHz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) wifi.is24GHzBandSupported() else true,
                band5GHz = wifi.is5GHzBandSupported(),
                band6GHz = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifi.is6GHzBandSupported(),
            )
        }.getOrNull()
    }

    /**
     * The connector for a series of wireless attempts. Pass the phone's stable id as the WPP device
     * serial and phone_info.instance_id: strict head units (#46) want the serial in the version
     * response before they send the WifiStartRequest, and Google's receiver library ignores every
     * phone message except pings and version responses until phone_info carries an instance id.
     * The adapter handshake leaves both out. A car associated as a companion device can have its
     * Wi-Fi request approved without Android's dialog ([approveWifi]).
     */
    private fun wirelessConnector(address: String, handshake: WirelessHandshake, phoneName: String?, changingWifi: Boolean = false) =
        WirelessConnector(this, DiagAapLog, WirelessConnector.Options(bootstrap = WirelessBootstrap.Options(
            deviceSerial = settings.link.instanceId, instanceId = settings.link.instanceId, deviceName = phoneName,
            phoneWifiFrequencies = ::phoneWifiFrequencies, handshake = handshake),
            preApproveWifi = { credentials -> approveWifi(address, credentials) }, awaitWifiScan = changingWifi,
            wppTcp = wppTcp(handshake, changingWifi)))

    /**
     * What "Faster wireless reconnect" (opt-in) needs; null when it is off, and for the cars it can't
     * work with: the adapter handshake has its own fixed messages, and a car that names its Wi-Fi anew
     * each time has no network to come back to. A head unit certificate that isn't trusted yet gets
     * the usual Trust prompt; the connection carries on over Bluetooth meanwhile.
     */
    private fun wppTcp(handshake: WirelessHandshake, changingWifi: Boolean): WirelessConnector.WppTcp? {
        if (!settings.link.wppOverTcp || handshake == WirelessHandshake.ADAPTER || changingWifi) return null
        return WirelessConnector.WppTcp(identity = { certs.pick(settings.link.certificateIndex).identity }, pins = PinnedHeadUnits(this),
            onUntrusted = { refusal -> main.post { if (!destroyed) untrustedWpp(refusal) } })
    }

    /**
     * The handshake for a connection to [address] (Wireless compatibility), logged with why when it
     * isn't the standard one. The adapter order is only ever the driver's choice, see [HandshakeChoice].
     */
    private fun wirelessHandshake(address: String): WirelessHandshake {
        val compatibility = settings.link.wirelessCompatibility
        val remembered = settings.link.wirelessHandshakes[address.uppercase()]
        val handshake = HandshakeChoice.pick(compatibility, remembered)
        if (handshake == WirelessHandshake.ADAPTER) {
            val why = if (compatibility == HandshakeChoice.ADAPTER) "set in the settings" else "it worked last time with this car"
            log("wireless: wireless adapter handshake ($why)")
        }
        return handshake
    }

    /**
     * Whether the car at [address] is an aftermarket screen that names its Wi-Fi anew each time
     * (vehicles.json `changingWifi`, or its "Car quirks" page): known before the session from who
     * it said it was last time.
     */
    private fun changingWifi(address: String): Boolean {
        val known = KnownHeadUnits(this)
        return VehicleOverrides.effective(known.get(address)?.let { VehicleOverrides.forHeadUnit(this, it) }, known.quirks(address))
            ?.changingWifi == true
    }

    /**
     * Whether a wireless session to [address] that ended ([linkDropped] says how) should be
     * reconnected, or a reconnect series go on. See [WirelessReconnect].
     */
    @android.annotation.SuppressLint("MissingPermission") // wrapped: without BLUETOOTH_CONNECT it isn't bonded as far as we know
    private fun reconnectWanted(address: String, linkDropped: Boolean): Boolean {
        val bonded = runCatching {
            getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.getRemoteDevice(address)?.bondState ==
                android.bluetooth.BluetoothDevice.BOND_BONDED
        }.getOrDefault(false)
        return WirelessReconnect.shouldReconnect(linkDropped, userEnded, settings.link.wireless, bonded,
            bluetoothDisconnected = WirelessReconnect.bluetoothWentDown(bluetoothDownAt, reconnectDroppedAt))
    }

    /**
     * Reconnects a wireless session whose link dropped mid-drive: one connection attempt (without
     * the "car not ready" retries, which have their own budget) after each growing wait, until a
     * session starts, the budget is spent, the user stops AARE or the car's Bluetooth disconnects.
     * A session that starts ends the series only once it has run for a while: if it drops again
     * soon, its onEnded continues this one.
     */
    private fun reconnectWireless(address: String) {
        reconnectJob?.cancel()
        val awake = connectingWakeLock()
        reconnectJob = scope.launch {
            while (true) {
                awake.acquire(CONNECTING_AWAKE_MS)
                // Checked before each announce and wait too: wireless turned off during an attempt
                // ends the series now, so the idle stop can run, instead of after one more wait.
                if (session == null && !reconnectWanted(address, linkDropped = true)) { endReconnecting("the car went away or wireless was turned off"); return@launch }
                val attempt = reconnectsUsed + 1
                val wait = WirelessReconnect.delayBefore(attempt) ?: break
                reconnectsUsed = attempt
                log("wireless: the link to the car dropped; reconnecting in ${wait / 1000} s ($attempt/${WirelessReconnect.ATTEMPTS})")
                val status = getString(R.string.notif_status_reconnecting, attempt, WirelessReconnect.ATTEMPTS)
                _state.update { it.copy(status = status) }
                updateNotification(status)
                delay(wait)
                if (session == null && !reconnectWanted(address, linkDropped = true)) { endReconnecting("the car went away or wireless was turned off"); return@launch }
                // The disconnect may have come before the watch started: look at the link itself.
                if (session == null && reconnectEndsWithoutBluetooth(changingWifi(address)) { carBluetoothConnected(address) }) {
                    endReconnecting("the car's Bluetooth is not connected"); return@launch
                }
                if (session == null) {
                    connectWireless(address, retryWhenNotReady = false)
                    wirelessJob?.join()
                }
                if (session != null) return@launch
            }
            endReconnecting("no link after ${WirelessReconnect.ATTEMPTS} attempts")
        }.releasing(awake)
    }

    /** Whether the car at [address] has a Bluetooth link now ([WirelessConnector.isConnected]). */
    /**
     * Whether the car's Bluetooth link is up. When Android won't say (no adapter, or a ROM that
     * blocks the hidden call), it counts as up: an unknown answer must not end the reconnects.
     */
    private fun carBluetoothConnected(address: String): Boolean = runCatching {
        getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.getRemoteDevice(address)
    }.getOrNull()?.let(WirelessConnector::connectedOrUnknown) ?: true

    /** Ends a reconnect series (or the watch of a session not reconnected); [why] is logged if there was one. */
    private fun endReconnecting(why: String?) {
        val wasReconnecting = reconnectsUsed > 0
        reconnectJob?.cancel()
        reconnectJob = null
        reconnectsUsed = 0
        if (session == null) unwatchBluetooth()
        if (!wasReconnecting) return
        why?.let { log("wireless: not reconnecting: $it") }
        if (session == null) {
            _state.update { it.copy(status = getString(R.string.notif_status_not_connected)) }
            updateNotification(getString(R.string.notif_status_not_connected))
            scheduleIdleStop()
        }
    }

    /**
     * Notes when [address]'s Bluetooth disconnects, from a session's start until it is no longer
     * reconnected: an ignition off ends the reconnecting at once instead of after its budget.
     */
    private fun watchBluetooth(address: String) {
        unwatchBluetooth()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val device = IntentCompat.getParcelableExtra(intent, android.bluetooth.BluetoothDevice.EXTRA_DEVICE, android.bluetooth.BluetoothDevice::class.java)
                if (destroyed || device?.address?.equals(address, ignoreCase = true) != true) return
                bluetoothDownAt = SystemClock.elapsedRealtime()
                if (reconnectJob?.isActive != true || session != null) return
                // Waiting for the next attempt: stop now. An attempt under way fails by itself, and the next is not made.
                if (wirelessJob?.isActive != true) { endReconnecting("the car's Bluetooth disconnected"); return }
                // A changingWifi screen switched off (ignition off): its attempt would only go through
                // a minute of Bluetooth timeouts, with "reconnecting" up all along. Stop it too.
                if (changingWifi(address)) {
                    log("wireless: the car's Bluetooth disconnected, cancelling the reconnect attempt")
                    wirelessJob?.cancel()
                    endReconnecting("the car's Bluetooth disconnected")
                }
            }
        }
        // Sent by the Bluetooth stack, which is not our uid: exported.
        runCatching {
            ContextCompat.registerReceiver(this, receiver, IntentFilter(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED), ContextCompat.RECEIVER_EXPORTED)
        }.onFailure { log("wireless: can't watch the car's Bluetooth: ${it.message}"); return }
        bluetoothWatch = receiver
        watchedAddress = address
        bluetoothDownAt = null
    }

    private fun unwatchBluetooth() {
        bluetoothWatch?.let { runCatching { unregisterReceiver(it) } }
        bluetoothWatch = null
        watchedAddress = null
        bluetoothDownAt = null
    }

    /**
     * Before the car's Wi-Fi request (on the connect thread): for a car associated as a companion
     * device, have the request approved without Android's dialog where that's possible. Null: Android
     * decides as usual. Notes in [wifiDialog] whether Android may ask the driver.
     */
    private fun approveWifi(address: String, credentials: WifiCredentials): AutoCloseable? {
        wifiDialog = true
        val associated = CarCompanion.addresses(this)
        if (associated.isEmpty()) return null
        return when (WifiApproval.way(associated, address, credentials.bssid, settings.link.companionWifiShizuku, Privileged.now(this).wifiApproval)) {
            WifiApproval.Way.COMPANION -> { log("wireless: the car's access point is an associated device: Android approves it by itself"); wifiDialog = false; null }
            WifiApproval.Way.SHIZUKU -> ShellWifi.approve(this, DiagAapLog)?.also { wifiDialog = false }
            WifiApproval.Way.DIALOG -> null
        }
    }

    /**
     * The car was already connected over Bluetooth when AARE opened, so the ACL-connect broadcast
     * that normally starts wireless never fired (#56). Find a connected wireless head unit and
     * start the flow. No-op (with a clear log) if a session is up or nothing is connected.
     */
    private fun probeConnectedWireless() {
        if (!settings.link.wireless || wirelessJob?.isActive == true) { scheduleIdleStop(); return }
        if (session != null) { log("wireless: already connected; unplug USB first to connect wirelessly"); scheduleIdleStop(); return }
        val connector = WirelessConnector(this, DiagAapLog)
        if (connector.missingPermissions().isNotEmpty()) { scheduleIdleStop(); return }
        val device = runCatching { connector.findConnectedHeadUnits() }.getOrDefault(emptyList()).firstOrNull()
        if (device == null) {
            log("wireless: no Android Auto car connected over Bluetooth to probe")
            scheduleIdleStop()
            return
        }
        log("wireless: ${device.address} already connected over Bluetooth, connecting")
        connectWireless(device.address)
    }

    /**
     * The user turned wireless off: a wireless session ends now (USB and head unit server sessions
     * stay), and so does a wireless connection on its way.
     */
    private fun wirelessTurnedOff() {
        // A reconnect series waiting between attempts stops now, not after its wait.
        if (reconnectJob?.isActive == true && session == null) endReconnecting("wireless was turned off")
        if (wirelessJob?.isActive == true) {
            log("wireless: turned off, cancelling the connection")
            wirelessJob?.cancel()
            if (session == null) _state.update { it.copy(status = getString(R.string.notif_status_not_connected)) }
            scheduleIdleStop()
        }
        val s = session?.takeIf { sessionInfo?.kind?.endedByWirelessOff == true } ?: return
        log("wireless: turned off, ending the wireless session")
        s.stopWirelessDisabled()
    }

    /** Stops the service in 3 s if nothing keeps it by then ([ServiceIdle]). */
    private fun scheduleIdleStop() {
        main.postDelayed({ if (idle()) stopEverything() }, 3_000)
    }

    private fun openUsb(accessory: UsbAccessory, retryOpen: Boolean = true) {
        // A head unit back after a drop is announced twice (its re-attach, and our wait for it).
        session?.let { current ->
            if (usbReplaces(current)) {
                // Before the open, not after: Android lets only one holder open the accessory.
                log("replacing a USB link that never reached the head unit")
                dropSilentSession(current)
            } else if (UsbReattach.same(usbAccessory, accessory)) {
                log("USB: already connected to this head unit")
                return
            }
        }
        usbAccessory = accessory
        val usb = getSystemService(UsbManager::class.java)
        // Some phones (Samsung) don't grant the permission with USB_ACCESSORY_ATTACHED: opening
        // then fails with "User has not given permission to accessory". Ask, and open once granted.
        if (!usb.hasPermission(accessory)) {
            requestUsbPermission(usb, accessory)
            return
        }
        val transport = runCatching { UsbAccessoryTransport(usb, accessory) }.getOrElse { e ->
            // Opening right after the attach can fail; one more try after 500 ms works.
            if (retryOpen) {
                log("USB: ${e.message}; trying again in 500 ms")
                main.postDelayed({
                    if (session == null && UsbReattach.same(usbAccessory, accessory)) openUsb(accessory, retryOpen = false)
                }, 500)
            } else {
                log("USB: ${e.message}")
                // Nothing opens this accessory again: forget it and let the service go.
                if (UsbReattach.same(usbAccessory, accessory)) {
                    usbAccessory = null
                    usbRetries = 0
                }
                scheduleIdleStop()
            }
            return
        }
        startSession(transport, LinkKind.USB, peerKey = usbPeerKey(accessory))
    }

    /** Whether a new USB link takes over from [current], the running session ([replacesSession]). */
    private fun usbReplaces(current: CarSession): Boolean =
        replacesSession(LinkKind.USB, sessionInfo?.kind, current.reachedHeadUnit, SystemClock.elapsedRealtime() - sessionStart)

    /** Ends [old], which the head unit never answered, to make room for a new link; its onEnded is ignored. */
    private fun dropSilentSession(old: CarSession) {
        session = null
        old.stop()
        releaseWakeLock()
        // The new link may still have to ask for the USB permission, or fail to open.
        _state.update { it.copy(connected = false, status = getString(R.string.notif_status_not_connected)) }
        updateNotification(getString(R.string.notif_status_not_connected))
    }

    /**
     * Shows the system USB permission dialog for [accessory]; [openUsb] runs again when granted.
     * The PendingIntent is explicit (our package) and mutable: the system adds
     * EXTRA_PERMISSION_GRANTED and EXTRA_ACCESSORY to it.
     */
    private fun requestUsbPermission(usb: UsbManager, accessory: UsbAccessory) {
        if (UsbReattach.same(usbPermissionPending, accessory)) return // dialog already showing
        usbPermissionPending = accessory
        if (usbPermissionReceiver == null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.action != ACTION_USB_PERMISSION || destroyed) return
                    val acc = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
                        ?: usbPermissionPending
                    usbPermissionPending = null
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) ||
                        (acc != null && getSystemService(UsbManager::class.java).hasPermission(acc))
                    if (granted && acc != null) {
                        log("USB: permission granted")
                        if (session == null) openUsb(acc)
                    } else {
                        log("USB: permission denied")
                        usbAccessory = null
                        usbRetries = 0
                        scheduleIdleStop()
                    }
                }
            }
            ContextCompat.registerReceiver(this, receiver, IntentFilter(ACTION_USB_PERMISSION), ContextCompat.RECEIVER_NOT_EXPORTED)
            usbPermissionReceiver = receiver
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        val pi = PendingIntent.getBroadcast(this, 0, Intent(ACTION_USB_PERMISSION).setPackage(packageName), flags)
        log("USB: asking for permission to use the accessory")
        runCatching { usb.requestPermission(accessory, pi) }.onFailure {
            log("USB: permission request failed: ${it.message}")
            usbPermissionPending = null
            scheduleIdleStop()
            return
        }
        // Not answered (dialog dismissed without a broadcast): stop waiting after a while.
        main.postDelayed({
            if (UsbReattach.same(usbPermissionPending, accessory)) { usbPermissionPending = null; scheduleIdleStop() }
        }, 120_000)
    }

    /** What a trusted certificate is keyed on for USB: see [UsbPeerKey]. */
    private fun usbPeerKey(accessory: UsbAccessory) =
        UsbPeerKey.of(accessory.manufacturer, accessory.model, runCatching { accessory.serial }.getOrNull())

    /**
     * [kind] says what follows from the link: see [LinkKind].
     * [mirror]: whether the car may be offered the phone screen (the developer TCP server only if opted in).
     * [lanOneShot]: see [SessionInfo.lanOneShot].
     */
    private fun startSession(
        transport: Transport, kind: LinkKind, peerKey: String, mirror: Boolean = true,
        wirelessHandshake: WirelessHandshake? = null, lanOneShot: Boolean = false,
    ) {
        val cert = certs.pick(settings.link.certificateIndex)
        val connector = AapConnector(this, settings, transport, cert.identity, wireless = kind.notUsb, peerKey = peerKey,
            trustOnFirstUse = kind.trustOnFirstUse, echoHeadUnitVersion = wirelessHandshake == WirelessHandshake.ADAPTER)
        if (!startSession(connector, cert.name, kind, peerKey, mirror, wirelessHandshake, lanOneShot)) transport.close()
    }

    /** Starts a session over [connector], in whatever protocol it speaks. False when there can't be one now: then it's the caller's to close. */
    private fun startSession(
        connector: CarConnector, /** Empty where the protocol has none. */ certificateName: String, kind: LinkKind, peerKey: String, mirror: Boolean = true,
        wirelessHandshake: WirelessHandshake? = null, lanOneShot: Boolean = false,
    ): Boolean {
        if (destroyed) return false
        if (session != null) {
            log("already connected; refusing ${connector.name}")
            return false
        }
        userEnded = false
        // A wireless head unit's Bluetooth link, watched so a drop later can tell an ignition off.
        if (kind.watchesBluetooth(peerKey, android.bluetooth.BluetoothAdapter::checkBluetoothAddress)) watchBluetooth(peerKey) else unwatchBluetooth()
        sessionHandshake = wirelessHandshake?.let { peerKey to it }
        log("connecting ${connector.name}" + if (certificateName.isEmpty()) "" else " with certificate \"$certificateName\"")
        acquireWakeLock()
        sessionInfo = SessionInfo(kind, peerKey, startedAt = SystemClock.elapsedRealtime(), certificateName = certificateName, lanOneShot = lanOneShot)
        val s = CarSession(
            context = this, connector = connector, settings = settings, media = media, projection = { projection },
            wireless = kind.notUsb, peerKey = peerKey, listener = sessionListener, mirror = mirror,
        )
        session = s
        _state.update { it.copy(connected = true, transport = connector.name, certificate = certificateName, lastError = null) }
        s.start()
        startLocationBridge()
        // An update or a restart took the screen-capture consent with the service: take it back now if
        // Android gives it without asking. Android may refuse the start from the background (a car
        // that isn't associated as a companion device, USB): then opening AARE takes it back.
        net.prototux.aare.audio.CaptureConsentActivity.takeBackIfSilent(this, projection != null, "car connected")
        return true
    }

    /**
     * Has Shizuku or root start [LocationBridgeService] (#424): a drive started from the background
     * has no while-in-use location for car apps to inherit. It ends itself with the session. One
     * line in the log either way.
     */
    private fun startLocationBridge() {
        thread(name = "location-bridge", isDaemon = true) {
            val permission = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val decision = bridgeStart(settings.driving.locationForCarApps, Privileged.now(this).locationBridge, permission)
            val line = when {
                decision != BridgeStart.START -> "location for car apps: not started, ${decision.why}"
                AppLauncher.startLocationBridge(this) -> "location for car apps: started through Shizuku or root"
                else -> "location for car apps: Shizuku or root couldn't start it"
            }
            main.post { log(line) }
        }
    }

    private val sessionListener = object : CarSession.Listener {
        override fun onStatus(session: CarSession, status: String) {
            log(status)
            // The wireless handshake got this far: start with it next time (Wireless compatibility: Auto).
            sessionHandshake?.takeIf { session.reachedServiceDiscovery && this@ProjectionService.session === session }?.let { (address, handshake) ->
                sessionHandshake = null
                settings.link.rememberWirelessHandshake(address, handshake)
            }
            // A head unit name comes with service discovery, after the phone accepted the head unit's
            // certificate: nothing is left to trust, but for a WPP-over-TCP certificate refused before this session.
            _state.update { it.copy(status = status, headUnit = session.headUnitName, video = session.videoDescription,
                pendingTrust = it.pendingTrust.takeIf { p -> session.headUnitName.isBlank() || p?.peerKey?.startsWith(WirelessConnector.WPP_PIN_PREFIX) == true }) }
            updateNotification(status)
        }

        override fun onEnded(session: CarSession, end: LinkEnd) {
            if (destroyed || this@ProjectionService.session !== session) return
            val certificateRefusal = end.phoneRefused
            val pinRefusal = end.untrusted
            this@ProjectionService.session = null
            if (lanSession && pinRefusal != null && tcpServerLan) {
                // Refused at the handshake, before any car screen: keep listening so it can reconnect after Trust.
                lanVersionDrops = 0
                lanSessionSettled()
                settings.server.headUnitServerLan = true
            } else if (lanSession && tcpServerLan && end.during == LinkStage.ANSWERING && lanVersionDrops < LAN_VERSION_DROP_RETRIES) {
                // The head unit's own first try often drops before it even sends a version request (its
                // screen wasn't ready yet): nothing about this attempt was actually tried, so the real
                // attempt is still ahead. Keep listening instead of spending the one-shot listener on a
                // connection the head unit itself abandoned. Bounded: a head unit that keeps dropping
                // before the version exchange still loses the listener eventually.
                lanVersionDrops++
                lanSessionSettled()
                settings.server.headUnitServerLan = true
                log("head unit server: LAN session closed before the version exchange ($lanVersionDrops/$LAN_VERSION_DROP_RETRIES); keeping LAN access on")
            } else if (lanSession) {
                // Listening on the network is for one session at a time: switch it off again.
                lanVersionDrops = 0
                lanSessionSettled()
                settings.server.headUnitServerLan = false
                log("head unit server: LAN access switched off after the session")
                applyListeners()
            }
            // A changed certificate gets the same Trust prompt as a new head unit, saying it changed.
            val why = when {
                pinRefusal?.changed == true -> getString(R.string.notif_cert_changed_message)
                pinRefusal != null -> getString(R.string.notif_cert_untrusted_message)
                // The car judges the certificate's dates by its own clock, which is often wrong.
                certificateRefusal?.notYetValid == true -> getString(R.string.notif_cert_not_yet_valid_message)
                certificateRefusal?.expired == true -> getString(R.string.notif_cert_expired_message)
                else -> end.reason
            }
            pinRefusal?.let { notifyUntrusted(it) }
            val datesRefused = certificateRefusal?.notYetValid == true || certificateRefusal?.expired == true
            if (datesRefused) certNotice(getString(R.string.notif_cert_dates_title), why, retry = false)
            if (certificateRefusal == null) handshakeHangUps = 0
            val hangUpOnly = certificateRefusal != null && keepAfterHangUp(certificateRefusal)
            if (hangUpOnly) {
                log("head unit ${certificateRefusal}; offering \"${_state.value.certificate}\" again, as every head unit " +
                    "accepts a valid Google-issued certificate: this looks like a dropped link, not a refusal")
            } else if (certificateRefusal != null) {
                // Offer the next certificate next time: strict head units only accept Google-issued ones.
                handshakeHangUps = 0
                settings.link.certificateIndex = settings.link.certificateIndex + 1
                log("head unit ${certificateRefusal}; next connection offers \"${certs.pick(settings.link.certificateIndex).name}\"")
                // Strict head units accept only a Google-issued certificate. If we don't have one yet,
                // offer to fetch it, so the user needn't open Advanced before connecting.
                // Not when the car refused the dates: its clock is the likelier problem, and that notice says so.
                if (!datesRefused && !certs.hasGoogleCertificate() && !certDownloadPrompted) {
                    certDownloadPrompted = true
                    certNotice(getString(R.string.notif_cert_download_title), getString(R.string.notif_cert_download_message), retry = true)
                }
            }
            pinRefusal?.let { log("head unit ${ProtocolTrace.peer(it.peerKey)} showed certificate SHA-256 ${it.fingerprint}") }
            log("disconnected: $why")
            _state.update { it.copy(connected = false, status = getString(R.string.notif_status_not_connected), video = "", lastError = why.takeIf { r -> "stopped" !in r && "ended" !in r },
                // A later attempt that fails otherwise (USB retries every few seconds) keeps the Trust button.
                pendingTrust = pinRefusal ?: it.pendingTrust) }
            updateNotification(getString(R.string.notif_status_not_connected))
            // After a drive is when a phone without the app open learns its certificate is about to expire.
            CertificateUpdates.refresh(this@ProjectionService)
            watchedAddress?.let { address ->
                reconnectsUsed = WirelessReconnect.usedAfter(SystemClock.elapsedRealtime() - sessionStart,
                    onCarScreen = end.during == LinkStage.RUNNING, used = reconnectsUsed)
                val dropped = WirelessReconnect.linkDropped(end.error, goodbye = end.carSaidGoodbye,
                    refused = end.carRefused || certificateRefusal != null && !hangUpOnly)
                if (dropped && reconnectsUsed == 0) reconnectDroppedAt = SystemClock.elapsedRealtime()
                if (reconnectWanted(address, dropped)) reconnectWireless(address) else if (reconnectJob?.isActive != true) endReconnecting(null)
            }
            // Not before a reconnect series holds its own: the phone could fall asleep in between.
            releaseWakeLock()
            // A USB link that dropped while still plugged in usually comes back: retry a few times.
            // Not a refused certificate: it would be refused again until the user trusts it.
            // The budget counts drops in a row, not per plug-in: a head unit that drops each link at once is not retried forever.
            // Nor does a long wait for a silent head unit count as a session that worked.
            if (session.reachedServiceDiscovery && SystemClock.elapsedRealtime() - sessionStart > USB_RETRY_RESET_MS) usbRetries = 0
            val acc = usbAccessory
            if (acc != null && pinRefusal == null && usbRetries++ < USB_RETRIES) {
                awaitUsbHeadUnit(UsbReattach.id(acc))
            } else {
                usbAccessory = null
                usbRetries = 0
                scheduleIdleStop()
            }
        }
    }

    /**
     * Whether to offer the same certificate again after [refusal]: a head unit that only hung up
     * during the TLS handshake while it was offered a valid Google-issued certificate (which every
     * head unit accepts) more likely lost the link, e.g. the cable was replugged at that moment,
     * than refused it. Once only: a second hang-up in a row moves on, so a head unit that does
     * refuse that certificate silently still gets the next one.
     */
    private fun keepAfterHangUp(refusal: PhoneRefused): Boolean {
        if (refusal.explicit) return false
        val offered = certs.entries().firstOrNull { it.name == sessionInfo?.certificateName } ?: return false
        if (!offered.isGoogleIssued || !offered.notAfter.after(java.util.Date())) return false
        return handshakeHangUps++ == 0
    }

    /** Waits for the head unit of a dropped USB link to come back, then reconnects (see [UsbReattach.next]). */
    private fun awaitUsbHeadUnit(wanted: UsbReattach.Id) {
        usbWait?.let(main::removeCallbacks)
        val since = SystemClock.elapsedRealtime()
        val look = object : Runnable {
            override fun run() {
                if (usbWait !== this) return
                if (destroyed || session != null) { usbWait = null; return }
                val usb = getSystemService(UsbManager::class.java)
                val back = runCatching { usb.accessoryList?.firstOrNull { UsbReattach.id(it) == wanted } }.getOrNull()
                val permitted = back != null && runCatching { usb.hasPermission(back) }.getOrDefault(false)
                val waited = SystemClock.elapsedRealtime() - since
                when (UsbReattach.next(back != null, permitted, waited)) {
                    UsbReattach.Step.WAIT -> main.postDelayed(this, UsbReattach.LOOK_EVERY_MS)
                    UsbReattach.Step.OPEN, UsbReattach.Step.ASK -> {
                        usbWait = null
                        log("USB: head unit back after $waited ms${if (permitted) "" else ", without the USB permission"}")
                        openUsb(back!!) // asks for the permission when it's missing
                    }
                    UsbReattach.Step.GIVE_UP -> {
                        usbWait = null
                        log("USB: head unit not back after $waited ms")
                        usbAccessory = null
                        usbRetries = 0
                        scheduleIdleStop()
                    }
                }
            }
        }
        usbWait = look
        main.postDelayed(look, UsbReattach.FIRST_LOOK_MS)
    }

    // ------------------------------------------------------------------ audio capture consent

    private fun acceptAudioConsent(intent: Intent) {
        val code = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val data = IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent::class.java) ?: return
        // The service must be a media-projection foreground service before taking the token.
        goForeground(mediaProjection = true)
        val mpm = getSystemService(MediaProjectionManager::class.java)
        projection?.stop()
        val granted = runCatching { mpm.getMediaProjection(code, data) }.onFailure { log("audio capture: ${it.message}") }.getOrNull()
        projection = granted
        granted?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                // The consent given again stops the one before, and its stop arrives after the new one is in
                // place: only this consent's own end counts, or the new one would be dropped with it.
                if (projection !== granted) return
                projection = null
                net.prototux.aare.mirror.PhoneMirror.release()
                _state.update { it.copy(audioCapture = false) }
                log("car audio: screen-capture consent stopped")
                session?.onCaptureConsentChanged()
                if (destroyed) return
                updateNotification(_state.value.status)
                // The consent was what kept an unconnected service alive.
                scheduleIdleStop()
            }
        }, main)
        _state.update { it.copy(audioCapture = projection != null) }
        log(if (projection != null) "car audio enabled" else "car audio not enabled")
        // A car may already be connected, its audio channels set up without the consent.
        session?.onCaptureConsentChanged()
        updateNotification(_state.value.status)
    }

    // ------------------------------------------------------------------ foreground, notification

    private fun goForeground(mediaProjection: Boolean = projection != null) {
        var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (mediaProjection) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        fun start(t: Int) {
            // Service types arrived in Android 10.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(NOTIFICATION_ID, notification(_state.value.status), t)
            else startForeground(NOTIFICATION_ID, notification(_state.value.status))
        }
        // Car apps listen through the phone's mic (voice search) with the screen off: since
        // Android 11 that needs the microphone type, which Android 14 refuses when we were
        // started from the background (USB, Bluetooth); then run without it.
        val mic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        // Navigation apps read location with the screen off the same way: they are bound with
        // BIND_INCLUDE_CAPABILITIES, so they only get location while locked if this service has the
        // location type (Android Auto's host has it). Without it their location requests go inactive
        // once the phone locks: the map stops following the car, or stays black when the app was
        // never opened on the phone. Needs AARE's own location permission (already used for car GPS).
        // The location type is from Android 10, unlike the microphone one.
        val location = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)
        val micType = if (mic) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        val locationType = if (location) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        // Android 14 refuses either extra type when we were started from the background (USB,
        // Bluetooth), the location one unless the user allowed AARE's location all the time: try
        // with both, then each, then neither.
        val attempts = listOf(types or micType or locationType, types or micType, types or locationType, types).distinct()
        runCatching {
            var last: Throwable? = null
            for (t in attempts) {
                val ok = runCatching { start(t) }.onFailure { last = it }.isSuccess
                if (ok) {
                    if (location && t and locationType == 0) {
                        Log.i(TAG, "no location foreground type: ${last?.message}")
                        log("navigation apps lose the position once the phone locks: car apps that only have the location " +
                            "while in use need Location for car apps (Shizuku or root) or AARE opened once on the phone")
                    }
                    if (mic && t and micType == 0) Log.i(TAG, "no microphone foreground type: ${last?.message}")
                    return@runCatching
                }
            }
            throw last ?: IllegalStateException("startForeground failed")
        }
            .onFailure { Log.w(TAG, "startForeground", it); log("can't run in the foreground: ${it.message}") }
    }

    private fun createChannel() = ensureChannel(this)

    private fun notification(text: String): Notification =
        foregroundNotification(this, text, keepingConsent = session == null && projection != null, connected = session != null)

    /**
     * Asks the user to trust a head unit certificate the phone refused; they reconnect after.
     * Open-source and Google's desktop head units ship certificates whose private keys are
     * public: once trusted, anyone holding that key can pose as that head unit (notif_trust_warning).
     */
    private fun notifyUntrusted(refusal: UntrustedCar) {
        val trust = PendingIntent.getBroadcast(this, TrustReceiver.NOTIFICATION_ID,
            Intent(this, TrustReceiver::class.java)
                .putExtra(TrustReceiver.EXTRA_PEER_KEY, refusal.peerKey)
                .putExtra(TrustReceiver.EXTRA_SHA256, refusal.fingerprint),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = getString(R.string.notif_untrusted_message, refusal.fingerprint.take(16), getString(R.string.notif_trust_warning))
        getSystemService(NotificationManager::class.java).notify(TrustReceiver.NOTIFICATION_ID, notificationBuilder(this)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (refusal.changed) getString(R.string.notif_cert_changed_title) else getString(R.string.notif_new_head_unit_title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.notif_action_trust), trust).build())
            .build())
    }

    /**
     * WPP over TCP refused the head unit's certificate (new or changed): the same Trust prompt as for
     * AAP. The connection goes on over Bluetooth; once trusted, the next one uses TCP.
     */
    private fun untrustedWpp(refusal: UntrustedCar) {
        log("wireless: the head unit showed a setup certificate that isn't trusted yet: SHA-256 ${refusal.fingerprint}")
        notifyUntrusted(refusal)
        _state.update { it.copy(pendingTrust = refusal) }
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(text))
    }

    /**
     * The certificate-download prompt and its progress/result. [retry] adds a Download action, for
     * the first offer and after a failed attempt; the progress and success notices are plain.
     */
    private fun certNotice(title: String, text: String, retry: Boolean) {
        val builder = notificationBuilder(this)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(!retry)
        if (retry) {
            val download = PendingIntent.getService(this, CERT_DOWNLOAD_NOTIFICATION_ID,
                Intent(this, ProjectionService::class.java).setAction(ACTION_DOWNLOAD_CERT),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            builder.addAction(Notification.Action.Builder(null, getString(R.string.notif_action_download_cert), download).build())
        }
        getSystemService(NotificationManager::class.java).notify(CERT_DOWNLOAD_NOTIFICATION_ID, builder.build())
    }

    /**
     * Fetches Android Auto's certificate (the Advanced > Download certificate action, from a
     * notification), adds it to the store and offers it on the next connection, so the user can
     * just reconnect. Runs off the main thread; the notification tracks progress and the result.
     */
    private fun downloadCertificate() {
        certNotice(getString(R.string.app_name), getString(R.string.notif_cert_download_progress), retry = false)
        certDownloads++
        Thread {
            val result = runCatching {
                certs.importDownloaded(CertificateDownload.fetch())
            }
            main.post {
                certDownloads--
                if (destroyed) return@post
                // The download was what kept an unconnected service alive (a reconnect started below keeps it on).
                scheduleIdleStop()
                result.onSuccess { entry ->
                    // Offer the downloaded certificate first on the next connection.
                    settings.link.certificateIndex = certs.indexOf(entry.name)
                    certDownloadPrompted = false
                    CertificateUpdates.refresh(this@ProjectionService)
                    val address = lastWirelessAddress
                    if (reconnectsAfterCertificateDownload(sessionInfo?.kind, settings.link.wireless) && address != null && session == null) {
                        // Wireless can reconnect itself over the still-bonded Bluetooth link.
                        certNotice(getString(R.string.notif_cert_download_ready_title),
                            getString(R.string.notif_cert_download_reconnecting), retry = false)
                        log("downloaded Android Auto's certificate \"${entry.name}\"; reconnecting wirelessly")
                        connectWireless(address)
                    } else {
                        // USB (and anything else): the user reconnects, which re-triggers the flow.
                        certNotice(getString(R.string.notif_cert_download_ready_title),
                            getString(R.string.notif_cert_download_ready_message), retry = false)
                        log("downloaded Android Auto's certificate \"${entry.name}\"; reconnect to use it")
                    }
                }.onFailure { e ->
                    certNotice(getString(R.string.notif_cert_download_title),
                        getString(R.string.notif_cert_download_failed, e.message ?: e.toString()), retry = true)
                    log("certificate download failed: ${e.message}")
                }
            }
        }.start()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aare:projection").apply {
            setReferenceCounted(false)
            acquire(12 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
    }

    /**
     * Keeps the phone awake while a wireless link is made or made again: unplugged and with the
     * screen off it may otherwise sleep through the wait before a try, or through the handshake (a
     * foreground service alone doesn't keep it awake). One per job ([releasing]), taken anew for
     * each try and never longer than [CONNECTING_AWAKE_MS].
     */
    private fun connectingWakeLock(): PowerManager.WakeLock = getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aare:connecting").apply { setReferenceCounted(false) }

    /** Releases [lock] when this job is over, however it ends. */
    private fun Job.releasing(lock: PowerManager.WakeLock): Job = apply {
        invokeOnCompletion { if (lock.isHeld) lock.release() }
    }

    /** Nothing to keep the service for ([ServiceIdle.keepAlive]). */
    private fun idle() = !ServiceIdle.keepAlive(idleSnapshot())

    private fun idleSnapshot() = ServiceIdle.Snapshot(
        hasSession = session != null,
        usbPermissionPending = usbPermissionPending != null,
        usbWaiting = usbWait != null,
        serverListening = tcpServer != null,
        wirelessConnecting = wirelessJob?.isActive == true,
        reconnecting = reconnectJob?.isActive == true,
        consentHeld = projection != null,
        certDownloading = certDownloads > 0,
    )

    /**
     * Ends the car connection but keeps the service while it holds the screen-capture consent, so
     * the next drive has car audio without asking again. Waiting costs next to nothing: no wakelock
     * and no capture outside a session. Without the consent the service goes away as usual.
     */
    private fun disconnect() {
        // No USB reconnect or wireless reconnect after this.
        usbWait?.let(main::removeCallbacks); usbWait = null
        usbAccessory = null
        usbRetries = 0
        userEnded = true
        endReconnecting(null)
        wirelessJob?.cancel()
        if (session != null) log(if (projection != null) "disconnected by the user; keeping the screen-capture consent" else "disconnected by the user")
        session?.stop()
    }

    private fun stopEverything() {
        // No USB reconnect after this: the session's onEnded may come after the stop.
        usbWait?.let(main::removeCallbacks); usbWait = null
        usbAccessory = null
        usbRetries = 0
        // Nor a wireless reconnect: the user ended it.
        userEnded = true
        endReconnecting(null)
        session?.stop()
        tcpServer?.stop(); tcpServer = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun log(line: String) = DiagLog.add(line)

    companion object {
        private const val TAG = "AareService"
        internal const val CHANNEL = "connection"
        private const val CHANNEL_WAITING = "waiting"
        /** The ongoing notification's, shared by [LocationBridgeService]. */
        internal const val NOTIFICATION_ID = 1
        // 2 = wireless re-connect, 3 = trust prompt (TrustReceiver); 4 = certificate download prompt.
        private const val CERT_DOWNLOAD_NOTIFICATION_ID = 4
        /** Reconnects in a row after a dropped USB link: slow head units restart their USB more than once while they start up. */
        private const val USB_RETRIES = 5
        /** A USB session that lasted this long had recovered: its drop starts a new retry budget. */
        private const val USB_RETRY_RESET_MS = 60_000L
        /** Wireless attempts after a car that wasn't ready yet, each after its wait ([WirelessRetry.WAITS_MS]). */
        internal const val WIRELESS_RETRIES = 3
        /** The same for a `changingWifi` screen that stays connected over Bluetooth: about three minutes in all. */
        internal const val WIRELESS_RETRIES_WHILE_CONNECTED = 10
        /** How long one wireless try, with the wait before or after it, may keep the phone awake: longer than the slowest one. */
        internal const val CONNECTING_AWAKE_MS = 5 * 60_000L
        /** LAN sessions kept listening after dropping before the version exchange, before giving up on it. */
        private const val LAN_VERSION_DROP_RETRIES = 2
        const val ACTION_USB = "net.prototux.aare.USB"
        const val ACTION_USB_PERMISSION = "net.prototux.aare.USB_PERMISSION"
        const val ACTION_IDLE = "net.prototux.aare.IDLE"
        const val ACTION_STOP = "net.prototux.aare.STOP"
        const val ACTION_DISCONNECT = "net.prototux.aare.DISCONNECT"
        const val ACTION_DOWNLOAD_CERT = "net.prototux.aare.DOWNLOAD_CERT"
        const val ACTION_WIRELESS = "net.prototux.aare.WIRELESS"
        const val ACTION_PROBE_WIRELESS = "net.prototux.aare.PROBE_WIRELESS"
        const val EXTRA_DEVICE = "device"
        const val ACTION_AUDIO_CONSENT = "net.prototux.aare.AUDIO_CONSENT"
        const val EXTRA_RESULT_CODE = "code"
        const val EXTRA_RESULT_DATA = "data"

        private val _state = MutableStateFlow(State())
        val state: StateFlow<State> = _state

        /**
         * Trusts a refused head unit certificate, from the notification's Trust action or the app's
         * Trust button; the next connection to that head unit goes through.
         */
        fun trust(context: Context, peerKey: String, sha256: String) {
            PinnedHeadUnits(context).add(peerKey, sha256)
            context.getSystemService(NotificationManager::class.java).cancel(TrustReceiver.NOTIFICATION_ID)
            _state.update { s -> s.copy(pendingTrust = null, lastError = s.lastError.takeIf { s.pendingTrust == null }) }
        }

        /**
         * Opening the app: an Android Auto accessory may already be attached without the USB
         * permission (Samsung). Hand it to the service, which asks for the permission and connects.
         */
        fun probeUsb(context: Context) {
            if (_state.value.connected) return
            startUsb(context, attachedHeadUnit(context) ?: return)
        }

        /** The head unit plugged in now, if Android lists one (the USB permission may be missing). */
        fun attachedHeadUnit(context: Context): UsbAccessory? {
            val usb = context.getSystemService(UsbManager::class.java) ?: return null
            return runCatching { usb.accessoryList }.getOrNull()?.firstOrNull { UsbAccessoryTransport.isAndroidAuto(it) }
        }

        fun startUsb(context: Context, accessory: UsbAccessory) {
            ContextCompat.startForegroundService(context, Intent(context, ProjectionService::class.java).setAction(ACTION_USB)
                .putExtra(UsbManager.EXTRA_ACCESSORY, accessory))
        }

        /** (Re)applies the listening settings: starts the service if something should listen. */
        fun startIdleIfEnabled(context: Context) {
            val s = Settings(context)
            if (s.server.headUnitServer || _state.value.running) {
                ContextCompat.startForegroundService(context, Intent(context, ProjectionService::class.java).setAction(ACTION_IDLE))
            }
        }

        /**
         * A wireless head unit appeared. Starting a foreground service from the background can be
         * refused; then a notification lets the driver start it with one tap.
         */
        /** Try to connect to a car already on Bluetooth (#56): opening AARE, or enabling wireless. */
        fun probeWireless(context: Context) {
            if (!Settings(context).link.wireless) return
            ContextCompat.startForegroundService(context, Intent(context, ProjectionService::class.java).setAction(ACTION_PROBE_WIRELESS))
        }

        fun startWireless(context: Context, address: String) {
            val intent = Intent(context, ProjectionService::class.java).setAction(ACTION_WIRELESS).putExtra(EXTRA_DEVICE, address)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // Only Android 8 and newer keep a service from starting in the background.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) { Log.w(TAG, "can't start", e); return }
                Log.w(TAG, "can't start from background, asking the user", e)
                DiagLog.add("wireless: Android didn't let AARE start in the background; tap the notification to connect")
                ensureChannel(context)
                val pi = PendingIntent.getForegroundService(context, 2, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                context.getSystemService(NotificationManager::class.java).notify(2, notificationBuilder(context).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(context.getString(R.string.notif_car_nearby_title)).setContentText(context.getString(R.string.notif_car_nearby_text)).setContentIntent(pi).setAutoCancel(true).build())
            }
        }

        fun giveAudioConsent(context: Context, resultCode: Int, data: Intent) {
            ContextCompat.startForegroundService(context, Intent(context, ProjectionService::class.java).setAction(ACTION_AUDIO_CONSENT)
                .putExtra(EXTRA_RESULT_CODE, resultCode).putExtra(EXTRA_RESULT_DATA, data))
        }

        /** Ends the car connection, keeping the screen-capture consent. */
        fun disconnect(context: Context) {
            context.startService(Intent(context, ProjectionService::class.java).setAction(ACTION_DISCONNECT))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ProjectionService::class.java).setAction(ACTION_STOP))
        }

        /**
         * The service's ongoing notification showing [text]. [keepingConsent]: no car, only a
         * screen-capture consent kept, which lives as long as the service: it says why it stays.
         * [connected]: Disconnect ends the drive but keeps the consent; waiting, Stop releases it. Only
         * the kept consent goes on the minimised [CHANNEL_WAITING]: "reconnecting" or "waiting for
         * USB" stay on the normal channel, where the user sees them.
         */
        private fun foregroundNotification(context: Context, text: String, keepingConsent: Boolean, connected: Boolean): Notification {
            val shown = if (keepingConsent) context.getString(R.string.notif_keeping_consent_suffix, text) else text
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val action = if (connected) ACTION_DISCONNECT else ACTION_STOP
            val stop = PendingIntent.getService(context, if (connected) 5 else 1, Intent(context, ProjectionService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
            return notificationBuilder(context, if (keepingConsent) CHANNEL_WAITING else CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(shown)
                .setStyle(Notification.BigTextStyle().bigText(shown))
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(Notification.Action.Builder(null, context.getString(if (connected) R.string.notif_action_disconnect else R.string.notif_action_stop), stop).build())
                .build()
        }

        /**
         * The ongoing notification as the service shows it now, for [LocationBridgeService], which
         * runs in the foreground with the same one (same [NOTIFICATION_ID]) so there is never a second.
         */
        internal fun currentNotification(context: Context): Notification {
            ensureChannel(context)
            val s = _state.value
            return foregroundNotification(context, s.status, keepingConsent = !s.connected && s.audioCapture, connected = s.connected)
        }

        /** Ensures [CHANNEL] and [CHANNEL_WAITING] exist: a no-op below Android 8, which has no notification channels. */
        internal fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(NotificationManager::class.java)
                nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.notif_channel_connection), NotificationManager.IMPORTANCE_LOW))
                // Waiting between drives (holding the screen-capture consent): minimised, no status bar
                // icon. Android still lists the service under Active apps, where it can be stopped.
                nm.createNotificationChannel(NotificationChannel(CHANNEL_WAITING, context.getString(R.string.notif_channel_waiting), NotificationManager.IMPORTANCE_MIN)
                    .apply { setShowBadge(false) })
            }
        }

        /**
         * A builder for a notification on [channel]: its own channel from Android 8, so the user can
         * mute connection notices separately in system settings; the deprecated low-priority builder
         * below that, where there are no channels to split them out into.
         */
        @Suppress("DEPRECATION")
        internal fun notificationBuilder(context: Context, channel: String = CHANNEL): Notification.Builder =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(context, channel)
            else Notification.Builder(context).setPriority(Notification.PRIORITY_LOW)
    }
}

/**
 * Whether a new link takes over from the current session instead of being refused. After a USB
 * drop the retry may still hold the link the car already gave up; the head unit attaches again a
 * few seconds later, and refusing that live link would leave the car stuck until it times out. So
 * a new USB link replaces a USB session the head unit never answered (no version response). Not one
 * opened just now ([oldAgeMs]): the same head unit is announced twice when it comes back (its
 * re-attach, and the wait for it), and the second must not tear down the first's handshake.
 *
 * The service asks through the [LinkKind] overload; this one stays as the rule itself, and as what
 * the table in SessionReplaceTest compares the kinds with.
 */
internal fun replacesSession(newWireless: Boolean, oldWireless: Boolean, oldReachedHeadUnit: Boolean, oldAgeMs: Long): Boolean =
    !newWireless && !oldWireless && !oldReachedHeadUnit && oldAgeMs >= REPLACE_AFTER_MS

/** How long a USB session must have been waiting for the head unit before a new link may replace it. */
internal const val REPLACE_AFTER_MS = 2_000L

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
    if (changingWifi && bluetoothConnected()) ProjectionService.WIRELESS_RETRIES_WHILE_CONNECTED else ProjectionService.WIRELESS_RETRIES

/**
 * Whether a reconnect series ends before its next attempt because the car has no Bluetooth link.
 * Only for a `changingWifi` screen, which keeps Bluetooth up while it's on: with none it was
 * switched off, and an attempt would only go through its Bluetooth timeouts. Other cars and
 * adapters may drop Bluetooth once Wi-Fi is up and still reconnect, so [bluetoothConnected] isn't
 * even asked for them and they're dialled as before.
 */
internal fun reconnectEndsWithoutBluetooth(changingWifi: Boolean, bluetoothConnected: () -> Boolean): Boolean =
    changingWifi && !bluetoothConnected()
