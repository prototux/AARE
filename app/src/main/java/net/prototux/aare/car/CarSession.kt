package net.prototux.aare.car

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.SharedPreferences
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import net.prototux.aare.BuildConfig
import net.prototux.aare.DiagLog
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.link.CarFocus
import net.prototux.aare.link.CarIntroduction
import net.prototux.aare.link.CarLink
import net.prototux.aare.link.CarLinkListener
import net.prototux.aare.link.CarOffer
import net.prototux.aare.link.CarParts
import net.prototux.aare.link.CarPhoneButton
import net.prototux.aare.link.CarScreenListener
import net.prototux.aare.link.LinkEnd
import net.prototux.aare.link.VideoOffer
import net.prototux.aare.media.MediaHub

/**
 * One connection to a head unit, on the phone: a [CarLink] on one side, the car runtime (UI, hosted
 * apps, media) on the other. It sets the two up, hands what the car offers to the session's parts
 * ([SessionVideo], [SessionInput], [SessionSound], [MusicPauses]...), and takes them down in order.
 */
class CarSession(
    private val context: Context,
    connector: CarConnector,
    private val settings: Settings,
    private val media: MediaHub,
    /** Screen-capture consent, if the user gave it: phone audio to the car, and the phone screen. */
    private val projection: () -> MediaProjection?,
    private val wireless: Boolean,
    /** Where the head unit was met: Bluetooth address, USB accessory, or "tcp". */
    private val peerKey: String,
    private val listener: Listener,
    /** Offer the phone screen to the car; false for the developer TCP server unless opted in, as its peer is unauthenticated. */
    mirror: Boolean = true,
) : CarLinkListener {

    interface Listener {
        fun onStatus(session: CarSession, status: String)
        fun onEnded(session: CarSession, end: LinkEnd)
    }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val runtime = CarRuntime(context, scope, settings, media, ownsMedia = false, phoneScreenAllowed = mirror)
    private val shared = SessionShared(context, settings, media, runtime, main, scope, wireless, projection, onStatus = { listener.onStatus(this, it) })
    private val link: CarLink = connector.connect(this) { SessionRules(shared.vehicleOverride, sound.soundOutput.throughCar) }.also { shared.link = it }
    private val linkName = connector.name

    private val video: SessionVideo = SessionVideo(shared, onPicture = { shown -> bluetooth.onPicture(shown) }, onScreen = { given -> bluetooth.onScreen(given) })
    private val sound = SessionSound(shared, link.soundFocus)
    private val pauses = MusicPauses(shared, sound)
    private val microphone = SessionMicrophone(shared, pauses)
    private val input = SessionInput(shared, video, pauses)
    private val sensors = SessionSensors(shared)
    private val carStatus = SessionStatus(shared)
    private val bluetooth = SessionBluetooth(shared, video::onPhoneAnswered)
    private val messages = SessionMessages(shared, sensors.drivingMode)
    /** The instrument cluster's video, when the car has a cluster display. */
    private var cluster: ClusterDisplay? = null

    val headUnitName: String get() = shared.headUnitName
    /** The head unit has answered at all: this link reaches it. */
    val reachedHeadUnit: Boolean get() = link.answered
    /** The car only checked whether this phone can project: its real connection is still to come ([CarLink.onlyChecked]). */
    val onlyChecked: Boolean get() = link.onlyChecked
    val videoDescription: String get() = video.videoDescription
    /** The car shows AARE, rather than its own screen. */
    val pictureShown: Boolean get() = video.channel?.focused == true

    fun start() {
        // The head unit is waiting for our first answer: start the protocol before the UI work.
        link.start()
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
        listener.onStatus(this, if (onlyChecked) context.getString(R.string.notif_status_waiting_for_car)
            else context.getString(R.string.notif_status_connecting_to, linkName))
    }

    fun stop() = link.stop()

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
    fun stopWirelessDisabled() = link.stopForWirelessOff()

    /** The head unit listed its services: the connection itself worked, whatever happens next. */
    val reachedServiceDiscovery: Boolean get() = link.introduced

    /** Whether to come back to this car over USB once it said goodbye. One that didn't say who it is may be one to come back to. */
    @Volatile var reconnectAfterGoodbye = true
        private set

    val rttMs: Long get() = link.roundTripMs

    /** The screen-capture consent was given or taken back (from [ProjectionService]). */
    fun onCaptureConsentChanged() = sound.onCaptureConsentChanged()

    // ------------------------------------------------------------------ the link (its reader thread)

    override fun onNote(line: String) = DiagLog.add(line)

    /**
     * Who this head unit is, kept by the Bluetooth address it announces, for quirks needed before
     * the next session says it again. Not by the address a wireless session came in on: that can
     * be an adapter that passes the head unit's identity through, and a rule for the head unit
     * must not keep the adapter from connecting. That address is only marked as one wireless works
     * with, which no rule overrides. Head units are looked up this way before wireless starts.
     * The one exception is [identityKey]: a `changingWifi` screen that announces no address.
     */
    private fun rememberHeadUnit(car: CarIntroduction) {
        // The car list's name for it (Settings.cars.rememberCar), so that forgetting the car forgets this.
        val carName = car.displayName.ifBlank { headUnitName }
        val announced = announcedAddress(car)
        val wirelessPeer = peerKey.trim().uppercase().takeIf { wireless && BluetoothAdapter.checkBluetoothAddress(it) }
        runCatching {
            val store = KnownHeadUnits(context)
            val key = identityKey(announced, wirelessPeer, shared.vehicleOverride?.changingWifi == true)
            if (key != null) store.put(key, car.identity, carName) else store.name(peerKey, carName)
            wirelessPeer?.let { store.markWirelessWorked(it, carName) }
            settings.cars.lastHeadUnit = carKeyOf(car)
        }.onFailure { Log.w(TAG, "can't remember the head unit", it) }
    }

    /** The Bluetooth address the head unit announces, if any. */
    private fun announcedAddress(car: CarIntroduction): String? =
        car.bluetoothAddress?.trim()?.uppercase()?.takeIf { BluetoothAdapter.checkBluetoothAddress(it) }

    /**
     * The head unit's key in KnownHeadUnits, which keeps its "Car quirks" choices: the Bluetooth
     * address it announces (the same over USB and wireless), else the session's peer key.
     */
    private fun carKeyOf(car: CarIntroduction): String = announcedAddress(car) ?: peerKey.trim()

    override fun onSupportCheck() {
        DiagLog.add("the car only checks whether this phone can project, and was told that it can; it connects again when it wants to")
        main.post { if (!shared.closed && onlyChecked) listener.onStatus(this, context.getString(R.string.notif_status_waiting_for_car)) }
    }

    override fun onCar(car: CarIntroduction): CarParts {
        val id = car.identity
        shared.headUnitName = id.name
        shared.headUnit = id
        DiagLog.add("vehicles.json match keys: make \"${id.make}\", model \"${id.model}\", year \"${id.year}\", " +
            "headUnitMake \"${id.headUnitMake}\", headUnitModel \"${id.headUnitModel}\", headUnitBuild \"${id.headUnitBuild}\", " +
            "protocol ${id.protocol?.let { (major, minor) -> "\"$major.$minor\"" } ?: "unknown"}")
        // The car list's name for it (Settings.cars.rememberCar).
        val carName = car.displayName.ifBlank { headUnitName }
        // The per-car vehicles.json match, with this car's "Car quirks" page choices applied on top
        // (VehicleOverrides.effective): the one place this session's quirks are decided.
        shared.vehicleOverride = VehicleOverrides.effective(VehicleOverrides.forHeadUnit(context, id),
            runCatching { KnownHeadUnits(context).quirks(carKeyOf(car), carName) }.getOrDefault(QuirkSettings()))
        shared.vehicleOverride?.let { DiagLog.add("vehicles.json override for \"$headUnitName\": $it") }
        rememberHeadUnit(car)
        shared.carKey = carKeyOf(car)
        shared.carName = carName
        reconnectAfterGoodbye = shared.vehicleOverride?.reconnectAfterGoodbye ?: settings.cars.reconnectedBefore(carName)
        sound.chooseSoundOutput(shared.carKey)
        video.touchCalibration = runCatching { KnownHeadUnits(context).calibration(shared.carKey) }
            .onFailure { Log.w(TAG, "can't read the touch calibration", it) }.getOrNull()
        val tilts = runCatching { KnownHeadUnits(context).tilts(shared.carKey) }.getOrDefault(false)
        if (tilts) main.post { if (!shared.closed) { input.carTilts = true; net.prototux.aare.ui.car.CarFocusVisibility.tilt = true } }
        CarData.discovered(car.about, owner = this, forceElectric = shared.vehicleOverride?.forceElectric == true)
        val quirks = shared.vehicleOverride
        val nightSource = runCatching { KnownHeadUnits(context).nightSource(shared.carKey) }.getOrNull() ?: quirks?.nightSource
        main.post {
            runtime.carNightSource = nightSource
            runtime.ui.headUnitName = car.displayName.ifBlank { headUnitName }
            listener.onStatus(this, context.getString(R.string.notif_status_connected_to, headUnitName))
            settings.cars.rememberCar(runtime.ui.headUnitName)
            // "Exit to car" named after the car, or left out (vehicles.json, the built-in car fixes).
            if (quirks?.exitToCar == false) runtime.exitToCar = null
            runtime.exitLabel = ExitLabel.of(quirks?.exitLabel, car.displayName, id.make, carFixes = quirks?.builtInFixes == true)
            runtime.refreshApps()
            if (!shared.closed) {
                sound.pauseWatch.start()
                if (quirks?.keepAwakeSound ?: net.prototux.aare.audio.UnlockFreezeGuard.byDefault()) sound.unlockFreezeGuard.start()
            }
        }
        return Parts(car.rightHandDrive)
    }

    /** Gives what the car has to the session's parts. */
    private inner class Parts(rightHandDrive: Boolean) : CarParts {
        override val screen = video.videoListener(rightHandDrive)
        override fun pickVideoCodec(offers: List<VideoOffer>) = video.pickVideoCodec(offers).also { video.videoCodec = it }
        override fun cluster(): CarScreenListener = ClusterDisplay(context, runtime).also { cluster = it }
        override val speakers get() = sound.audioListener
        override val microphone get() = this@CarSession.microphone.micListener
        override val controls get() = input.inputListener
        override val readings get() = sensors.readingsListener
        override fun onPhoneButton(button: CarPhoneButton) { carStatus.phoneBridge?.onButton(button) }
        override val bluetooth get() = this@CarSession.bluetooth.listener
        override fun phoneBluetoothAddress() = this@CarSession.bluetooth.addressForCar()

        override fun onOffered(offer: CarOffer) {
            video.channel = offer.screen
            cluster?.screen = offer.cluster
            sound.audio += offer.speakers
            this@CarSession.microphone.mic = offer.microphone
            carStatus.routeDisplay = offer.route
            carStatus.mediaDisplay = offer.media
            carStatus.phoneDisplay = offer.phone
            offer.bluetooth?.let(this@CarSession.bluetooth::open)
                ?: DiagLog.add("car bluetooth: not announcing the phone to the car, no Bluetooth service of the car is open")
            // A car that lists the rotary controller has a knob before its first turn (the layout switch's hold).
            val listsKnob = offer.controls?.hasKnob == true
            main.post {
                input.carListsKnob = listsKnob
                runtime.touchscreen = offer.touch
                net.prototux.aare.ui.car.CarFocusVisibility.touchscreen = offer.touch
            }
            offer.controls?.let { controls ->
                controls.touchscreen?.let { video.touchSize = it.width to it.height }
                input.setUpInput(controls)
            }
            if (sound.soundOutput.throughCar) SilentCar.says(offer.speakers.map { it.stream })?.let(DiagLog::add)
        }
    }

    override fun onRunning() {
        bluetooth.onRunning()
        main.post {
            if (shared.closed) return@post
            listener.onStatus(this, context.getString(R.string.notif_status_projecting_to, headUnitName))
            carStatus.startRoute()
            sensors.start()
            input.startBleKnob()
            // Opt-in: engine data from an OBD2 adapter for the Car data viewers (held only while connected).
            if (settings.extras.obdAdapter) net.prototux.aare.obdapp.ObdApp.attach(context)
            if (settings.extras.obdAdapter) net.prototux.aare.obd.ObdReader.start(context, simulated = settings.extras.obdSimulated && BuildConfig.DEBUG, owner = this)
            messages.start()
            if (settings.sound.resumeMedia) runtime.resumeMedia()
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

    override fun onSoundFocus(focus: CarFocus) = pauses.onAudioFocus(focus)

    override fun onEnded(end: LinkEnd) {
        main.post {
            teardown()
            listener.onEnded(this, end)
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
