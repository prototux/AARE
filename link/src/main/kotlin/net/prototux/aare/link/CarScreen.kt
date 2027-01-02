package net.prototux.aare.link

/** The video codecs AARE can make, [mime] as MediaCodec calls them. */
enum class VideoCodecKind(val label: String, val mime: String) {
    H264("H.264", "video/avc"),
    H265("H.265", "video/hevc"),
    VP9("VP9", "video/x-vnd.on2.vp9"),
    AV1("AV1", "video/av01"),
}

/** What is on each side of a picture, in pixels, as the car says it: a number can make no sense (a negative one, or more than there is). */
data class Sides(val left: Int, val top: Int, val right: Int, val bottom: Int)

/** The status items of a car's bar: the clock, the phone's signal and its battery. */
data class CarChrome(val clock: Boolean, val phoneSignal: Boolean, val battery: Boolean) {
    override fun toString() = listOfNotNull("clock".takeIf { clock }, "phone signal".takeIf { phoneSignal },
        "battery level".takeIf { battery }).joinToString().ifEmpty { "none" }

    companion object {
        val ALL = CarChrome(clock = true, phoneSignal = true, battery = true)
        val NONE = CarChrome(clock = false, phoneSignal = false, battery = false)
    }
}

/** What the car does with the edges of the picture, which can change during a drive. */
data class ScreenArea(
    /** What it doesn't show on each side; null when it only gives totals ([VideoOffer.widthMargin]) or nothing. */
    val margins: Sides? = null,
    /** What it covers on each side of the part it shows: a rounded corner, its own bar. */
    val insets: Sides? = null,
    /** What it draws itself, so that the picture can leave it out. */
    val drawn: CarChrome = CarChrome.NONE,
)

/** One of the pictures a car takes. */
data class VideoOffer(
    val width: Int,
    val height: Int,
    val fps: Int,
    /** In dpi; 0 when the car gives none. */
    val density: Int = 0,
    /** Null for a codec AARE doesn't make. */
    val codec: VideoCodecKind? = VideoCodecKind.H264,
    /** The codec as the car's language calls it, for the connection log. */
    val codecName: String = codec?.name.orEmpty(),
    /** How many columns and rows of it the car doesn't show, both sides together. */
    val widthMargin: Int = 0,
    val heightMargin: Int = 0,
    /** The width of the car's pixels over their height, times 10,000; null when the car doesn't say. */
    val pixelAspectE4: Int? = null,
    val area: ScreenArea = ScreenArea(),
)

/** What a car shows, or wants to: the phone's picture, or its own screen. */
enum class ScreenFocus { PROJECTED, NATIVE, NATIVE_TRANSIENT, PROJECTED_NO_INPUT_FOCUS }

/** One of the car's screens: the main one, or the instrument cluster's. */
interface CarScreen {
    /** The car accepted it. */
    val opened: Boolean
    /** The car shows the phone's picture. */
    val focused: Boolean
    /** The car has said what it shows since the picture started. */
    val focusHeard: Boolean

    /** Asks the car to show the phone's picture. */
    fun requestProjectedFocus()
    /** Asks the car to show its own screen. */
    fun requestNativeFocus()
    /**
     * For a car that is only sent a picture once it shows it, and never said whether it does: starts
     * the picture as if it did. Whether that applied.
     */
    fun assumeProjectedIfUnanswered(): Boolean

    /** The codec's own configuration (SPS, PPS…), sent ahead of the first frame and again when the car needs it. */
    fun sendCodecConfig(data: ByteArray, offset: Int, length: Int)
    /** Sends a frame, with 10 bytes free before [offset]. [recycle] gets the buffer back, sent or not. */
    fun sendFrame(buf: ByteArray, offset: Int, length: Int, ptsUs: Long, keyFrame: Boolean, recycle: (ByteArray) -> Unit)

    // How well the car and the link to it keep up, for the bitrate.
    /** The car doesn't confirm what it takes. */
    val ackless: Boolean
    /** The car drops what it can't take by itself. */
    val dropsOverflow: Boolean
    /** Frames that wait for the car to take earlier ones. */
    val pendingFrames: Int
    /** How often too many waited, and were dropped. */
    val congestionDrops: Long
    /** From a frame sent to the car's word that it took it, in ms. */
    val ackLatencyMs: Long
    /** From a frame handed over to it being on its way, in ms: grows when the link is full. */
    val sendLatencyMs: Long

    // For the connection log.
    val droppedFrames: Long
    /** How the car takes the running picture. */
    fun report(): String
    /** [report] as the connection ended, null before. */
    val closingReport: String?
}

/** What a car says about one of its screens. Called on the connection's own threads. */
interface CarScreenListener {
    /** Which of [offers] to send; the car prefers those at [preferred], when it gives any. */
    fun chooseOffer(offers: List<VideoOffer>, preferred: List<Int>): Int
    /** The picture starts, or starts again, as [offer]. */
    fun onVideoStart(offer: VideoOffer)
    /** The car shows the picture, or doesn't any more. When it does, it needs a key frame. */
    fun onVideoFocus(projected: Boolean)
    /** Frames were dropped to catch up: the next one sent must be a key frame. */
    fun onKeyFrameNeeded()
    /** The car changed what it does with the edges: lay the picture out with [area], then call [applied]. */
    fun onArea(area: ScreenArea, applied: () -> Unit) = applied()
    /** What the car said it shows, before it's acted on; [asked] when it was a request and not an answer, [byItself] when nobody asked. For the log. */
    fun onFocusMessage(focus: ScreenFocus, asked: Boolean, byItself: Boolean = false) {}
}
