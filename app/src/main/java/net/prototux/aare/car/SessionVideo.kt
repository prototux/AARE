package net.prototux.aare.car

import aap_protobuf.service.media.shared.message.UiConfigOuterClass.UiConfig
import aap_protobuf.service.media.sink.message.VideoConfigurationOuterClass.VideoConfiguration
import aap_protobuf.service.media.sink.message.VideoFrameRateTypeOuterClass.VideoFrameRateType
import aap_protobuf.service.media.video.message.VideoFocusModeOuterClass.VideoFocusMode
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
import net.prototux.aare.aap.AapSession
import net.prototux.aare.aap.channels.VideoChannel
import net.prototux.aare.car.VideoChoice.chooseVideo
import net.prototux.aare.car.VideoChoice.configCodec
import net.prototux.aare.car.VideoChoice.defaultDensity
import net.prototux.aare.car.VideoChoice.describeOffers
import net.prototux.aare.car.VideoChoice.matchVideoCodec
import net.prototux.aare.car.VideoChoice.resolution
import net.prototux.aare.car.VideoChoice.videoType
import net.prototux.aare.car.VideoChoice.visibleSize
import net.prototux.aare.car.calibration.CalibrationController
import net.prototux.aare.car.calibration.TouchCalibration
import net.prototux.aare.ui.car.CalibrationOverlay
import net.prototux.aare.video.BitrateController
import net.prototux.aare.video.CarScreenCaptureSink
import net.prototux.aare.video.ProjectionDisplay
import net.prototux.aare.video.VideoCodecKind
import net.prototux.aare.video.VideoEncoder

/**
 * The car's picture in a [CarSession]: the encoder and the display the car UI is drawn on, where that UI
 * goes in the frame and where touches land (with the touch calibration), and asking the car for its
 * screen (video focus).
 */
internal class SessionVideo(shared: SessionShared) : SessionPart(shared) {

    /** The main screen's channel, once the car listed it. */
    var channel: VideoChannel? = null

    // @Volatile: written on main (startProjection), read on the AAP reader thread (input) and the
    // encoder callback thread; without it a restart can leave them seeing a stale display/mapper.
    @Volatile private var encoder: VideoEncoder? = null
    @Volatile var captureSink: CarScreenCaptureSink? = null
    @Volatile var recordCarScreen: Boolean = settings.recordCarScreen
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
        if (aap.state != AapSession.State.RUNNING || !ch.opened) return
        DiagLog.add("asking the car for its own screen")
        // Before the request: a retry due now must not ask for the projection back.
        startFocusAsk?.stop()
        main.removeCallbacks(startFocusCheck)
        ch.requestNativeFocus()
    }

    /** Matches the head unit's advertised video codecs against what this phone can hardware-encode. */
    fun pickVideoCodec(configs: List<VideoConfiguration>): VideoCodecKind {
        val advertised = configs.map(::configCodec).toSet()
        val kind = matchVideoCodec(advertised, settings.forceH264) { VideoEncoder.hardwareEncodes(it) }
        val line = "video codec: ${kind.label} (car offers ${advertised.joinToString { it.name.removePrefix("MEDIA_CODEC_VIDEO_") }}" +
            (if (settings.forceH264) ", H.264 forced" else "") + ")"
        Log.i(TAG, line)
        DiagLog.add(line)
        return kind
    }

    fun videoListener(rightHandDrive: Boolean) = object : VideoChannel.Listener {
        override fun chooseConfiguration(configs: List<VideoConfiguration>, preferred: List<Int>): Int {
            offeredVideo = configs
            val limit = vehicleOverride?.maxHeight ?: settings.maxVideoHeight
            val chosen = chooseVideo(configs, preferred, limit,
                vehicleOverride?.prefer60fps ?: settings.prefer60fps, videoType(videoCodec), vehicleOverride?.videoResolutions)
            DiagLog.add("video sizes: car offers ${describeOffers(configs)}; limit ${limit}p, using #$chosen")
            return chosen
        }

        override fun onVideoStart(index: Int, config: VideoConfiguration) {
            main.post {
                if (closed) return@post
                try {
                    startProjection(config, rightHandDrive)
                    startFocusAsk?.videoStarted(SystemClock.uptimeMillis())
                    videoWatch.onVideoStart()
                    main.removeCallbacks(videoFocusCheck)
                    main.postDelayed(videoFocusCheck, videoWatch.focusRetryMs)
                } catch (e: Exception) {
                    // Never crash the app over one car: end this session and say why.
                    Log.e(TAG, "can't start the projection", e)
                    status(context.getString(R.string.notif_status_cant_start_video, e.message))
                    aap.stop()
                }
            }
        }

        override fun onVideoFocus(projected: Boolean) {
            DiagLog.add("video focus: ${if (projected) "projected" else "native"}")
            main.post {
                if (projected) logNextKeyFrame = true
                encoder?.setSuspended(!projected)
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

        override fun onVideoFocusMessage(mode: VideoFocusMode, asked: Boolean) {
            DiagLog.add("video focus: car ${if (asked) "asks for" else "answers"} ${mode.name.removePrefix("VIDEO_FOCUS_")}")
            // The car shows the projection after all: the "hasn't shown AARE" status goes. Only the car's
            // own message counts, not the start a quirk makes without an answer (startVideoOnFocus).
            if (mode == VideoFocusMode.VIDEO_FOCUS_PROJECTED) main.post {
                if (closed || !notShownNotice) return@post
                notShownNotice = false
                status(context.getString(R.string.notif_status_projecting_to, headUnitName))
            }
            // Its own screen, answering us before the projection was ever shown (askProjectionSeconds):
            // ask again until it hands it over. Not when the car itself asks for its own screen.
            if (mode == VideoFocusMode.VIDEO_FOCUS_NATIVE && !asked) main.post {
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

        override fun onUiConfig(config: UiConfig, applied: () -> Unit) {
            // New insets or margins: lay the running projection out again with them. The video
            // size, frame rate and codec stay, so the encoder carries on with its stream (no new
            // codec config mid-session), keeping its running encoder.
            main.post {
                if (closed) return@post
                val updated = (videoConfig ?: return@post).toBuilder().setUiConfig(config).build()
                videoConfig = updated
                val (w, h) = resolution(updated.codecResolution)
                Log.i(TAG, "UI config update from the head unit:" + layoutOf(updated, w, h).describe())
                // Not projecting: the next start lays out with it.
                relayOut(updated, rightHandDrive)
                applied()
            }
        }
    }

    /** The configuration the projection runs with (main thread), for UI config updates. */
    private var videoConfig: VideoConfiguration? = null
    /** Every resolution the car offered: touch maps against its largest, not the one chosen (#269). */
    @Volatile private var offeredVideo: List<VideoConfiguration> = emptyList()

    /** Where the UI goes in the frame (main thread). Compose state: a UI config update re-lays it out in place. */
    private val projectionLayout = mutableStateOf<ProjectionLayout?>(null)

    private fun densityOf(config: VideoConfiguration, w: Int, h: Int) =
        vehicleOverride?.dpi ?: if (config.density > 0) config.density else defaultDensity(minOf(w, h))

    /** Where the UI goes: the car's area, or the visible area of the touch calibration saved for it. */
    private fun layoutOf(config: VideoConfiguration, w: Int, h: Int) = carLayoutOf(config, w, h).let { car ->
        touchCalibration?.margins(w, h)?.let { m -> car.withMargins(m[0], m[1], m[2], m[3]) } ?: car
    }

    /** The car's own area: its reported margins, or vehicles.json's. */
    private fun carLayoutOf(config: VideoConfiguration, w: Int, h: Int) = ProjectionLayout.of(config, w, h).let { base ->
        val o = vehicleOverride
        if (o?.widthMargin == null && o?.heightMargin == null) base
        else {
            // vehicles.json overrides the car's reported margins (split evenly, like the official phone).
            val fw = (o.widthMargin ?: (base.marginLeft + base.marginRight)).coerceIn(0, w - 1)
            val fh = (o.heightMargin ?: (base.marginTop + base.marginBottom)).coerceIn(0, h - 1)
            base.copy(marginLeft = fw / 2, marginRight = fw - fw / 2, marginTop = fh / 2, marginBottom = fh - fh / 2)
        }
    }

    /** Size, frame rate and density of the running projection, for [videoDescription]. */
    private var videoFormat = ""
    /** The running projection's pixel aspect (PixelAspect), for [showLayout]. */
    private var pixelAspect = 1f

    /** What the head unit draws itself (clock, signal, battery), so the car UI leaves it out. */
    private fun applyChrome(config: VideoConfiguration) {
        // Here, not at discovery: a UI config update can change what the head unit draws.
        val chrome = CarChrome.drawnByHeadUnit(aap.headUnitAtLeast(4, 3), aap.uiChrome?.bits ?: 0, config.uiConfig.uiElementsList)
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
        // Pass the declared panel as-is (0 when the head unit declares none); the mapper resolves
        // the source resolution, including 0x0, visible-pixel and under-declared panels.
        val inputCh = touchSize
        val native = offeredVideo.map(::visibleSize).maxByOrNull { it.first.toLong() * it.second }
        touch = TouchMapper(inputCh?.first ?: 0, inputCh?.second ?: 0, layout,
            native?.first ?: layout.visibleWidth, native?.second ?: layout.visibleHeight, calibration = touchCalibration,
            onVisibleArea = vehicleOverride?.touchOnVisibleArea == true)
        // The calibration tool works on the frame with the car's own area (a run in progress ends).
        videoConfig?.let { c -> calibration.onProjection(CalibrationController.Projection(layout.width, layout.height, carLayoutOf(c, layout.width, layout.height), touchCalibration)) }
    }

    /** Lays the running projection out again in place (same size, codec and encoder); nothing when not projecting. Main thread. */
    private fun relayOut(config: VideoConfiguration, rightHandDrive: Boolean) {
        if (display == null) return
        val (w, h) = resolution(config.codecResolution)
        val layout = layoutOf(config, w, h)
        showLayout(layout, densityOf(config, w, h), rightHandDrive)
        applyChrome(config)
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
            videoConfig?.let { if (!closed) relayOut(it, runtime.rightHandDrive) }
        }
    }, CalibrationController.Scheduler.of(main))

    private fun startProjection(config: VideoConfiguration, rightHandDrive: Boolean) {
        teardownVideo()
        videoConfig = config
        val (w, h) = resolution(config.codecResolution)
        val fps = if (config.frameRate == VideoFrameRateType.VIDEO_FPS_60) 60 else 30
        val dpi = densityOf(config, w, h)
        val layout = layoutOf(config, w, h)
        // Non-square car pixels: the UI is laid out on a logical screen that the car's pixels
        // stretch back to the right shape (PixelAspect).
        val aspect = PixelAspect.factor(vehicleOverride?.pixelAspect, config.pixelAspectRatioE4.takeIf { config.hasPixelAspectRatioE4() },
            aap.headUnitVersion, headUnit?.make.orEmpty(), useReported = vehicleOverride?.reportedPixelAspect == true)
        pixelAspect = aspect
        videoFormat = "${w}x$h@$fps ${dpi}dpi" + (if (aspect != 1f) " pixel aspect $aspect" else "")
        videoDescription = videoFormat + layout.describe()
        net.prototux.aare.SessionAapLog.i("projection $videoDescription")
        touchCalibration?.let { DiagLog.add("calibration: using the one saved for ${carName}: ${it.describe()}") }

        val ch = channel ?: return
        recordCarScreen = settings.recordCarScreen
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
                        startProjection(videoConfig ?: config, rightHandDrive)
                    } catch (failure: Exception) {
                        // Same as a failed first start: end the session (onClosed tears it all down).
                        Log.e(TAG, "can't restart the projection", failure)
                        status(context.getString(R.string.notif_status_cant_start_video, failure.message))
                        aap.stop()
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
            onRecordingOver = { main.post { if (!closed) settings.recordCarScreen = false } },
        )
        val limitFrameRate = vehicleOverride?.limitFrameRate != false
        enc = VideoEncoder(w, h, fps, kind = videoCodec, constantBitrate = settings.constantBitrateVideo,
            headersOnce = vehicleOverride?.videoHeadersOnce == true, limitFrameRate = limitFrameRate,
            softwareH264 = settings.forceH264 && settings.softwareH264Encoder, sink = capture)
        enc.start()
        encoder = enc
        captureSink = capture
        capture.start()

        showLayout(layout, dpi, rightHandDrive)
        applyChrome(config)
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
        channel?.let { net.prototux.aare.SessionAapLog.i("video: ${it.closingReport ?: it.report()}, $touches touches from the car") }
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
            ch.requestProjectedFocus()
            main.postDelayed(this, ask.everyMs)
        }
    }

    // The head unit normally answers the focus request sent with START. Some setups (Mazda with an
    // AAWireless dongle) sometimes never do, and the car screen stays black until the driver
    // switches to the car's own screen and back: ask again a few times while it has said nothing.
    // With vehicles.json startVideoOnFocus, the stream then starts anyway, as the car may be waiting
    // for video before it answers (from filipeniquini's VW Play fix, #162).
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
                    ch.requestProjectedFocus()
                    main.postDelayed(this, videoWatch.focusRetryMs)
                }
            }
        }
    }

    fun stop() {
        main.removeCallbacks(videoFocusCheck)
        main.removeCallbacks(startFocusCheck)
        calibration.close()
        teardownVideo()
        // A recording left on ends with the car (saved above), so the next drive isn't recorded by surprise.
        if (settings.recordCarScreen) {
            recordCarScreen = false
            settings.recordCarScreen = false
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
