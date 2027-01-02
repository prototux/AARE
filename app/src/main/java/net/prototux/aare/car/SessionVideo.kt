package net.prototux.aare.car

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import net.prototux.aare.DiagLog
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.car.VideoChoice.chooseVideo
import net.prototux.aare.car.VideoChoice.defaultDensity
import net.prototux.aare.car.VideoChoice.describeOffers
import net.prototux.aare.car.VideoChoice.matchVideoCodec
import net.prototux.aare.car.VideoChoice.visibleSize
import net.prototux.aare.car.calibration.CalibrationController
import net.prototux.aare.car.calibration.TouchCalibration
import net.prototux.aare.link.CarScreen
import net.prototux.aare.link.CarScreenListener
import net.prototux.aare.link.ScreenArea
import net.prototux.aare.link.ScreenFocus
import net.prototux.aare.link.VideoCodecKind
import net.prototux.aare.link.VideoOffer
import net.prototux.aare.link.running
import net.prototux.aare.ui.car.CalibrationOverlay
import net.prototux.aare.video.BitrateController
import net.prototux.aare.video.CarScreenCaptureSink
import net.prototux.aare.video.ProjectionDisplay
import net.prototux.aare.video.VideoEncoder

/**
 * The car's picture in a [CarSession]: the encoder and the display the car UI is drawn on, where that UI
 * goes in the frame and where touches land (with the touch calibration), and asking the car for its
 * screen (video focus). [onPicture] hears once that the car shows the picture, or that it still
 * hasn't well after the video's start (main thread).
 */
internal class SessionVideo(
    shared: SessionShared,
    private val onPicture: (shown: Boolean) -> Unit,
    /** AARE asks the car again for its screen, or the car gives it; for the connection log. Any thread. */
    private val onScreen: (given: Boolean) -> Unit,
) : SessionPart(shared) {

    /** The main screen's channel, once the car listed it. */
    var channel: CarScreen? = null

    // @Volatile: written on main (startProjection), read on the AAP reader thread (input) and the
    // encoder callback thread; without it a restart can leave them seeing a stale display/mapper.
    @Volatile private var encoder: VideoEncoder? = null
    @Volatile var captureSink: CarScreenCaptureSink? = null
    @Volatile var recordCarScreen: Boolean = settings.video.recordCarScreen
    @Volatile var display: ProjectionDisplay? = null
    @Volatile var touch: TouchMapper? = null
    /** The video codec matched to this head unit (phone-hardware ∩ car-advertised), chosen at discovery. */
    @Volatile var videoCodec: VideoCodecKind = VideoCodecKind.H264
    @Volatile var videoDescription: String = ""
        private set

    /**
     * Asks the head unit to show its own UI (radio, vehicle settings), like Android Auto's "Exit".
     * Focus isn't dropped here: the head unit answers with a native VIDEO_FOCUS_NOTIFICATION (or
     * refuses, and projection carries on), and its projection icon gives the screen back later.
     * Any thread: sends only queue.
     */
    fun exitToCar() {
        val ch = channel ?: return
        if (!link.running || !ch.opened) return
        DiagLog.add("asking the car for its own screen")
        main.post { pictureShown() } // asked from the picture
        // Before the request: a retry due now must not ask for the projection back.
        startFocusAsk?.stop()
        main.removeCallbacks(startFocusCheck)
        ch.requestNativeFocus()
    }

    /** Matches the head unit's advertised video codecs against what this phone can hardware-encode. */
    fun pickVideoCodec(offers: List<VideoOffer>): VideoCodecKind {
        val kind = matchVideoCodec(offers.mapNotNull { it.codec }.toSet(), settings.video.forceH264) { VideoEncoder.hardwareEncodes(it) }
        val line = "video codec: ${kind.label} (car offers ${offers.map { it.codecName }.distinct().joinToString()}" +
            (if (settings.video.forceH264) ", H.264 forced" else "") + ")"
        Log.i(TAG, line)
        DiagLog.add(line)
        return kind
    }

    fun videoListener(rightHandDrive: Boolean) = object : CarScreenListener {
        override fun chooseOffer(offers: List<VideoOffer>, preferred: List<Int>): Int {
            offeredVideo = offers
            val limit = vehicleOverride?.maxHeight ?: settings.video.maxVideoHeight
            val chosen = chooseVideo(offers, preferred, limit,
                vehicleOverride?.prefer60fps ?: settings.video.prefer60fps, videoCodec, vehicleOverride?.videoResolutions)
            DiagLog.add("video sizes: car offers ${describeOffers(offers)}; limit ${limit}p, using #$chosen" +
                if (preferred.isEmpty()) "" else "; the car's order ${preferred.joinToString(" ") { "#$it" }}")
            return chosen
        }

        override fun onVideoStart(offer: VideoOffer) {
            main.post {
                if (closed) return@post
                try {
                    startProjection(offer, rightHandDrive)
                    startFocusAsk?.videoStarted(SystemClock.uptimeMillis())
                    videoWatch.onVideoStart()
                    main.removeCallbacks(videoFocusCheck)
                    main.postDelayed(videoFocusCheck, videoWatch.focusRetryMs)
                    main.removeCallbacks(notShownCheck)
                    main.postDelayed(notShownCheck, videoWatch.notShownMs + (startFocusAsk?.windowSeconds ?: 0L) * 1000)
                } catch (e: Exception) {
                    // Never crash the app over one car: end this session and say why.
                    Log.e(TAG, "can't start the projection", e)
                    status(context.getString(R.string.notif_status_cant_start_video, e.message))
                    link.stop()
                }
            }
        }

        override fun onVideoFocus(projected: Boolean) {
            DiagLog.add("video focus: ${if (projected) "projected" else "native"}")
            if (projected) onScreen(true)
            main.post {
                if (projected) logNextKeyFrame = true
                encoder?.setSuspended(!projected)
                display?.setInView(projected)
                // The encoder was paused while the car showed its own screen: time the stall check from here.
                videoWatch.frameAt(SystemClock.elapsedRealtime())
                if (projected) {
                    startFocusAsk?.stop()
                    main.removeCallbacks(startFocusCheck)
                    startVideoReports()
                    encoder?.requestKeyFrame()
                    display?.invalidate()
                }
            }
        }

        override fun onFocusMessage(focus: ScreenFocus, asked: Boolean, byItself: Boolean) {
            DiagLog.add("video focus: car ${if (asked) "asks for" else if (byItself) "goes by itself to" else "answers"} $focus")
            if (focus == ScreenFocus.PROJECTED || focus == ScreenFocus.PROJECTED_NO_INPUT_FOCUS) main.post { pictureShown() }
            // The car shows the projection after all: the "hasn't shown AARE" status goes. Only the car's
            // own message counts, not the start made without an answer.
            if (focus == ScreenFocus.PROJECTED) main.post {
                if (closed || !notShownNotice) return@post
                notShownNotice = false
                status(context.getString(R.string.notif_status_projecting_to, headUnitName))
            }
            // Its own screen, answering us before the projection was ever shown (askProjectionSeconds):
            // ask again until it hands it over. Not when the car itself asks for its own screen.
            if (focus == ScreenFocus.NATIVE && !asked) main.post {
                val ask = startFocusAsk ?: return@post
                if (closed || !ask.shouldAsk(SystemClock.uptimeMillis())) return@post
                main.removeCallbacks(startFocusCheck)
                main.postDelayed(startFocusCheck, ask.everyMs)
            }
        }

        override fun onKeyFrameNeeded() {
            encoder?.requestKeyFrame()
            display?.invalidate()
        }

        override fun onArea(area: ScreenArea, applied: () -> Unit) {
            // New insets or margins: lay the running projection out again with them. The video
            // size, frame rate and codec stay, so the encoder carries on with its stream (no new
            // codec config mid-session), keeping its running encoder.
            main.post {
                if (closed) return@post
                val updated = (videoOffer ?: return@post).copy(area = area)
                videoOffer = updated
                Log.i(TAG, "UI config update from the head unit:" + layoutOf(updated).describe())
                // Not projecting: the next start lays out with it.
                relayOut(updated, rightHandDrive)
                applied()
            }
        }
    }

    /** The offer the projection runs with (main thread), with the last area the car gave. */
    private var videoOffer: VideoOffer? = null
    /** Every resolution the car offered: a touch that is scaled maps against its largest, not the one chosen (#269). */
    @Volatile private var offeredVideo: List<VideoOffer> = emptyList()

    /** Where the UI goes in the frame (main thread). Compose state: a UI config update re-lays it out in place. */
    private val projectionLayout = mutableStateOf<ProjectionLayout?>(null)

    private fun densityOf(offer: VideoOffer) =
        vehicleOverride?.dpi ?: if (offer.density > 0) offer.density else defaultDensity(minOf(offer.width, offer.height))

    /** Where the UI goes: the car's area, or the visible area of the touch calibration saved for it. */
    private fun layoutOf(offer: VideoOffer) = carLayoutOf(offer).let { car ->
        touchCalibration?.margins(offer.width, offer.height)?.let { m -> car.withMargins(m[0], m[1], m[2], m[3]) } ?: car
    }

    /** The car's own area: its reported margins, or vehicles.json's. */
    private fun carLayoutOf(offer: VideoOffer) = ProjectionLayout.of(offer).let { base ->
        val o = vehicleOverride
        if (o?.widthMargin == null && o?.heightMargin == null) base
        else {
            // vehicles.json overrides the car's reported margins (split evenly, like the official phone).
            val fw = (o.widthMargin ?: (base.marginLeft + base.marginRight)).coerceIn(0, offer.width - 1)
            val fh = (o.heightMargin ?: (base.marginTop + base.marginBottom)).coerceIn(0, offer.height - 1)
            base.copy(marginLeft = fw / 2, marginRight = fw - fw / 2, marginTop = fh / 2, marginBottom = fh - fh / 2)
        }
    }

    /** Size, frame rate and density of the running projection, for [videoDescription]. */
    private var videoFormat = ""
    /** The running projection's pixel aspect (PixelAspect), for [showLayout]. */
    private var pixelAspect = 1f

    /** What the head unit draws itself (clock, signal, battery), so the car UI leaves it out. */
    private fun applyChrome(offer: VideoOffer) {
        // Here, not at discovery: an update of the area can change what the head unit draws.
        val chrome = offer.area.drawn
        if (chrome != runtime.headUnitChrome) Log.i(TAG, "the head unit draws its own: $chrome")
        runtime.headUnitChrome = chrome
    }

    /** Lays the car UI out in the frame: its size and density, and where touches land. */
    private fun showLayout(layout: ProjectionLayout, dpi: Int, rightHandDrive: Boolean) {
        // Non-square car pixels: laid out on the logical screen the car's pixels stretch back (PixelAspect).
        val (logicalWidth, logicalHeight) = PixelAspect.logicalSize(layout.contentWidth, layout.contentHeight, pixelAspect)
        // The density drawn at follows the shown layout, unless vehicles.json sets one (CarRuntime.applyDensity).
        runtime.showCarScreen(logicalWidth, logicalHeight, carDpi = dpi, vehicleDpi = vehicleOverride?.dpi)
        runtime.rightHandDrive = rightHandDrive
        projectionLayout.value = layout
        // The declared panel as-is (0 when the head unit declares none): for the log, and for a head unit
        // whose touches are scaled.
        val inputCh = touchSize
        val native = offeredVideo.map(::visibleSize).maxByOrNull { it.first.toLong() * it.second }
        touch = TouchMapper(inputCh?.first ?: 0, inputCh?.second ?: 0, layout,
            native?.first ?: layout.visibleWidth, native?.second ?: layout.visibleHeight,
            calibration = touchCalibration?.forPicture(layout.width, layout.height), scaled = vehicleOverride?.scalesTouches == true)
        // The calibration tool works on the frame with the car's own area (a run in progress ends).
        videoOffer?.let { calibration.onProjection(CalibrationController.Projection(layout.width, layout.height, carLayoutOf(it), touchCalibration)) }
    }

    /** Lays the running projection out again in place (same size, codec and encoder); nothing when not projecting. Main thread. */
    private fun relayOut(offer: VideoOffer, rightHandDrive: Boolean) {
        if (display == null) return
        val layout = layoutOf(offer)
        showLayout(layout, densityOf(offer), rightHandDrive)
        applyChrome(offer)
        videoDescription = videoFormat + layout.describe()
        display?.invalidate() // a frame with the new layout, which a UI config reply waits for
    }
    /** The touch calibration saved for this head unit, or null for the automatic mapping. */
    @Volatile var touchCalibration: TouchCalibration? = null

    val calibration = CalibrationController(object : CalibrationController.Host {
        override val car get() = runtime.ui.headUnitName.ifBlank { headUnitName }
        override val driving get() = runtime.ui.drivingRestricted
        override fun apply(c: TouchCalibration?) {
            runCatching { KnownHeadUnits(context).setCalibration(carKey, c, carName) }
                .onFailure { Log.w(TAG, "can't save the touch calibration", it) }
            touchCalibration = c
            // In place: the saved area moves the UI, the mapper takes the calibration.
            videoOffer?.let { if (!closed) relayOut(it, runtime.rightHandDrive) }
        }
    }, CalibrationController.Scheduler.of(main))

    private fun startProjection(offer: VideoOffer, rightHandDrive: Boolean) {
        teardownVideo()
        videoOffer = offer
        val w = offer.width
        val h = offer.height
        val fps = offer.fps
        val dpi = densityOf(offer)
        val layout = layoutOf(offer)
        // Non-square car pixels: the UI is laid out on a logical screen that the car's pixels
        // stretch back to the right shape (PixelAspect).
        val aspect = PixelAspect.factor(vehicleOverride?.pixelAspect, offer.pixelAspectE4, useReported = vehicleOverride?.reportedPixelAspect == true)
        pixelAspect = aspect
        videoFormat = "${w}x$h@$fps ${dpi}dpi" + (if (aspect != 1f) " pixel aspect $aspect" else "")
        videoDescription = videoFormat + layout.describe()
        net.prototux.aare.SessionAapLog.i("projection $videoDescription")
        touchCalibration?.let { DiagLog.add("calibration: using the one saved for ${carName}: ${it.describe()}") }

        val ch = channel ?: return
        recordCarScreen = settings.video.recordCarScreen
        // lateinit: the sink below needs to know whether its encoder is still the current one.
        lateinit var enc: VideoEncoder
        val projectionSink = object : VideoEncoder.Sink {
            private var frames = 0
            // Per stream: a restart (new config, encoder error) starts again from the full bitrate.
            private val abr = BitrateController(VideoEncoder.defaultBitrate(w, h, fps)) { encoder?.setBitrate(it) }
            override fun onCodecConfig(data: ByteArray, offset: Int, length: Int) {
                // The stream's profile, level and size (SPS, PPS): what a car's decoder may refuse.
                net.prototux.aare.SessionAapLog.i("video codec config, $length bytes: " + hex(data, offset, minOf(length, 64)))
                ch.sendCodecConfig(data, offset, length)
            }
            override fun onFrame(data: ByteArray, offset: Int, length: Int, ptsUs: Long, keyFrame: Boolean) {
                frames++
                videoWatch.frameAt(SystemClock.elapsedRealtime())
                if (frames == 1 || keyFrame && (frames < 100 || logNextKeyFrame) || frames % 600 == 0) {
                    // In the verbose log: whether frames flow, and whether the car had given focus (a black screen).
                    if (keyFrame) logNextKeyFrame = false
                    net.prototux.aare.SessionAapLog.i("video frame $frames (${if (keyFrame) "key, " else ""}$length bytes), focused=${ch.focused}, dropped=${ch.droppedFrames}")
                }
                ch.sendFrame(data, offset, length, ptsUs, keyFrame) { encoder?.recycle(it) }
                abr.onFrame(ch)
            }
            override fun onError(e: Exception) {
                net.prototux.aare.SessionAapLog.e("video encoder failed, restarting", e)
                main.post {
                    // The session ended, or this encoder was already replaced: nothing to restart.
                    if (closed || encoder !== enc) return@post
                    try {
                        if (!encoderRestarts.allow()) throw IllegalStateException("the encoder keeps failing", e)
                        startProjection(videoOffer ?: offer, rightHandDrive)
                    } catch (failure: Exception) {
                        // Same as a failed first start: end the session (onClosed tears it all down).
                        Log.e(TAG, "can't restart the projection", failure)
                        status(context.getString(R.string.notif_status_cant_start_video, failure.message))
                        link.stop()
                    }
                }
            }
        }
        val capture = CarScreenCaptureSink(
            context = context,
            mime = videoCodec.mime,
            width = w,
            height = h,
            upstream = projectionSink,
            isRecordingWanted = { recordCarScreen },
            requestKeyFrame = { encoder?.requestKeyFrame() },
            // The switch says whether it records: left on, it would promise a video that isn't being made.
            onRecordingOver = { main.post { if (!closed) settings.video.recordCarScreen = false } },
        )
        val limitFrameRate = vehicleOverride?.limitFrameRate != false
        enc = VideoEncoder(w, h, fps, kind = videoCodec, constantBitrate = settings.video.constantBitrateVideo,
            headersOnce = vehicleOverride?.videoHeadersOnce == true, limitFrameRate = limitFrameRate,
            softwareH264 = settings.video.forceH264 && settings.video.softwareH264Encoder, sink = capture)
        enc.start()
        encoder = enc
        captureSink = capture
        capture.start()

        showLayout(layout, dpi, rightHandDrive)
        applyChrome(offer)
        // Assigned before show(), so that a failing show() still has teardownVideo() release the display.
        val pd = ProjectionDisplay(context, w, h, dpi, enc.inputSurface, limitFrameRate) {
            val l = projectionLayout.value ?: layout
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                runtime.Root(Modifier.paddingPx(start = l.padLeft, top = l.padTop, end = l.padRight, bottom = l.padBottom).pixelAspect(aspect))
                // Over the whole frame, margins included: its first step moves them.
                CalibrationOverlay(Modifier.fillMaxSize())
            }
        }
        display = pd
        pd.show()
        videoWatch.frameAt(SystemClock.elapsedRealtime())
        main.removeCallbacks(stallCheck)
        main.postDelayed(stallCheck, videoWatch.stallCheckMs)
        // A restarted stream (encoder error, new layout) while the car shows it.
        if (ch.focused) startVideoReports()
    }

    /** An encoder that fails again and again ends the session rather than restart forever. */
    private val encoderRestarts = RestartLimiter(MAX_RESTARTS, RESTART_WINDOW_MS)

    /** When to ask the car again for the video focus, and when to redraw a quiet screen (elapsedRealtime). */
    private val videoWatch = VideoWatch()

    /**
     * Keeps frames coming on a still car screen. The encoder is asked to repeat the last frame
     * (KEY_REPEAT_PREVIOUS_FRAME_AFTER), but some encoders stop producing anything once the
     * picture doesn't change, and a head unit that gets no frames shows black. While the car shows
     * AARE's screen and nothing came out for a second ([VideoWatch]), the screen is redrawn, which
     * gives the encoder a new buffer. Main thread; runs while there is a projection.
     */
    private val stallCheck = object : Runnable {
        override fun run() {
            if (closed || display == null) return
            val action = videoWatch.onStallTick(SystemClock.elapsedRealtime(), focused = channel?.focused == true)
            if (action is VideoWatch.StallAction.Redraw) {
                action.line?.let { DiagLog.add(it) }
                display?.invalidate()
            }
            main.postDelayed(this, videoWatch.stallCheckMs)
        }
    }

    /** The next key frame goes to the log: the one sent because the car gave its screen (again). */
    @Volatile private var logNextKeyFrame = false
    private var videoReports = 0
    @Volatile var touches = 0

    /** The farthest a finger went down, per axis, as the car counts: tells in which size it counts ([TouchMapper.explain]). */
    @Volatile private var reachX = 0
    @Volatile private var reachY = 0

    /** From the link's reader thread only. */
    fun noteReach(p: net.prototux.aare.link.TouchPoint) {
        reachX = maxOf(reachX, p.x)
        reachY = maxOf(reachY, p.y)
    }

    /** Verbose log: how the car takes the video, more often right after it gave its screen. Main thread. */
    private val videoReport = object : Runnable {
        override fun run() {
            if (closed || display == null) return
            logVideo()
            main.postDelayed(this, videoReportDelayMs(++videoReports))
        }
    }

    private fun startVideoReports() {
        videoReports = 0
        main.removeCallbacks(videoReport)
        main.postDelayed(videoReport, videoReportDelayMs(0))
    }

    private fun logVideo() {
        channel?.let { net.prototux.aare.SessionAapLog.i("video: ${it.closingReport ?: it.report()}, $touches touches from the car${if (touches > 0) ", as far as $reachX,$reachY" else ""}") }
    }

    private fun teardownVideo() {
        main.removeCallbacks(stallCheck)
        main.removeCallbacks(videoReport)
        if (display != null) logVideo()
        display?.release(); display = null
        encoder?.stop(); encoder = null
        captureSink?.close(); captureSink = null
    }

    @Volatile var touchSize: Pair<Int, Int>? = null

    /**
     * The car answered with its own screen at connection: ask to be shown again (StartFocusAsk),
     * only for a car whose vehicles.json or Car quirks say so (askProjectionSeconds).
     */
    private val startFocusAsk: StartFocusAsk? by lazy {
        vehicleOverride?.askProjectionSeconds?.takeIf { it > 0 }?.let { StartFocusAsk(windowMs = it * 1000L) }
    }
    private val startFocusCheck = object : Runnable {
        override fun run() {
            val ch = channel ?: return
            val ask = startFocusAsk ?: return
            if (closed || ch.focused || !ask.started) return
            val now = SystemClock.uptimeMillis()
            if (!ask.shouldAsk(now)) {
                if (!ask.stopped) {
                    ask.stop()
                    DiagLog.add("video focus: still the car's own screen after ${ask.windowSeconds} s, no more asking")
                }
                return
            }
            DiagLog.add("video focus: the car shows its own screen, asking to be shown (${ask.secondsIn(now)} s of ${ask.windowSeconds} s)")
            askForScreen(ch)
            main.postDelayed(this, ask.everyMs)
        }
    }

    // The head unit normally answers the focus request sent with START. Some setups (Mazda with an
    // AAWireless dongle) sometimes never do, and the car screen stays black until the driver
    // switches to the car's own screen and back: ask again a few times while it has said nothing.
    // After the last one the stream starts anyway, as the car may be waiting for video before it
    // answers (from filipeniquini's VW Play fix, #162).
    /** The phone's status says the car hasn't shown AARE (the focus asks went unanswered); main thread. */
    private var notShownNotice = false

    private val videoFocusCheck = object : Runnable {
        override fun run() {
            val ch = channel ?: return
            if (closed) return
            when (val action = videoWatch.onFocusTick(ch.focusHeard)) {
                is VideoWatch.FocusAction.None -> Unit
                is VideoWatch.FocusAction.GaveUp -> {
                    DiagLog.add(action.line(startedAnyway = ch.assumeProjectedIfUnanswered()))
                    // Say what helps on the phone: such a car often shows the projection only after
                    // the driver switches to its own screen and back. Cleared by the car's answer.
                    notShownNotice = true
                    status(context.getString(R.string.notif_status_car_not_showing, headUnitName))
                }
                is VideoWatch.FocusAction.AskFocus -> {
                    DiagLog.add(action.line)
                    askForScreen(ch)
                    main.postDelayed(this, videoWatch.focusRetryMs)
                }
            }
        }
    }

    private fun askForScreen(ch: CarScreen) {
        ch.requestProjectedFocus()
        onScreen(false)
    }

    private fun pictureShown() {
        if (!closed && videoWatch.onShown()) onPicture(true)
    }

    /** Silent or on its own screen ("native") all along: both are a picture the driver doesn't see. */
    private val notShownCheck = Runnable {
        if (!closed && videoWatch.neverShown(touches)) onPicture(false)
    }

    /** The car answered who the phone is, which some wait for before they hand their screen over (main thread). */
    fun onPhoneAnswered() {
        val ch = channel ?: return
        if (closed || !videoWatch.askAfterPairing(touches)) return
        DiagLog.add("video focus: not shown yet and the car knows the phone now, asking once more")
        askForScreen(ch)
    }

    fun stop() {
        main.removeCallbacks(videoFocusCheck)
        main.removeCallbacks(notShownCheck)
        main.removeCallbacks(startFocusCheck)
        calibration.close()
        teardownVideo()
        // A recording left on ends with the car (saved above), so the next drive isn't recorded by surprise.
        if (settings.video.recordCarScreen) {
            recordCarScreen = false
            settings.video.recordCarScreen = false
            DiagLog.add("car screen recording: switched off with the car")
        }
    }

    companion object {
        /** Encoder restarts allowed in [RESTART_WINDOW_MS], for this display and the cluster's. */
        internal const val MAX_RESTARTS = 3
        internal const val RESTART_WINDOW_MS = 10_000L
    }
}

/** How long until video report [n] (0: the first) after the car gave its screen: soon at first, then one in 30 s. */
internal fun videoReportDelayMs(n: Int): Long = longArrayOf(1_000, 2_000, 7_000, 10_000).getOrElse(n) { 30_000 }

/** [length] bytes of [data] from [offset] in hex. */
internal fun hex(data: ByteArray, offset: Int, length: Int): String =
    (offset until offset + length).joinToString("") { "%02x".format(data[it]) }
