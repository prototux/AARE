package net.prototux.aare.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import net.prototux.aare.DiagAapLog
import net.prototux.aare.DiagLog
import net.prototux.aare.PinnedHeadUnits
import net.prototux.aare.Settings
import net.prototux.aare.audio.ForcedOutput
import net.prototux.aare.audio.PhoneMute
import net.prototux.aare.car.CarProtocol
import net.prototux.aare.car.DrivingMode
import net.prototux.aare.car.PhoneLocationFeed
import net.prototux.aare.cert.CertificateStore
import net.prototux.aare.link.UntrustedCar
import net.prototux.aare.media.MediaHub
import net.prototux.aare.mirror.PhoneMirror
import net.prototux.aare.settings.LinkPrefs
import net.prototux.aare.transport.UsbAccessoryTransport
import net.prototux.aare.transport.wireless.ShellWifi
import net.prototux.aare.transport.wireless.WirelessConnector

/**
 * Keeps the car connection alive, in the foreground. Each way to connect is a part of its own
 * ([UsbConnection], [WirelessConnection], [HeadUnitServer]); they share the one [CurrentSession],
 * and [AfterSession] says what follows its end. This is what Android talks to: it makes the parts,
 * hands them what comes in, and goes when none of them needs it any more ([ServiceIdle]).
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
        /** What to do with the cable after the car refused the phone's certificate over USB ([ReplugNotice]). */
        val replug: String? = null,
        /** Android didn't join the car's Wi-Fi: the person can, in Android's settings. */
        val joinByHand: WifiToJoin? = null,
    )

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notifications = ServiceNotifications(this, connected = { current.running }, consentHeld = { consent.held }, replug = { _state.value.replug })
    private val awake = ServiceWakeLocks(this)
    private lateinit var settings: Settings
    private lateinit var media: MediaHub
    private lateinit var shared: ServiceShared
    private lateinit var consent: CaptureConsent
    private lateinit var current: CurrentSession
    private lateinit var usb: UsbConnection
    private lateinit var replug: ReplugNotice
    private lateinit var server: HeadUnitServer
    private lateinit var wireless: WirelessConnection
    private lateinit var button: CarConnectButton
    private lateinit var reconnects: ReconnectSeries
    private lateinit var downloads: CertificateDownloads
    private lateinit var afterSession: AfterSession
    /** Kept in a field: SharedPreferences holds its listeners weakly. */
    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == LinkPrefs.WIRELESS_KEY && !settings.link.wireless) wirelessTurnedOff()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        val certs = CertificateStore(this)
        media = MediaHub(this, scope)
        makeParts(certs)
        // No session runs yet: undo a Do Not Disturb left on by a drive that crashed, now rather than at the next drive.
        DrivingMode.recover(this)
        PhoneMute.recover(this)
        // And the car's position left on the phone's location providers.
        PhoneLocationFeed.recover(this)
        // Likewise a Wi-Fi approval a join killed mid-way left on (it covers every AARE request).
        // Off the main thread: binding Shizuku's helper waits for an answer that comes there.
        thread(name = "wifi-approval-recover", isDaemon = true) { ShellWifi.recover(this, DiagAapLog) }
        thread(name = "sound-output-recover", isDaemon = true) { ForcedOutput.recover(this) }
        ServiceNotifications.ensureChannel(this)
        settings.registerListener(settingsListener)
        _state.update { it.copy(running = true) }
    }

    /** In an order in which each finds those it needs; the others are reached through what it is given to call. */
    private fun makeParts(certs: CertificateStore) {
        shared = ServiceShared(this, settings, main, scope, notifications, _state, ::scheduleIdleStop)
        consent = CaptureConsent(shared, goForeground = { goForeground(mediaProjection = true) }, onChanged = { current.session?.onCaptureConsentChanged() })
        current = CurrentSession(shared, media, consent, awake,
            onStarting = { kind, peerKey -> CarArrival(this).over(); button.letGo(); reconnects.onSessionStarting(kind, peerKey) },
            // Once more at the end: the car's Bluetooth may have come up during the session.
            onEnded = { session, end -> CarArrival(this).over(); afterSession.onEnded(session, end) })
        val aap = AapStarter(shared, current, certs)
        usb = UsbConnection(shared, current, aap, onUnplugged = { replug.clear() })
        replug = ReplugNotice(shared)
        server = HeadUnitServer(shared, current, aap)
        button = CarConnectButton(CarButtonPart(shared, current, awake, connectTo = { wireless.connect(it, asked = true) }), SystemClock::elapsedRealtime)
        val approval = CarWifiApproval(shared)
        val aapOverWireless = AapOverWireless(shared, aap, approval, certs, button)
        val carPlayOverWireless = CarPlayOverWireless(shared, current, approval, onDialled = { wireless.connect(it, asked = wireless.stillAsked(it)) })
        wireless = WirelessConnection(shared, current, awake, approval, onConnecting = { button.letGo() }) { protocol ->
            when (protocol) {
                CarProtocol.AAP -> aapOverWireless
                CarProtocol.CARPLAY -> carPlayOverWireless
            }
        }
        reconnects = ReconnectSeries(shared, current, wireless, awake)
        downloads = CertificateDownloads(shared, current, wireless, certs, replug)
        afterSession = AfterSession(shared, server, CertificateRefusals(shared, current, certs, downloads, replug), reconnects, usb, awake, button)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        when (intent?.action) {
            ACTION_USB -> accessory(intent)?.let(usb::onAttached)
            ACTION_PROBE_USB -> accessory(intent)?.let(usb::probe)
            ACTION_WIRELESS -> intent.getStringExtra(EXTRA_DEVICE)?.let { wireless.connect(it, asked = intent.getBooleanExtra(EXTRA_ASKED, false)) }
            ACTION_PROBE_WIRELESS -> wireless.probeConnected()
            ACTION_JOINED_BY_HAND -> wireless.joinedByHand()
            ACTION_AUDIO_CONSENT -> IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent::class.java)
                ?.let { consent.accept(intent.getIntExtra(EXTRA_RESULT_CODE, 0), it) }
            ACTION_DOWNLOAD_CERT -> downloads.start()
            ACTION_STOP -> { CarArrival(this).over(); stopEverything(); return START_NOT_STICKY }
            ACTION_DISCONNECT -> { CarArrival(this).over(); disconnect() }
        }
        server.applySettings()
        // Nothing to do: go away (USB attach and the Bluetooth receiver start us again when needed).
        scheduleIdleStop()
        return START_STICKY
    }

    private fun accessory(intent: Intent) = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)

    override fun onDestroy() {
        shared.destroyed = true
        settings.unregisterListener(settingsListener)
        // Pending retries and idle checks would run on a dead instance.
        main.removeCallbacksAndMessages(null)
        wireless.cancel()
        button.letGo()
        reconnects.close()
        usb.close()
        current.close()
        // Sessions borrow this hub (ownsMedia = false): only the service can release its browser and listeners.
        media.release()
        PhoneMirror.release()
        server.close()
        wireless.close()
        consent.close()
        awake.releaseSession()
        scope.cancel()
        _state.value = State()
        notifications.clearOngoing()
        notifications.clearJoinByHand()
        super.onDestroy()
    }

    /**
     * The user turned wireless off: a wireless session ends now (USB and head unit server sessions
     * stay), and so does a wireless connection on its way.
     */
    private fun wirelessTurnedOff() {
        reconnects.wirelessTurnedOff()
        wireless.wirelessTurnedOff()
        button.letGo()
        current.wirelessTurnedOff()
    }

    /** Stops the service in 3 s if nothing keeps it by then ([ServiceIdle]). */
    private fun scheduleIdleStop() {
        main.postDelayed({ if (idle()) stopEverything() }, 3_000)
    }

    /** Nothing to keep the service for ([ServiceIdle.keepAlive]). */
    private fun idle() = !ServiceIdle.keepAlive(idleSnapshot())

    private fun idleSnapshot() = ServiceIdle.Snapshot(
        hasSession = current.running,
        usbPermissionPending = usb.askingPermission,
        usbWaiting = usb.waiting,
        serverListening = server.listening,
        wirelessConnecting = wireless.connecting,
        reconnecting = reconnects.running,
        consentHeld = consent.held,
        certDownloading = downloads.running,
        waitingForButton = button.waiting,
    )

    /**
     * Ends the car connection but keeps the service while it holds the screen-capture consent, so
     * the next drive has car audio without asking again. Waiting costs next to nothing: no wakelock
     * and no capture outside a session. It also stays for the car's own connect button, while the
     * car is near ([CarConnectButton]). Without either the service goes away as usual.
     */
    private fun disconnect() {
        usb.forget()
        replug.clear()
        reconnects.endedByUser()
        wireless.cancel()
        button.disconnected()
        if (current.running) log(if (consent.held) "disconnected by the user; keeping the screen-capture consent" else "disconnected by the user")
        current.stop()
    }

    private fun stopEverything() {
        // Before the session: its onEnded may come after the stop, and must not reconnect.
        usb.forget()
        reconnects.endedByUser()
        button.letGo()
        current.stop()
        server.stop()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun goForeground(mediaProjection: Boolean = consent.held) {
        var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (mediaProjection) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        fun start(t: Int) {
            // Service types arrived in Android 10.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(ServiceNotifications.ONGOING_ID, notifications.ongoing(_state.value.status), t)
            else startForeground(ServiceNotifications.ONGOING_ID, notifications.ongoing(_state.value.status))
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
        val attempts = foregroundTypeAttempts(types, micType, locationType)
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

    private fun log(line: String) = DiagLog.add(line)

    companion object {
        private const val TAG = "AareService"
        const val ACTION_USB = "net.prototux.aare.USB"
        const val ACTION_PROBE_USB = "net.prototux.aare.PROBE_USB"
        const val ACTION_USB_PERMISSION = "net.prototux.aare.USB_PERMISSION"
        const val ACTION_IDLE = "net.prototux.aare.IDLE"
        const val ACTION_STOP = "net.prototux.aare.STOP"
        const val ACTION_DISCONNECT = "net.prototux.aare.DISCONNECT"
        const val ACTION_DOWNLOAD_CERT = "net.prototux.aare.DOWNLOAD_CERT"
        const val ACTION_WIRELESS = "net.prototux.aare.WIRELESS"
        const val ACTION_PROBE_WIRELESS = "net.prototux.aare.PROBE_WIRELESS"
        const val ACTION_JOINED_BY_HAND = "net.prototux.aare.JOINED_BY_HAND"
        const val EXTRA_DEVICE = "device"
        const val EXTRA_ASKED = "asked"
        const val ACTION_AUDIO_CONSENT = "net.prototux.aare.AUDIO_CONSENT"
        const val EXTRA_RESULT_CODE = "code"
        const val EXTRA_RESULT_DATA = "data"

        private val _state = MutableStateFlow(State())
        val state: StateFlow<State> = _state

        /**
         * Trusts a refused head unit certificate, from the notification's Trust action or the app's
         * Trust button; the next connection to that head unit goes through. One refused while the
         * connection was being set up: that next connection is made at once, if the car is still there.
         */
        fun trust(context: Context, peerKey: String, sha256: String) {
            PinnedHeadUnits(context).add(peerKey, sha256)
            context.getSystemService(NotificationManager::class.java).cancel(TrustReceiver.NOTIFICATION_ID)
            _state.update { s -> s.copy(pendingTrust = null, lastError = s.lastError.takeIf { s.pendingTrust == null }) }
            if (peerKey.startsWith(WirelessConnector.WPP_PIN_PREFIX) && !_state.value.connected) {
                runCatching { probeWireless(context) }.onFailure { DiagLog.add("wireless: can't connect after the Trust tap: ${it.message}") }
            }
        }

        /**
         * Opening the app: an Android Auto accessory may already be attached without the USB
         * permission (Samsung). Hand it to the service, which asks for the permission and connects.
         */
        fun probeUsb(context: Context) {
            if (_state.value.connected) return
            startUsb(context, attachedHeadUnit(context) ?: return, ACTION_PROBE_USB)
        }

        /** The head unit plugged in now, if Android lists one (the USB permission may be missing). */
        fun attachedHeadUnit(context: Context): UsbAccessory? {
            val usb = context.getSystemService(UsbManager::class.java) ?: return null
            return runCatching { usb.accessoryList }.getOrNull()?.firstOrNull { UsbAccessoryTransport.isAndroidAuto(it) }
        }

        /** Android announced [accessory]; or, with [ACTION_PROBE_USB], only lists it. */
        fun startUsb(context: Context, accessory: UsbAccessory, action: String = ACTION_USB) {
            ContextCompat.startForegroundService(context, Intent(context, ProjectionService::class.java).setAction(action)
                .putExtra(UsbManager.EXTRA_ACCESSORY, accessory))
        }

        /** (Re)applies the listening settings: starts the service if something should listen. */
        fun startIdleIfEnabled(context: Context) {
            val s = Settings(context)
            if (s.server.headUnitServer || _state.value.running) {
                ContextCompat.startForegroundService(context, Intent(context, ProjectionService::class.java).setAction(ACTION_IDLE))
            }
        }

        /** Try to connect to a car already on Bluetooth (#56): opening AARE, or enabling wireless. */
        fun probeWireless(context: Context) = connectToNearby(context, ACTION_PROBE_WIRELESS)

        /** The same once the person is back from joining the car's Wi-Fi in Android's settings. */
        fun joinedByHand(context: Context) = connectToNearby(context, ACTION_JOINED_BY_HAND)

        private fun connectToNearby(context: Context, action: String) {
            if (!Settings(context).link.wireless) return
            ContextCompat.startForegroundService(context, Intent(context, ProjectionService::class.java).setAction(action))
        }

        /**
         * A wireless head unit appeared, or the user [asked] for it. Starting a foreground service from
         * the background can be refused; then a notification lets the driver start it with one tap.
         */
        fun startWireless(context: Context, address: String, asked: Boolean = false) {
            // Before anything starts or shows: a car that waits for the user gets no notification either.
            if (!mayConnectWirelessly(context, address, asked)) return
            val intent = Intent(context, ProjectionService::class.java).setAction(ACTION_WIRELESS).putExtra(EXTRA_DEVICE, address).putExtra(EXTRA_ASKED, asked)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // Only Android 8 and newer keep a service from starting in the background.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) { Log.w(TAG, "can't start", e); return }
                Log.w(TAG, "can't start from background, asking the user", e)
                DiagLog.add("wireless: Android didn't let AARE start in the background; tap the notification to connect")
                ServiceNotifications.carNearby(context, intent)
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
    }
}

/**
 * The foreground service types to try one after the other: [types], which the service can't do without, with both
 * extra ones, then with each, then alone. An extra type that isn't wanted is 0.
 */
internal fun foregroundTypeAttempts(types: Int, micType: Int, locationType: Int): List<Int> =
    listOf(types or micType or locationType, types or micType, types or locationType, types).distinct()
