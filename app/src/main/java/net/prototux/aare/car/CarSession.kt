package net.prototux.aare.car

import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.control.message.AudioFocusNotificationOuterClass.AudioFocusNotification
import aap_protobuf.service.control.message.ByeByeReasonOuterClass.ByeByeReason
import aap_protobuf.service.control.message.DriverPositionOuterClass.DriverPosition
import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.media.shared.message.MediaCodecTypeOuterClass.MediaCodecType
import aap_protobuf.service.media.sink.message.AudioStreamTypeOuterClass.AudioStreamType
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import net.prototux.aare.BuildConfig
import net.prototux.aare.DiagLog
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.PinnedHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.aap.AapSession
import net.prototux.aare.aap.CertificateRefusal
import net.prototux.aare.aap.PhoneDescription
import net.prototux.aare.aap.PhoneIdentity
import net.prototux.aare.aap.PinRefusal
import net.prototux.aare.aap.ServiceChannel
import net.prototux.aare.aap.SessionOptions
import net.prototux.aare.aap.Transport
import net.prototux.aare.aap.channels.AudioChannel
import net.prototux.aare.aap.channels.InputChannel
import net.prototux.aare.aap.channels.MediaPlaybackChannel
import net.prototux.aare.aap.channels.MicrophoneChannel
import net.prototux.aare.aap.channels.NavigationStatusChannel
import net.prototux.aare.aap.channels.PassiveChannel
import net.prototux.aare.aap.channels.PhoneStatusChannel
import net.prototux.aare.aap.channels.SensorChannel
import net.prototux.aare.aap.channels.VideoChannel
import net.prototux.aare.aap.channels.WifiProjectionChannel
import net.prototux.aare.aap.link.AapControls
import net.prototux.aare.aap.link.AapInputReports
import net.prototux.aare.aap.link.AapMediaDisplay
import net.prototux.aare.aap.link.AapNotices
import net.prototux.aare.aap.link.AapPhoneDisplay
import net.prototux.aare.aap.link.AapReadings
import net.prototux.aare.aap.link.AapRouteDisplay
import net.prototux.aare.aap.link.AapScreenEvents
import net.prototux.aare.aap.link.AapSoundFocus
import net.prototux.aare.aap.link.AudioSinks
import net.prototux.aare.aap.link.toCarAbout
import net.prototux.aare.aap.link.toCarFocus
import net.prototux.aare.aap.link.toCarPhoneButton
import net.prototux.aare.aap.link.toMediaCodecType
import net.prototux.aare.aap.link.toVideoOffers
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.media.MediaHub

/**
 * One connection to a head unit, on the phone: AAP on one side, the car runtime (UI, hosted
 * apps, media) on the other. It sets the two up, hands what the car offers to the session's parts
 * ([SessionVideo], [SessionInput], [SessionSound], [MusicPauses]...), and takes them down in order.
 */
class CarSession(
    private val context: Context,
    private val transport: Transport,
    private val identity: PhoneIdentity,
    private val settings: Settings,
    private val media: MediaHub,
    /** Screen-capture consent, if the user gave it: phone audio to the car, and the phone screen. */
    private val projection: () -> MediaProjection?,
    private val wireless: Boolean,
    /** Identifies the head unit among the trusted certificates: Bluetooth address, USB accessory, or "tcp". */
    private val peerKey: String,
    /** Trust the head unit's first certificate without asking (Bluetooth bonding already was the user's consent). */
    trustOnFirstUse: Boolean,
    private val listener: Listener,
    /** Offer the phone screen to the car; false for the developer TCP server unless opted in, as its peer is unauthenticated. */
    mirror: Boolean = true,
    /** Answer the version request with the head unit's own version (SessionOptions.echoHeadUnitVersion), for wireless adapters. */
    echoHeadUnitVersion: Boolean = false,
) : AapSession.Callbacks {

    interface Listener {
        fun onStatus(session: CarSession, status: String)
        /**
         * [certificateRefusal] is set when the head unit refused the phone's certificate,
         * [pinRefusal] when the phone refused the head unit's.
         */
        fun onEnded(session: CarSession, reason: String, certificateRefusal: CertificateRefusal?, pinRefusal: PinRefusal?)
    }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val runtime = CarRuntime(context, scope, settings, media, ownsMedia = false, phoneScreenAllowed = mirror)
    private val shared = SessionShared(context, settings, media, runtime, main, scope, wireless, projection, onStatus = { listener.onStatus(this, it) })
    private val aap = AapSession(transport, identity, PhoneDescription(
        deviceName = deviceName(), label = "Android", instanceId = settings.instanceId,
        smallIcon = icon(32), mediumIcon = icon(64), largeIcon = icon(128),
    ), this, net.prototux.aare.SessionAapLog.also { it.verbose = settings.verboseProtocolLog }, SessionOptions(sendPings = wireless, pins = PinnedHeadUnits(context), peerKey = peerKey, trustOnFirstUse = trustOnFirstUse,
        clockNanos = SystemClock::elapsedRealtimeNanos, echoHeadUnitVersion = echoHeadUnitVersion,
        versionRequestTimeoutMs = if (wireless) SessionOptions.VERSION_REQUEST_TIMEOUT_MS else SessionOptions.USB_VERSION_REQUEST_TIMEOUT_MS)).also { shared.aap = it }

    private val video = SessionVideo(shared)
    private val sound = SessionSound(shared, AapSoundFocus(aap))
    private val pauses = MusicPauses(shared, sound)
    private val notices = AapNotices(aap)
    private val microphone = SessionMicrophone(shared, pauses, notices)
    private val input = SessionInput(shared, video, pauses)
    private val sensors = SessionSensors(shared)
    private val carStatus = SessionStatus(shared, notices)
    private val bluetooth = SessionBluetooth(shared)
    private val messages = SessionMessages(shared, sensors.drivingMode)
    /** The instrument cluster's video, when the car has a cluster display. */
    private var cluster: ClusterDisplay? = null

    val headUnitName: String get() = shared.headUnitName
    /** The head unit has answered at all (its version response): this link reaches it. */
    val reachedHeadUnit: Boolean get() = aap.headUnitVersion != null
    val videoDescription: String get() = video.videoDescription

    fun start() {
        // The head unit is waiting for our version answer: start the protocol before the UI work.
        aap.start()
        runtime.microphone = { sink, stopped -> microphone.micRouter.open(sink, stopped) }
        runtime.projection = projection
        runtime.exitToCar = video::exitToCar
        runtime.onDrivingRestricted = { video.calibration.onDrivingChanged() }
        runtime.phoneAssistantMic = { on -> main.post { microphone.phoneAssistantMic(on) } }
        runtime.onTrip = { _, trip -> carStatus.onTrip(trip) }
        runtime.onPhoneGuidance = carStatus::onPhoneGuidance
        runtime.start()
        input.start()
        sound.watchCaptureMeans()
        listener.onStatus(this, context.getString(R.string.notif_status_connecting_to, transport.name))
    }

    fun stop() = aap.stop()

    /**
     * Pauses the music this car plays, for an owner about to release [media]: the teardown's own
     * pause comes later, through a hub that can't pause anything any more, and the music would go
     * on from the phone's speaker. The car is not told about this pause: its session is ending.
     * Main thread.
     */
    fun pauseMediaBeforeRelease() {
        carStatus.mediaReleasing = true
        pausedBeforeRelease = pauses.pauseWhatFeedsTheCar()
    }

    /** [pauseMediaBeforeRelease] paused the music: the teardown still has its fade-out to wait for (main thread). */
    private var pausedBeforeRelease = false

    /** Ends this wireless session because the user turned wireless off. */
    fun stopWirelessDisabled() = aap.stopWirelessDisabled()

    /**
     * The session closed before the head unit's version request ever came in: this attempt never
     * reached the version exchange, let alone the handshake, so nothing about it (certificate,
     * trust) was actually tried. Typically the head unit's first try, dropped immediately, before
     * its own link was ready.
     */
    val closedBeforeVersionExchange: Boolean get() = aap.closedDuring == AapSession.State.VERSION

    /** The protocol state the session was in when it closed. */
    val closedDuring: AapSession.State get() = aap.closedDuring

    /** Why the session failed; null when it ended with a bye-bye from either side (or is still running). */
    @Volatile var closeError: Throwable? = null
        private set

    /** The car's goodbye, if it said one: whether it did, and why if it gave a reason AARE knows. */
    val carSaidGoodbye: Boolean get() = aap.headUnitSaidGoodbye
    val carGoodbyeReason: ByeByeReason? get() = aap.headUnitGoodbyeReason

    /** AARE refused the head unit, for its certificate or for having none. */
    val refusedHeadUnit: Boolean get() = aap.refusedHeadUnit

    /** The head unit listed its services: the connection itself worked, whatever happens next. */
    val reachedServiceDiscovery: Boolean get() = aap.discovery != null

    val rttMs: Long get() = aap.lastRttMs

    /** The screen-capture consent was given or taken back (from [ProjectionService]). */
    fun onCaptureConsentChanged() = sound.onCaptureConsentChanged()

    // ------------------------------------------------------------------ AAP callbacks (reader thread)

    /**
     * Who this head unit is, kept by the Bluetooth address it announces, for quirks needed before
     * the next session says it again. Not by the address a wireless session came in on: that can
     * be an adapter that passes the head unit's identity through, and a rule for the head unit
     * must not keep the adapter from connecting. That address is only marked as one wireless works
     * with, which no rule overrides. Head units are looked up this way before wireless starts.
     * The one exception is [identityKey]: a `changingWifi` screen that announces no address.
     */
    private fun rememberHeadUnit(response: ServiceDiscoveryResponse, id: HeadUnitIdentity) {
        // The car list's name for it (Settings.rememberCar), so that forgetting the car forgets this.
        val carName = response.displayName.ifBlank { headUnitName }
        val announced = announcedAddress(response)
        val wirelessPeer = peerKey.trim().uppercase().takeIf { wireless && BluetoothAdapter.checkBluetoothAddress(it) }
        runCatching {
            val store = KnownHeadUnits(context)
            val key = identityKey(announced, wirelessPeer, shared.vehicleOverride?.changingWifi == true)
            if (key != null) store.put(key, id, carName) else store.name(peerKey, carName)
            wirelessPeer?.let { store.markWirelessWorked(it, carName) }
            settings.lastHeadUnit = carKeyOf(response)
        }.onFailure { Log.w(TAG, "can't remember the head unit", it) }
    }

    /** The Bluetooth address the head unit announces, if any. */
    private fun announcedAddress(response: ServiceDiscoveryResponse): String? =
        response.channelsList.firstOrNull { it.hasBluetoothService() }?.bluetoothService?.carAddress
            ?.trim()?.uppercase()?.takeIf { BluetoothAdapter.checkBluetoothAddress(it) }

    /**
     * The head unit's key in KnownHeadUnits, which keeps its "Car quirks" choices: the Bluetooth
     * address it announces (the same over USB and wireless), else the session's peer key.
     */
    private fun carKeyOf(response: ServiceDiscoveryResponse): String = announcedAddress(response) ?: peerKey.trim()

    override fun onServiceDiscovery(session: AapSession, response: ServiceDiscoveryResponse): List<ServiceChannel> {
        shared.headUnitName = AapSession.describe(response).substringBefore(" [").ifBlank { response.displayName }
        val id = HeadUnitIdentity.of(response, headUnitName, session.headUnitVersion)
        shared.headUnit = id
        DiagLog.add("vehicles.json match keys: make \"${id.make}\", model \"${id.model}\", year \"${id.year}\", " +
            "headUnitMake \"${id.headUnitMake}\", headUnitModel \"${id.headUnitModel}\", headUnitBuild \"${id.headUnitBuild}\", " +
            "protocol ${id.protocol?.let { (major, minor) -> "\"$major.$minor\"" } ?: "unknown"}")
        // The per-car vehicles.json match, with this car's "Car quirks" page choices applied on top
        // (VehicleOverrides.effective): the one place this session's quirks are decided.
        shared.vehicleOverride = VehicleOverrides.effective(VehicleOverrides.forHeadUnit(context, id),
            runCatching { KnownHeadUnits(context).quirks(carKeyOf(response)) }.getOrDefault(QuirkSettings()))
        shared.vehicleOverride?.let { DiagLog.add("vehicles.json override for \"$headUnitName\": $it") }
        rememberHeadUnit(response, id)
        shared.carKey = carKeyOf(response)
        shared.carName = response.displayName.ifBlank { headUnitName }
        sound.chooseSoundOutput(shared.carKey)
        video.touchCalibration = runCatching { KnownHeadUnits(context).calibration(shared.carKey) }
            .onFailure { Log.w(TAG, "can't read the touch calibration", it) }.getOrNull()
        val tilts = runCatching { KnownHeadUnits(context).tilts(shared.carKey) }.getOrDefault(false)
        if (tilts) main.post { if (!shared.closed) { input.carTilts = true; net.prototux.aare.ui.car.CarFocusVisibility.tilt = true } }
        CarData.discovered(response.toCarAbout(), owner = this, forceElectric = shared.vehicleOverride?.forceElectric == true)
        val rhd = response.driverPosition == DriverPosition.DRIVER_POSITION_RIGHT
        val quirks = shared.vehicleOverride
        main.post {
            runtime.ui.headUnitName = response.displayName.ifBlank { headUnitName }
            listener.onStatus(this, context.getString(R.string.notif_status_connected_to, headUnitName))
            settings.rememberCar(runtime.ui.headUnitName)
            // "Exit to car" named after the car, or left out (vehicles.json, the built-in car fixes).
            if (quirks?.exitToCar == false) runtime.exitToCar = null
            runtime.exitLabel = ExitLabel.of(quirks?.exitLabel, response.displayName, id.make, carFixes = quirks?.builtInFixes == true)
            runtime.refreshApps()
            if (!shared.closed) {
                sound.pauseWatch.start()
                if (quirks?.keepAwakeSound ?: net.prototux.aare.audio.UnlockFreezeGuard.byDefault()) sound.unlockFreezeGuard.start()
            }
        }
        val channels = ArrayList<ServiceChannel>()
        // Input services are resolved after the loop, once the main display id is known: a car with
        // a cluster/second screen lists one input service per display, several of them empty.
        val inputServices = ArrayList<Service>()
        var mainDisplayId = 0
        session.sensorChannelFirst = quirks?.sensorChannelFirst == true
        for (s in response.channelsList) {
            val kind = AapSession.serviceKind(s)
            if (quirks?.skips(kind) == true) {
                DiagLog.add("vehicles.json: not opening $kind#${s.id}")
                continue
            }
            // Closed rather than silent: a car with both the phone's Bluetooth sound and an open channel
            // may switch to its own player (D470). Without one, nothing is captured or muted, and
            // AARE's videos and voice engine play on the phone.
            if (!sound.soundOutput.throughCar && VehicleOverride.matchesKind("audio", kind)) {
                DiagLog.add("sound output: not opening $kind#${s.id}")
                continue
            }
            when {
                s.hasMediaSinkService() && s.mediaSinkService.videoConfigsCount > 0 -> {
                    // The main display, and the instrument cluster's if the car has one (display_type CLUSTER).
                    when (s.mediaSinkService.displayType.number) {
                        0 -> if (video.channel == null) {
                            mainDisplayId = s.mediaSinkService.displayId
                            video.videoCodec = video.pickVideoCodec(s.mediaSinkService.videoConfigsList.toVideoOffers(session))
                            video.channel = VideoChannel(s, AapScreenEvents(session, video.videoListener(rhd)), video.videoCodec.toMediaCodecType(),
                                allowDropOverflow = quirks?.dropOverflow == true, startOnFocus = quirks?.startVideoOnFocus == true).also { channels += it }
                        }
                        1 -> if (cluster == null) cluster = ClusterDisplay(context, runtime).also { display ->
                            display.screen = VideoChannel(s, AapScreenEvents(session, display), allowDropOverflow = quirks?.dropOverflow == true).also { channels += it }
                        }
                    }
                }
                s.hasMediaSinkService() -> {
                    val sink = s.mediaSinkService
                    when {
                        // The official phone never uses telephony audio (calls stay on Bluetooth HFP).
                        sink.audioType == AudioStreamType.AUDIO_STREAM_TELEPHONY -> Unit
                        // An AAC sink is left closed only when a PCM one plays the stream (AudioSinks).
                        AudioSinks.skip(s, response.channelsList) ->
                            DiagLog.add("not using ${sink.audioType.name.removePrefix("AUDIO_STREAM_")} sink #${s.id}: " +
                                "it asks for ${sink.availableType.name.removePrefix("MEDIA_CODEC_AUDIO_")}, the PCM one plays it")
                        else -> {
                            if (sink.availableType != MediaCodecType.MEDIA_CODEC_AUDIO_PCM) {
                                DiagLog.add("${sink.audioType.name.removePrefix("AUDIO_STREAM_")} sink #${s.id} asks for " +
                                    "${sink.availableType.name.removePrefix("MEDIA_CODEC_AUDIO_")} and is the only one: sending it PCM")
                            }
                            AudioChannel(s, sound.audioListener, allowDropOverflow = quirks?.dropOverflow == true).also { sound.audio += it; channels += it }
                        }
                    }
                }
                s.hasMediaSourceService() -> microphone.mic = MicrophoneChannel(s, microphone.micListener, sendSetup = quirks?.micSetup ?: true).also { channels += it }
                s.hasInputSourceService() -> inputServices += s
                s.hasSensorSourceService() -> channels += SensorChannel(s, AapReadings(sensors.readingsListener))
                s.hasNavigationStatusService() -> carStatus.routeDisplay = AapRouteDisplay(NavigationStatusChannel(s).also { channels += it })
                s.hasMediaPlaybackService() -> carStatus.mediaDisplay = AapMediaDisplay(MediaPlaybackChannel(s).also { channels += it })
                s.hasPhoneStatusService() -> carStatus.phoneDisplay =
                    AapPhoneDisplay(PhoneStatusChannel(s) { carStatus.phoneBridge?.onButton(it.toCarPhoneButton()) }.also { channels += it })
                s.hasWifiProjectionService() -> channels += WifiProjectionChannel(s)
                s.hasBluetoothService() -> channels += bluetooth.open(s)
            }
        }
        // The input service for the projected (main) display: match its display id, require a real
        // non-secondary touch panel, and skip the empty input services a multi-screen unit lists.
        fun realTouch(s: Service) = s.inputSourceService.touchscreenList.any { (it.width > 0 || it.height > 0) && !it.isSecondary }
        val mainInput = inputServices.firstOrNull { it.inputSourceService.displayId == mainDisplayId && realTouch(it) }
            ?: inputServices.firstOrNull(::realTouch)
            ?: inputServices.firstOrNull()
        val hasTouch = mainInput?.let(::realTouch) == true
        // A car that lists the rotary controller has a knob before its first turn (the layout switch's hold).
        val inputChannel = mainInput?.let { InputChannel(it, AapInputReports(input.inputListener)) }
        val controls = inputChannel?.let(::AapControls)
        val listsKnob = controls?.hasKnob == true
        main.post { input.carListsKnob = listsKnob }
        DiagLog.add("input: the car ${if (listsKnob) "lists" else "doesn't list"} a rotary controller")
        main.post { runtime.touchscreen = hasTouch; net.prototux.aare.ui.car.CarFocusVisibility.touchscreen = hasTouch }
        if (inputChannel != null && controls != null) {
            controls.touchscreen?.let { video.touchSize = it.width to it.height }
            input.setUpInput(controls)
            channels += inputChannel
            DiagLog.add("input: display ${mainInput.inputSourceService.displayId} panel ${controls.touchscreen?.let { "${it.width}x${it.height}" } ?: "none"} of ${inputServices.size} service(s)")
        }
        // Services the head unit lists that AARE doesn't speak, opened because a rule says this car wants them open.
        if (quirks?.openServices != null) for (s in response.channelsList) {
            val kind = AapSession.serviceKind(s)
            if (quirks.opens(kind) && !quirks.skips(kind) && channels.none { it.id == s.id }) {
                DiagLog.add("vehicles.json: opening $kind#${s.id}")
                channels += PassiveChannel(s, kind)
            }
        }
        Log.i(TAG, "audio: " + channels.filterIsInstance<AudioChannel>().joinToString { ch ->
            "${ch.streamType.name.removePrefix("AUDIO_STREAM_")}#${ch.id} " +
                ch.service.mediaSinkService.audioConfigsList.joinToString("|") { "${it.samplingRate}/${it.numberOfBits}/${it.numberOfChannels}" } +
                if (sound.isPrimary(ch)) "" else " (not used: a second channel of this kind)"
        })
        if (sound.soundOutput.throughCar) SilentCar.says(sound.audio.map { it.stream })?.let(DiagLog::add)
        // Some head units hold back the streams until every channel they listed is open: say which
        // ones AARE leaves closed, so a car that shows nothing can be read from the connection log.
        val unopened = response.channelsList.filter { s -> channels.none { it.id == s.id } }
        if (unopened.isNotEmpty()) DiagLog.add("not opening: " + unopened.joinToString { AapSession.serviceKind(it) + "#" + it.id })
        return channels
    }

    override fun onRunning(session: AapSession) {
        bluetooth.onRunning()
        main.post {
            if (shared.closed) return@post
            listener.onStatus(this, context.getString(R.string.notif_status_projecting_to, headUnitName))
            carStatus.startRoute()
            sensors.start()
            input.startBleKnob()
            // Opt-in: engine data from an OBD2 adapter for the Car data viewers (held only while connected).
            if (settings.obdAdapter) net.prototux.aare.obdapp.ObdApp.attach(context)
            if (settings.obdAdapter) net.prototux.aare.obd.ObdReader.start(context, simulated = settings.obdSimulated && BuildConfig.DEBUG, owner = this)
            messages.start()
            if (settings.resumeMedia) runtime.resumeMedia()
            carStatus.startPlaybackAndPhone()
            pauses.start()
            bluetooth.startCalls()
            microphone.applyPhoneAppsMic()
            settings.registerListener(phoneAppsMicSetting)
        }
    }

    /** Turned on or off in the settings while connected: applies straight away, not at the next connection. */
    private val phoneAppsMicSetting = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "car_mic_for_phone_apps" -> main.post { microphone.applyPhoneAppsMic() }
            "mute_phone_capturing" -> main.post { sound.updatePhoneMute() }
        }
    }

    override fun onAudioFocus(session: AapSession, notification: AudioFocusNotification) = pauses.onAudioFocus(notification.toCarFocus())

    override fun onClosed(session: AapSession, reason: String, error: Throwable?) {
        closeError = error
        val rejected = session.certificateRefusal
        val refusal = session.pinRefusal
        main.post {
            teardown()
            listener.onEnded(this, reason, rejected, refusal)
        }
    }

    /** Everything this session started, in the order that keeps the sound off the phone's speaker (main thread). */
    private fun teardown() {
        shared.closed = true
        input.stop()
        messages.stop()
        // Session ending while music fed the car: pause it, so it doesn't jump to the phone speaker.
        val paused = pauses.pauseWhatFeedsTheCar() || pausedBeforeRelease
        sound.stop(fadingOut = paused)
        carStatus.stop()
        bluetooth.stop()
        sensors.stop()
        cluster?.stop()
        pauses.stop()
        settings.unregisterListener(phoneAppsMicSetting)
        microphone.stop()
        video.stop()
        runtime.stop()
        net.prototux.aare.obd.ObdReader.stop(owner = this)
        CarData.reset(owner = this)
        scope.cancel()
    }

    private fun deviceName(): String {
        val m = Build.MODEL
        return if (m.startsWith(Build.MANUFACTURER, ignoreCase = true)) m else "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} $m"
    }

    private fun icon(size: Int): ByteArray? = runCatching {
        val d = context.packageManager.getApplicationIcon(context.packageName)
        val bmp = androidx.core.graphics.drawable.DrawableCompat.wrap(d).let {
            val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b)
            it.setBounds(0, 0, size, size); it.draw(c); b
        }
        ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }.getOrNull()

    private companion object {
        const val TAG = "AareSession"
    }
}

/**
 * Where [CarSession] keeps who the head unit is: the Bluetooth address it [announced], as for
 * every car. A `changingWifi` screen announces none, and its quirk is needed before its next
 * session says who it is (to wait for its Wi-Fi in a scan), so it is kept by the address its
 * wireless session came in on ([wirelessPeer]) instead. Not for any other car: that address can be
 * an adapter passing a head unit's identity through, which a rule for the head unit must not block.
 * Null: only its name is kept, by the session's peer key.
 */
internal fun identityKey(announced: String?, wirelessPeer: String?, changingWifi: Boolean): String? =
    announced ?: wirelessPeer?.takeIf { changingWifi }
