package net.prototux.aare.carplay.link

import java.io.IOException
import net.prototux.aare.carplay.input.InputDevice
import net.prototux.aare.carplay.input.InputEvent
import net.prototux.aare.carplay.meeting.Receiver
import net.prototux.aare.carplay.net.CarNetwork
import net.prototux.aare.carplay.net.CarPlayConnection
import net.prototux.aare.carplay.net.ConnectionListener
import net.prototux.aare.carplay.net.ScreenSender
import net.prototux.aare.carplay.net.SessionSettings
import net.prototux.aare.carplay.net.SoundSender
import net.prototux.aare.carplay.pairing.PairedCar
import net.prototux.aare.carplay.session.Activity
import net.prototux.aare.carplay.session.CarDisplay
import net.prototux.aare.carplay.session.CarInfo
import net.prototux.aare.carplay.session.SessionEnd
import net.prototux.aare.carplay.session.showsOnlyH265
import net.prototux.aare.carplay.sound.SoundUse
import net.prototux.aare.link.CarAbout
import net.prototux.aare.link.CarControls
import net.prototux.aare.link.CarFeedback
import net.prototux.aare.link.CarFocus
import net.prototux.aare.link.CarIntroduction
import net.prototux.aare.link.CarKeyReport
import net.prototux.aare.link.CarLink
import net.prototux.aare.link.CarLinkListener
import net.prototux.aare.link.CarNotices
import net.prototux.aare.link.CarOffer
import net.prototux.aare.link.CarParts
import net.prototux.aare.link.CarReadings
import net.prototux.aare.link.CarSensor
import net.prototux.aare.link.CarScreenListener
import net.prototux.aare.link.CarSoundFocus
import net.prototux.aare.link.CarTouchpad
import net.prototux.aare.link.CarTouchscreen
import net.prototux.aare.link.FocusRequest
import net.prototux.aare.link.FocusState
import net.prototux.aare.link.HeadUnitIdentity
import net.prototux.aare.link.LinkEnd
import net.prototux.aare.link.LinkStage
import net.prototux.aare.link.SoundFormat
import net.prototux.aare.link.VideoCodecKind

/** What a car may turn out not to take, see [CarPlayLink]. */
enum class CarPart { MICROPHONE, CLUSTER }

/** A connection over CarPlay to the car at [receiver], on its own Wi-Fi. */
class CarPlayLink(
    network: CarNetwork,
    receiver: Receiver,
    private val settings: SessionSettings,
    /** The car's, over which the two met. */
    private val bluetoothAddress: String?,
    private val listener: CarLinkListener,
    /** Keep this car, to be recognized next time. */
    private val remember: (PairedCar) -> Unit,
    /** The phone's sound goes through the car. Asked once the car is known. */
    private val soundThroughCar: () -> Boolean = { true },
    /** For a car that doesn't tell its name: what it's called over Bluetooth. */
    private val knownAs: String = "",
    /** The car ended the session over this part of it. Keep that for [net.prototux.aare.carplay.session.SessionHabits]. */
    private val onBreaks: (CarPart) -> Unit = {},
) : CarLink {
    private val connection = CarPlayConnection(network, receiver, settings, Events())

    @Volatile override var stage = LinkStage.ANSWERING
        private set
    override val answered get() = stage != LinkStage.ANSWERING && (stage != LinkStage.ENDED || endedDuring != LinkStage.ANSWERING)
    override val introduced get() = parts != null
    /** Nothing in the protocol tells it. */
    override val roundTripMs get() = -1L

    private var endedDuring = LinkStage.ANSWERING
    @Volatile private var parts: CarParts? = null
    private lateinit var screen: PlayScreen
    private var cluster: PlayScreen? = null
    private var clusterListener: CarScreenListener? = null
    @Volatile private var clusterShown = false
    private var speakers: Map<SoundUse, PlaySpeaker> = emptyMap()
    private var microphone: PlayMicrophone? = null
    @Volatile private var phoneHasSound = true

    override fun start() = connection.start()
    override fun stop() = connection.close()
    override fun stopForWirelessOff() = stop()

    // ------------------------------------------------------------------ what the app wants

    override val soundFocus = CarSoundFocus { request, _ ->
        connection.tell { now ->
            // The car only says when it takes the sound, so the phone's own state is the answer.
            when (request) {
                FocusRequest.MUSIC -> { takeSound(now); answer(FocusState.GAIN) }
                // Prompts have a stream of their own, over whatever the car plays.
                FocusRequest.PROMPT -> answer(if (phoneHasSound) FocusState.GAIN else FocusState.GAIN_TRANSIENT_GUIDANCE_ONLY)
                FocusRequest.RELEASE -> answer(FocusState.LOSS)
            }
        }
    }

    private fun answer(state: FocusState) = listener.onSoundFocus(CarFocus(state, unsolicited = false))

    override val notices = object : CarNotices {
        override fun guiding(byPhone: Boolean) = connection.tell { phoneDoes(Activity.GUIDANCE, byPhone, it) }
        override fun listening(on: Boolean) = connection.tell { phoneDoes(Activity.SPEECH, on, it) }
        /** The car reads that from Bluetooth. */
        override fun battery(percent: Int, critical: Boolean, secondsLeft: Int?) {}
    }

    private class Controls(devices: List<InputDevice>, display: CarDisplay) : CarControls {
        override val touchscreen = if (devices.any { it.isTouchscreen }) CarTouchscreen(display.width, display.height) else null
        override val touchpad: CarTouchpad? = devices.firstNotNullOfOrNull { it.touchpad }
        override val hasKnob = devices.any { it.hasKnob }
        override fun give(feedback: CarFeedback) {}
    }

    // ------------------------------------------------------------------ what the car does

    private inner class Events : ConnectionListener {
        override fun onPaired(car: PairedCar) { stage = LinkStage.SECURING; remember(car) }

        override fun onCar(car: CarInfo, controls: List<InputDevice>, cluster: CarDisplay?) {
            stage = LinkStage.OPENING
            val display = car.screen ?: return
            val its = listener.onCar(introduction(car))
            val h265 = showsOnlyH265(car.receiver, car.manufacturer, car.model, car.name, knownAs)
            screen = PlayScreen(display, if (h265) listOf(VideoCodecKind.H265, VideoCodecKind.H264) else listOf(VideoCodecKind.H264), takeIt = { connection.tell { takeScreen(it) } }, leaveIt = { connection.tell { showCar(it) } })
            speakers = (if (soundThroughCar()) listOf(SoundUse.MUSIC, SoundUse.PROMPT) else emptyList()).mapNotNull { use -> car.sound.output(use)?.let { use to speaker(use, it.sound) } }.toMap()
            microphone = car.sound.input(SoundUse.ASSISTANT)?.sound?.takeIf { settings.habits.microphone }?.let { format ->
                PlayMicrophone(format, ask = { connection.tell { openMicrophone(it) } }, leave = { connection.tell { closeMicrophone(it) } })
            }
            this@CarPlayLink.cluster = cluster?.let { PlayScreen(it, takeIt = {}, leaveIt = {}) }
            if (cluster != null) clusterListener = its.cluster()
            parts = its
            val input = Controls(controls, display)
            its.onOffered(CarOffer(screen = screen, cluster = this@CarPlayLink.cluster, speakers = speakers.values.toList(), controls = input, touch = input.touchscreen != null, microphone = microphone,
                route = settings.accessory?.news?.guidance, media = settings.accessory?.news?.media))
            screen.use(its.pickVideoCodec(screen.offers))
            if (h265 && screen.offer.codec != VideoCodecKind.H265) listener.onNote("this screen is known to show only H.265, and the phone sends ${screen.offer.codec?.label}: it may stay black")
            its.screen.chooseOffer(listOf(screen.offer), emptyList())
            if (car.night != null || car.limited != null) read(car.night, car.limited)
        }

        private fun speaker(use: SoundUse, format: SoundFormat) = PlaySpeaker(use, format,
            open = { connection.tell { openSound(use, it) } },
            close = { connection.tell { closeSound(use, it); lowerMusic(false, it) } })

        override fun onScreen(display: CarDisplay, screen: ScreenSender) {
            if (!display.cluster) { this@CarPlayLink.screen.sender = screen; return }
            val (its, to) = (cluster ?: return) to (clusterListener ?: return)
            screen.shown = clusterShown
            its.sender = screen
            its.focused = true
            to.onVideoStart(its.offer)
            to.onVideoFocus(true)
        }

        override fun onClusterShown(on: Boolean) { clusterShown = on; cluster?.sender?.shown = on }

        override fun onRunning() {
            stage = LinkStage.RUNNING
            val its = parts ?: return
            screen.focused = true
            its.screen.onVideoStart(screen.offer)
            its.screen.onVideoFocus(true)
            speakers.values.forEach(its.speakers::onReady)
            microphone?.ready()
            listener.onRunning()
        }

        override fun onSound(sound: SoundSender) {
            val use = sound.stream.use
            speakers[use]?.opened(sound)
            if (use == SoundUse.PROMPT) connection.tell { lowerMusic(true, it) }
        }

        override fun onNoSound(use: SoundUse, why: String) = listener.onNote("no ${use.name.lowercase()} in the car: $why")

        override fun onSoundPaused(use: SoundUse) { speakers[use]?.paused() }

        override fun onMicrophone(pcm: ByteArray) { parts?.let { microphone?.heard(pcm, it.microphone) } }

        override fun onNoMicrophone(why: String) {
            listener.onNote("no microphone in the car: $why")
            parts?.let { microphone?.refused(it.microphone) }
        }

        override fun onScreenOwner(phone: Boolean) { screen.focused = phone; parts?.screen?.onVideoFocus(phone) }

        override fun onSoundOwner(phone: Boolean, forNow: Boolean) {
            phoneHasSound = phone
            listener.onSoundFocus(CarFocus(if (phone) FocusState.GAIN else if (forNow) FocusState.LOSS_TRANSIENT else FocusState.LOSS, unsolicited = true))
        }

        override fun onKeyFrameNeeded(cluster: Boolean) {
            val its = parts ?: return
            (if (cluster) this@CarPlayLink.cluster else screen)?.sender?.startAnew()
            (if (cluster) clusterListener else its.screen)?.onKeyFrameNeeded()
        }

        override fun onInput(event: InputEvent) {
            val to = parts?.controls ?: return
            when (event) {
                is InputEvent.Touch -> to.onTouch(event.touch)
                is InputEvent.Pad -> to.onTouchpad(event.touch)
                is InputEvent.Keys -> to.onKeys(event.keys)
                is InputEvent.Turn -> to.onTurns(listOf(event.steps))
            }
        }

        override fun onVoiceButton() { parts?.controls?.run { for (down in listOf(true, false)) onKeys(listOf(CarKeyReport(KEYCODE_SEARCH, down))) } }
        override fun onShowPhone(address: String?) = listener.onNote("the car asked for the phone's screen${address?.let { " at $it" }.orEmpty()}")
        override fun onNight(on: Boolean) = read(night = on)
        override fun onLimited(on: Boolean) = read(limited = on)
        override fun onNote(line: String) = listener.onNote(line)

        override fun onEnded(end: SessionEnd) {
            if (!end.wanted && microphone?.brokeTheSession == true) onBreaks(CarPart.MICROPHONE)
            if (end.overCluster) onBreaks(CarPart.CLUSTER)
            endedDuring = end.during
            stage = LinkStage.ENDED
            if (parts != null) { screen.closingReport = screen.report(); screen.focused = false; cluster?.focused = false }
            listener.onEnded(LinkEnd(end.why, error = if (end.wanted || end.carSaidGoodbye) null else IOException(end.why), during = end.during, carSaidGoodbye = end.carSaidGoodbye))
        }
    }

    private fun read(night: Boolean? = null, limited: Boolean? = null) {
        parts?.readings?.onReadings(CarReadings(nightMode = night, drivingStatus = limited?.let { if (it) EVERY_LIMIT else 0 }))
    }

    private fun introduction(car: CarInfo): CarIntroduction {
        val sensors = setOfNotNull(CarSensor.NIGHT_MODE.takeIf { car.night != null }, CarSensor.DRIVING_STATUS.takeIf { car.limited != null })
        val name = listOf(car.manufacturer, car.model).filter { it.isNotBlank() }.joinToString(" ").ifEmpty { car.name.ifBlank { knownAs } }
        return CarIntroduction(
            HeadUnitIdentity(make = car.manufacturer, model = car.model, name = name, headUnitBuild = car.firmware, headUnitModel = car.receiver),
            CarAbout(car.manufacturer, car.model, sensors = sensors),
            displayName = car.name.ifBlank { knownAs }, bluetoothAddress = bluetoothAddress, rightHandDrive = car.rightHandDrive,
        )
    }

    private companion object {
        /** Android's, which the car's voice button sends in every protocol here. */
        const val KEYCODE_SEARCH = 84
        /** No video, no keyboard, short lists: a car that limits says it of all. */
        const val EVERY_LIMIT = 31
    }
}
