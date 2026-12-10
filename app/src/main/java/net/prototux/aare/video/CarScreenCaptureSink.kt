package net.prototux.aare.video

import android.content.Context
import android.media.MediaFormat
import net.prototux.aare.DiagLog

/** Actions [CaptureStreamState] asks [CarScreenCaptureSink] to perform for one encoded frame. */
internal data class CaptureDecision(
    val startRecorder: Boolean = false,
    val stopRecorder: Boolean = false,
    val recordFrame: Boolean = false,
    val captureScreenshot: Boolean = false,
    val requestKeyFrame: Boolean = false,
) {
    companion object {
        val IDLE = CaptureDecision()
    }
}

/**
 * Pure start/stop/keyframe state machine for [CarScreenCaptureSink].
 *
 * When recording and screenshots are both off, [onFrame] returns [CaptureDecision.IDLE] without
 * allocating. Starting recording mid-stream asks for a key frame once and waits for it before
 * writing samples; if the background recorder queue overflows ([onRecordDropped]), delta frames
 * are skipped until the next key frame cleanly resyncs the MP4.
 */
internal class CaptureStreamState {
    var recorderActive: Boolean = false
        private set
    private var awaitingRecordKeyFrame: Boolean = false
    private var recordKeyRequested: Boolean = false
    private var shotKeyRequested: Boolean = false

    fun onFrame(recordingWanted: Boolean, screenshotWanted: Boolean, keyFrame: Boolean): CaptureDecision {
        if (!recordingWanted && !recorderActive && !screenshotWanted) {
            shotKeyRequested = false
            return CaptureDecision.IDLE
        }
        var startRecorder = false
        var stopRecorder = false
        var recordFrame = false
        var captureScreenshot = false
        var requestKeyFrame = false

        if (!recordingWanted && recorderActive) {
            recorderActive = false
            awaitingRecordKeyFrame = false
            recordKeyRequested = false
            stopRecorder = true
        } else if (recordingWanted && !recorderActive) {
            recorderActive = true
            awaitingRecordKeyFrame = true
            recordKeyRequested = false
            startRecorder = true
        }

        if (recorderActive) {
            if (awaitingRecordKeyFrame) {
                if (keyFrame) {
                    awaitingRecordKeyFrame = false
                    recordKeyRequested = false
                    recordFrame = true
                } else if (!recordKeyRequested) {
                    recordKeyRequested = true
                    requestKeyFrame = true
                }
            } else {
                recordFrame = true
            }
        }

        if (!screenshotWanted) {
            shotKeyRequested = false
        } else if (keyFrame) {
            shotKeyRequested = false
            captureScreenshot = true
        } else if (!shotKeyRequested) {
            shotKeyRequested = true
            requestKeyFrame = true
        }

        return CaptureDecision(
            startRecorder = startRecorder,
            stopRecorder = stopRecorder,
            recordFrame = recordFrame,
            captureScreenshot = captureScreenshot,
            requestKeyFrame = requestKeyFrame,
        )
    }

    /** Recorder dropped a frame (queue full or output format not ready yet): wait for the next key frame. */
    fun onRecordDropped() {
        if (recorderActive) {
            awaitingRecordKeyFrame = true
            recordKeyRequested = false
        }
    }

    /** Recording switched off out-of-band (e.g. static car screen): clears recording state so a rapid re-toggle starts a fresh file. */
    fun onStopRequested(): Boolean {
        val wasActive = recorderActive
        recorderActive = false
        awaitingRecordKeyFrame = false
        recordKeyRequested = false
        return wasActive
    }

    /** Stream ended: returns true if a recorder was active and resets all flags. */
    fun onClose(): Boolean {
        val wasActive = onStopRequested()
        shotKeyRequested = false
        return wasActive
    }
}

/**
 * A [VideoEncoder.Sink] tee that forwards every frame to [upstream] (the car projection channel)
 * untouched and, when recording or a screenshot is requested, hands a private copy to
 * [CarScreenRecorder] / [CarScreenshot] off the encoder thread.
 *
 * When recording and screenshots are off, [onFrame] does no copies, allocations, or locking.
 */
internal class CarScreenCaptureSink(
    private val context: Context,
    private val mime: String,
    private val width: Int,
    private val height: Int,
    private val upstream: VideoEncoder.Sink,
    private val isRecordingWanted: () -> Boolean,
    private val requestKeyFrame: () -> Unit,
    private val newRecorder: () -> CarScreenRecorder = { CarScreenRecorder(context) },
) : VideoEncoder.Sink {

    private val state = CaptureStreamState()
    private val lock = Any()
    private var recorder: CarScreenRecorder? = null
    private var loggedDrop = false
    @Volatile private var recorderActiveFlag = false
    @Volatile private var closed = false
    @Volatile private var lastConfig: ByteArray? = null
    @Volatile private var outputFormat: MediaFormat? = null

    /** Marks the car screen live for [CarScreenshot]; call once the encoder has started. */
    fun start() {
        CarScreenshot.setLive(owner = this, onRequestKeyFrame = requestKeyFrame)
    }

    /**
     * Called when the user flips "Record the car screen" mid-session (any thread): turning it on
     * requests a key frame so the MP4 begins immediately; turning it off finishes the current file
     * even on a static car screen.
     */
    fun onRecordingSettingChanged(enabled: Boolean) {
        if (closed) return
        if (enabled) {
            requestKeyFrame()
        } else {
            val active = synchronized(lock) {
                state.onStopRequested()
                recorderActiveFlag = false
                loggedDrop = false
                val r = recorder
                recorder = null
                r
            }
            active?.stop()
        }
    }

    /** Ends capture when projection tears down (call after [VideoEncoder.stop]). */
    fun close() {
        CarScreenshot.clearLive(owner = this)
        val active = synchronized(lock) {
            closed = true
            state.onClose()
            recorderActiveFlag = false
            loggedDrop = false
            val r = recorder
            recorder = null
            r
        }
        active?.stop()
    }

    override fun onCodecConfig(data: ByteArray, offset: Int, length: Int) {
        upstream.onCodecConfig(data, offset, length)
        lastConfig = data.copyOfRange(offset, offset + length)
    }

    override fun onOutputFormat(format: MediaFormat) {
        upstream.onOutputFormat(format)
        outputFormat = format
    }

    override fun onFrame(data: ByteArray, offset: Int, length: Int, ptsUs: Long, keyFrame: Boolean) {
        val recWanted = !closed && isRecordingWanted()
        val shotWanted = !closed && CarScreenshot.wanted
        if (!recWanted && !recorderActiveFlag && !shotWanted) {
            upstream.onFrame(data, offset, length, ptsUs, keyFrame)
            return
        }

        var stoppedRecorder: CarScreenRecorder? = null
        var activeRecorder: CarScreenRecorder? = null
        val decision = synchronized(lock) {
            if (closed) return@synchronized CaptureDecision.IDLE
            val d = state.onFrame(isRecordingWanted(), CarScreenshot.wanted, keyFrame)
            recorderActiveFlag = state.recorderActive
            if (d.stopRecorder) {
                stoppedRecorder = recorder
                recorder = null
                loggedDrop = false
            }
            if (d.startRecorder) {
                loggedDrop = false
                recorder = newRecorder()
            }
            if (d.recordFrame) activeRecorder = recorder
            d
        }

        val copy = if (decision.recordFrame || decision.captureScreenshot) {
            data.copyOfRange(offset, offset + length)
        } else null

        // Always send to the car first (upstream owns and recycles `data`; we only touch `copy`).
        upstream.onFrame(data, offset, length, ptsUs, keyFrame)

        stoppedRecorder?.stop()

        if (decision.recordFrame && copy != null) {
            val fmt = outputFormat
            val rec = activeRecorder
            val queued = rec != null && rec.enqueue(copy, ptsUs, keyFrame, fmt)
            if (!queued && rec != null) {
                val shouldLog = synchronized(lock) {
                    if (recorder === rec) {
                        state.onRecordDropped()
                        val first = fmt != null && !loggedDrop
                        if (first) loggedDrop = true
                        first
                    } else false
                }
                if (shouldLog) DiagLog.add("car screen recording: storage busy, waiting for next key frame")
            }
        }
        if (decision.captureScreenshot && copy != null) {
            CarScreenshot.onKeyFrame(context, mime, width, height, lastConfig, copy)
        }
        if (decision.requestKeyFrame) {
            requestKeyFrame()
        }
    }

    override fun onError(e: Exception) = upstream.onError(e)
}
