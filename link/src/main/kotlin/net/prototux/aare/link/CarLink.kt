package net.prototux.aare.link

/** How far a connection to a car has come, in order. */
enum class LinkStage {
    /** Nothing from the car yet. */
    ANSWERING,
    /** It answered; the two are making the connection safe. */
    SECURING,
    /** It's saying who it is and what it has. */
    INTRODUCING,
    /** What the phone wants of it is being opened. */
    OPENING,
    RUNNING,
    ENDED,
}

/**
 * One connection to a car, in whatever protocol the car speaks. It tells its [CarLinkListener] who
 * the car is and what it offers, and hands over each part (the screen, the speakers, the controls)
 * as one of this package's types. Nothing here blocks; any thread.
 */
interface CarLink {
    val stage: LinkStage
    /** The car has answered at all: this connection reaches one. */
    val answered: Boolean
    /** The car has said what it has: the connection itself works, whatever happens next. */
    val introduced: Boolean
    /**
     * So far the car only checked whether this phone can project, and was told that it can: it connects for real later,
     * maybe on this very link. Until then the connection waits for it, or ends.
     */
    val onlyChecked: Boolean get() = false
    /** The last round trip, in ms; -1 before the first one. */
    val roundTripMs: Long
    val soundFocus: CarSoundFocus
    val notices: CarNotices

    fun start()
    /** Ends it politely. [CarLinkListener.onEnded] follows. */
    fun stop()
    /** The same, telling the car that the user turned wireless off, if it knows that reason. */
    fun stopForWirelessOff()
}

val CarLink.running: Boolean get() = stage == LinkStage.RUNNING

/** What happens on a [CarLink]. Called on the connection's own thread, which must not be held up. */
interface CarLinkListener {
    /** A line for the connection log. */
    fun onNote(line: String)
    /** The car said who it is. What it has comes next, to the parts returned. */
    fun onCar(car: CarIntroduction): CarParts
    /** Instead of [onCar]: the car only wanted to know whether this phone can project ([CarLink.onlyChecked]). */
    fun onSupportCheck() {}
    /** Everything the phone asked for has been answered. */
    fun onRunning()
    fun onSoundFocus(focus: CarFocus)
    /** Once, from any thread. */
    fun onEnded(end: LinkEnd)
}

/** Who takes each of the things a car can have. Called like [CarLinkListener], before any of them opens. */
interface CarParts {
    val screen: CarScreenListener
    /** For the screen's stream: one of the codecs in the car's [offers]. Only asked with a screen. */
    fun pickVideoCodec(offers: List<VideoOffer>): VideoCodecKind
    /** For a second screen, the instrument cluster's. Only asked of a car that has one. */
    fun cluster(): CarScreenListener
    val speakers: CarSpeakerListener
    val microphone: CarMicListener
    val controls: CarInputListener
    val readings: CarReadingsListener
    /** The car's own call buttons. */
    fun onPhoneButton(button: CarPhoneButton)
    val bluetooth: CarBluetoothListener
    /** The phone's Bluetooth address to tell the car; null, and it isn't told, when it isn't known. Only asked of a car with Bluetooth. */
    fun phoneBluetoothAddress(): String?

    /** All the car has that the phone wants, about to open. */
    fun onOffered(offer: CarOffer)
}

/** What a car offers, null or empty for what it hasn't. */
class CarOffer(
    val screen: CarScreen? = null,
    val cluster: CarScreen? = null,
    val speakers: List<CarSpeaker> = emptyList(),
    val microphone: CarMic? = null,
    val controls: CarControls? = null,
    /** The main screen can be touched. */
    val touch: Boolean = false,
    val route: CarRouteDisplay? = null,
    val media: CarMediaDisplay? = null,
    val phone: CarPhoneDisplay? = null,
    val bluetooth: CarBluetooth? = null,
)

/** How a connection ended. */
class LinkEnd(
    val reason: String,
    /** What went wrong; null when either side ended it in order. */
    val error: Throwable?,
    /** The stage it ended in. */
    val during: LinkStage,
    val carSaidGoodbye: Boolean = false,
    /** The phone turned the car down, for its certificate or for having none. */
    val carRefused: Boolean = false,
    /** ...and the user can trust it. */
    val untrusted: UntrustedCar? = null,
    val phoneRefused: PhoneRefused? = null,
    /** The link itself failed: a read or a write on it did. Not when either side ended it, nor when what the car sent made no sense. */
    val linkLost: Boolean = false,
)
