package net.prototux.aare.carplay.link

import kotlin.math.abs
import net.prototux.aare.carplay.net.ScreenSender
import net.prototux.aare.carplay.session.CarDisplay
import net.prototux.aare.link.CarScreen
import net.prototux.aare.link.ScreenArea
import net.prototux.aare.link.VideoCodecKind
import net.prototux.aare.link.VideoOffer

/** The car's main screen, as the app knows any. */
internal class PlayScreen(
    display: CarDisplay,
    /** What it shows, best first. H.264 is always there, for phones that can't make the others. */
    codecs: List<VideoCodecKind> = listOf(VideoCodecKind.H264),
    private val takeIt: () -> Unit, private val leaveIt: () -> Unit,
) : CarScreen {
    /** The car states the size, and the phone follows. */
    val offers = codecs.map { VideoOffer(display.width, display.height, display.fps, density = density(display), codec = it, area = ScreenArea(insets = display.covered)) }
    /** The one that is used. */
    var offer = offers.last()
        private set

    fun use(codec: VideoCodecKind) { offer = offers.firstOrNull { it.codec == codec } ?: offers.last() }

    @Volatile var sender: ScreenSender? = null
        set(its) { its?.h265 = offer.codec == VideoCodecKind.H265; field = its }
    @Volatile override var focused = false
    override val opened get() = sender != null
    /** The phone has the screen until the car takes it, and hears of it then. */
    override val focusHeard get() = opened

    override fun requestProjectedFocus() = takeIt()
    override fun requestNativeFocus() = leaveIt()
    override fun assumeProjectedIfUnanswered() = false

    override fun sendCodecConfig(data: ByteArray, offset: Int, length: Int) { sender?.configure(data, offset, length) }

    override fun sendFrame(buf: ByteArray, offset: Int, length: Int, ptsUs: Long, keyFrame: Boolean, recycle: (ByteArray) -> Unit) {
        // While the car shows something else there's nobody to see it.
        if (focused) sender?.send(buf, offset, length, madeAt(ptsUs, System.nanoTime()), keyFrame)
        recycle(buf)
    }

    // The connection itself is all that tells how the car keeps up: it confirms nothing.
    override val ackless get() = true
    override val dropsOverflow get() = true
    override val pendingFrames get() = sender?.backlog ?: 0
    override val congestionDrops get() = sender?.dropped ?: 0
    override val ackLatencyMs get() = 0L
    override val sendLatencyMs get() = sender?.latencyMs ?: 0

    override val droppedFrames get() = congestionDrops
    override fun report() = sender?.run { "sent $sent, $backlog waiting, dropped $dropped, last on its way after $latencyMs ms" } ?: "not open"
    @Volatile override var closingReport: String? = null

    internal companion object {
        private const val MM_PER_INCH = 25.4

        /** In dpi; 0 when the car doesn't say how large it is. */
        fun density(display: CarDisplay): Int = display.widthMm?.let { (display.width * MM_PER_INCH / it).toInt() } ?: 0

        /** When a picture was made, by the phone's clock. Encoders mostly go by it too, but don't have to. */
        fun madeAt(ptsUs: Long, now: Long): Long = (ptsUs * 1000).let { if (abs(now - it) < 1_000_000_000L) it else now }
    }
}
