package net.prototux.aare.aap.link

import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.control.message.AudioFocusNotificationOuterClass.AudioFocusNotification
import aap_protobuf.service.control.message.DriverPositionOuterClass.DriverPosition
import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.media.shared.message.MediaCodecTypeOuterClass.MediaCodecType
import aap_protobuf.service.media.sink.message.AudioStreamTypeOuterClass.AudioStreamType
import aap_protobuf.shared.MessageStatusOuterClass.MessageStatus
import net.prototux.aare.aap.AapLog
import net.prototux.aare.aap.AapSession
import net.prototux.aare.aap.CertificateRefusal
import net.prototux.aare.aap.PhoneDescription
import net.prototux.aare.aap.PhoneIdentity
import net.prototux.aare.aap.ServiceChannel
import net.prototux.aare.aap.SessionOptions
import net.prototux.aare.aap.Transport
import net.prototux.aare.aap.channels.AudioChannel
import net.prototux.aare.aap.channels.BluetoothChannel
import net.prototux.aare.aap.channels.InputChannel
import net.prototux.aare.aap.channels.MediaPlaybackChannel
import net.prototux.aare.aap.channels.MicrophoneChannel
import net.prototux.aare.aap.channels.NavigationStatusChannel
import net.prototux.aare.aap.channels.PassiveChannel
import net.prototux.aare.aap.channels.PhoneStatusChannel
import net.prototux.aare.aap.channels.SensorChannel
import net.prototux.aare.aap.channels.VideoChannel
import net.prototux.aare.aap.channels.WifiProjectionChannel
import net.prototux.aare.link.CarBluetooth
import net.prototux.aare.link.CarBluetoothListener
import net.prototux.aare.link.CarIntroduction
import net.prototux.aare.link.CarLink
import net.prototux.aare.link.CarLinkListener
import net.prototux.aare.link.CarMediaDisplay
import net.prototux.aare.link.CarMic
import net.prototux.aare.link.CarOffer
import net.prototux.aare.link.CarParts
import net.prototux.aare.link.CarPhoneDisplay
import net.prototux.aare.link.CarRouteDisplay
import net.prototux.aare.link.CarScreen
import net.prototux.aare.link.CarSpeaker
import net.prototux.aare.link.HeadUnitIdentity
import net.prototux.aare.link.LinkEnd
import net.prototux.aare.link.LinkStage
import net.prototux.aare.link.PhoneRefused

/** What one car needs done its own way, and what the user doesn't want opened. A service's kind is [AapSession.serviceKind]. */
class AapRules(
    /** Leave this kind of service closed. */
    val skips: (kind: String) -> Boolean = { false },
    /** Open this kind though AARE has no use for it. */
    val opens: (kind: String) -> Boolean = { false },
    /** Use the car's speakers. */
    val speakers: Boolean = true,
    /** See [AudioChannel] and [VideoChannel]. */
    val dropOverflow: Boolean = false,
    val startVideoOnFocus: Boolean = true,
    /** See [MicrophoneChannel]. */
    val micSetup: Boolean = true,
    /** See [AapSession.sensorChannelFirst]. */
    val sensorChannelFirst: Boolean = false,
)

/** An [AapSession] as a [CarLink]. */
class AapLink(
    transport: Transport,
    identity: PhoneIdentity,
    phone: PhoneDescription,
    log: AapLog,
    options: SessionOptions,
    private val listener: CarLinkListener,
    /** The rules for the car [CarLinkListener.onCar] was just told about. */
    private val rules: () -> AapRules,
) : CarLink {
    private val session = AapSession(transport, identity, phone, Callbacks(), log, options)

    override val stage: LinkStage get() = session.state.toLinkStage()
    override val answered: Boolean get() = session.headUnitVersion != null
    override val introduced: Boolean get() = session.discovery != null
    override val onlyChecked: Boolean get() = session.onlyChecked
    override val roundTripMs: Long get() = session.lastRttMs
    override val soundFocus = AapSoundFocus(session)
    override val notices = AapNotices(session)

    override fun start() = session.start()
    override fun stop() = session.stop()
    override fun stopForWirelessOff() = session.stopWirelessDisabled()

    /** The car said who it is and what it has: the channels to open, in order. */
    internal fun discover(response: ServiceDiscoveryResponse): List<ServiceChannel> {
        val parts = listener.onCar(response.toCarIntroduction(session.headUnitVersion))
        val rules = rules()
        session.sensorChannelFirst = rules.sensorChannelFirst
        return Discovery(response.channelsList, parts, rules).open()
    }

    private inner class Callbacks : AapSession.Callbacks {
        override fun onServiceDiscovery(session: AapSession, response: ServiceDiscoveryResponse) = discover(response)

        override fun onSupportCheck(session: AapSession) = listener.onSupportCheck()
        override fun onNote(session: AapSession, line: String) = listener.onNote(line)
        override fun onRunning(session: AapSession) = listener.onRunning()
        override fun onAudioFocus(session: AapSession, notification: AudioFocusNotification) = listener.onSoundFocus(notification.toCarFocus())

        override fun onClosed(session: AapSession, reason: String, error: Throwable?) = listener.onEnded(LinkEnd(
            reason = reason, error = error, during = session.closedDuring.toLinkStage(), carSaidGoodbye = session.headUnitSaidGoodbye,
            carRefused = session.refusedHeadUnit, untrusted = session.pinRefusal, phoneRefused = session.certificateRefusal?.toPhoneRefused(),
            linkLost = session.linkLost,
        ))
    }

    /** Goes through the services a car lists, in its order, and gives each to the one of [parts] that takes it. */
    private inner class Discovery(
        private val services: List<Service>,
        private val parts: CarParts,
        private val rules: AapRules,
    ) {
        private val channels = ArrayList<ServiceChannel>()
        private val speakers = ArrayList<CarSpeaker>()
        private var screen: CarScreen? = null
        private var mainDisplayId = 0
        private var cluster: CarScreen? = null
        private var microphone: CarMic? = null
        private var route: CarRouteDisplay? = null
        private var media: CarMediaDisplay? = null
        private var phone: CarPhoneDisplay? = null
        private var bluetooth: CarBluetooth? = null

        private fun <T : ServiceChannel> T.added(): T = also { channels += it }

        fun open(): List<ServiceChannel> {
            // Input services are resolved after the loop, once the main display id is known: a car with
            // a cluster/second screen lists one input service per display, several of them empty.
            val inputServices = ArrayList<Service>()
            for (s in services) {
                val kind = AapSession.serviceKind(s)
                if (rules.skips(kind)) {
                    listener.onNote("vehicles.json: not opening $kind#${s.id}")
                    continue
                }
                // Closed rather than silent: a car with both the phone's Bluetooth sound and an open channel
                // may switch to its own player (D470). Without one, nothing is captured or muted, and
                // AARE's videos and voice engine play on the phone.
                if (!rules.speakers && s.hasMediaSinkService() && s.mediaSinkService.videoConfigsCount == 0) {
                    listener.onNote("sound output: not opening $kind#${s.id}")
                    continue
                }
                when {
                    s.hasMediaSinkService() && s.mediaSinkService.videoConfigsCount > 0 -> openScreen(s)
                    s.hasMediaSinkService() -> openSpeaker(s)
                    s.hasMediaSourceService() -> microphone = MicrophoneChannel(s, parts.microphone, sendSetup = rules.micSetup).added()
                    s.hasInputSourceService() -> inputServices += s
                    s.hasSensorSourceService() -> SensorChannel(s, AapReadings(parts.readings)).added()
                    s.hasNavigationStatusService() -> route = AapRouteDisplay(NavigationStatusChannel(s).added())
                    s.hasMediaPlaybackService() -> media = AapMediaDisplay(MediaPlaybackChannel(s).added())
                    s.hasPhoneStatusService() -> phone = AapPhoneDisplay(PhoneStatusChannel(s) { parts.onPhoneButton(it.toCarPhoneButton()) }.added())
                    s.hasWifiProjectionService() -> WifiProjectionChannel(s).added()
                    s.hasBluetoothService() -> bluetooth = AapBluetooth(
                        BluetoothChannel(s, parts.phoneBluetoothAddress(), AapBluetoothEvents(parts.bluetooth)).added())
                }
            }
            val input = inputServices.forDisplay(mainDisplayId)
            val controls = input?.let { AapControls(InputChannel(it, AapInputReports(parts.controls)).added()) }
            listener.onNote("input: the car ${if (controls?.hasKnob == true) "lists" else "doesn't list"} a rotary controller")
            if (input != null && controls != null) listener.onNote("input: display ${input.inputSourceService.displayId} panel " +
                "${controls.touchscreen?.let { "${it.width}x${it.height}" } ?: "none"} of ${inputServices.size} service(s)")
            openOnRequest()
            parts.onOffered(CarOffer(screen = screen, cluster = cluster, speakers = speakers, microphone = microphone, controls = controls,
                touch = input?.hasRealTouch() == true, route = route, media = media, phone = phone, bluetooth = bluetooth))
            noteUnopened()
            return channels
        }

        /** The main display, and the instrument cluster's if the car has one (display_type CLUSTER). */
        private fun openScreen(s: Service) {
            when (s.mediaSinkService.displayType.number) {
                0 -> if (screen == null) {
                    mainDisplayId = s.mediaSinkService.displayId
                    val codec = parts.pickVideoCodec(s.mediaSinkService.videoConfigsList.toVideoOffers(session))
                    screen = VideoChannel(s, AapScreenEvents(session, parts.screen, listener::onNote), codec.toMediaCodecType(),
                        allowDropOverflow = rules.dropOverflow, startOnFocus = rules.startVideoOnFocus).added()
                }
                1 -> if (cluster == null)
                    // Nothing starts the instrument cluster's picture when it stays silent, so that one goes with its Config.
                    cluster = VideoChannel(s, AapScreenEvents(session, parts.cluster()), allowDropOverflow = rules.dropOverflow).added()
            }
        }

        private fun openSpeaker(s: Service) {
            val sink = s.mediaSinkService
            val stream = sink.audioType.name.removePrefix("AUDIO_STREAM_")
            val codec = sink.availableType.name.removePrefix("MEDIA_CODEC_AUDIO_")
            when {
                // The official phone never uses telephony audio (calls stay on Bluetooth HFP).
                sink.audioType == AudioStreamType.AUDIO_STREAM_TELEPHONY -> Unit
                // An AAC sink is left closed only when a PCM one plays the stream (AudioSinks).
                AudioSinks.skip(s, services) -> listener.onNote("not using $stream sink #${s.id}: it asks for $codec, the PCM one plays it")
                else -> {
                    if (sink.availableType != MediaCodecType.MEDIA_CODEC_AUDIO_PCM)
                        listener.onNote("$stream sink #${s.id} asks for $codec and is the only one: sending it PCM")
                    speakers += AudioChannel(s, parts.speakers, allowDropOverflow = rules.dropOverflow).added()
                }
            }
        }

        /** Services AARE doesn't speak, opened because a rule says this car wants them open. */
        private fun openOnRequest() {
            for (s in services) {
                val kind = AapSession.serviceKind(s)
                if (rules.opens(kind) && !rules.skips(kind) && channels.none { it.id == s.id }) {
                    listener.onNote("vehicles.json: opening $kind#${s.id}")
                    PassiveChannel(s, kind).added()
                }
            }
        }

        /**
         * Some head units hold back the streams until every channel they listed is open: say which
         * ones stay closed, so a car that shows nothing can be read from the connection log.
         */
        private fun noteUnopened() {
            val unopened = services.filter { s -> channels.none { it.id == s.id } }
            if (unopened.isNotEmpty()) listener.onNote("not opening: " + unopened.joinToString { AapSession.serviceKind(it) + "#" + it.id })
        }
    }
}

/** A touch panel of the main screen that has a size: some cars list one without. */
private fun Service.hasRealTouch() = inputSourceService.touchscreenList.any { (it.width > 0 || it.height > 0) && !it.isSecondary }

/**
 * The input service of the display with [displayId]: one with a real touch panel, and not one of the
 * empty input services a car with several screens lists.
 */
private fun List<Service>.forDisplay(displayId: Int): Service? =
    firstOrNull { it.inputSourceService.displayId == displayId && it.hasRealTouch() } ?: firstOrNull { it.hasRealTouch() } ?: firstOrNull()

internal fun AapSession.State.toLinkStage(): LinkStage = when (this) {
    AapSession.State.VERSION -> LinkStage.ANSWERING
    AapSession.State.HANDSHAKE, AapSession.State.AUTH -> LinkStage.SECURING
    AapSession.State.DISCOVERY -> LinkStage.INTRODUCING
    AapSession.State.OPENING -> LinkStage.OPENING
    AapSession.State.RUNNING -> LinkStage.RUNNING
    AapSession.State.CLOSED -> LinkStage.ENDED
}

internal fun CertificateRefusal.toPhoneRefused() = PhoneRefused(explicit = explicit, notYetValid = notYetValid, expired = expired, words = toString())

internal fun ServiceDiscoveryResponse.toCarIntroduction(version: Pair<Int, Int>?) = CarIntroduction(
    identity = toIdentity(version),
    about = toCarAbout(),
    displayName = displayName,
    bluetoothAddress = channelsList.firstOrNull { it.hasBluetoothService() }?.bluetoothService?.carAddress,
    rightHandDrive = driverPosition == DriverPosition.DRIVER_POSITION_RIGHT,
)

/** From the head unit info block, or the older top-level fields when it's empty. */
internal fun ServiceDiscoveryResponse.toIdentity(version: Pair<Int, Int>?): HeadUnitIdentity {
    val hu = headunitInfo
    return HeadUnitIdentity(
        make = hu.make.ifEmpty { make }, model = hu.model.ifEmpty { model },
        name = AapSession.describe(this).substringBefore(" [").ifBlank { displayName },
        year = hu.year.ifEmpty { year }, headUnitMake = hu.headUnitMake.ifEmpty { headUnitMake },
        headUnitModel = hu.headUnitModel.ifEmpty { headUnitModel },
        headUnitBuild = hu.headUnitSoftwareBuild.ifEmpty { headUnitSoftwareBuild }, protocol = version,
    )
}

private class AapBluetooth(private val channel: BluetoothChannel) : CarBluetooth {
    override val carAddress: String get() = channel.carAddress
    override fun announceAgain(): Boolean = channel.announceAgain()
    override fun announce(phoneAddress: String): Boolean = channel.announce(phoneAddress)
    override fun answerDigits(match: Boolean): Boolean = channel.sendAuthenticationResult(
        if (match) MessageStatus.STATUS_SUCCESS else MessageStatus.STATUS_BLUETOOTH_AUTH_DATA_MISMATCH)
}

private class AapBluetoothEvents(private val listener: CarBluetoothListener) : BluetoothChannel.Listener {
    override fun onPairingResponse(alreadyPaired: Boolean, ok: Boolean) = listener.onPairingAnswer(alreadyPaired, ok)
    override fun onPairingDelayed() = listener.onPairingDelayed()
    override fun onAuthenticationData(authData: String) = listener.onDigits(authData)
}
