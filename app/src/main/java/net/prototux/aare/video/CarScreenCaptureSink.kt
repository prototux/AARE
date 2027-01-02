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
 * writing samples. If the background recorder queue overflows ([onRecordDropped]), delta frames
 * are skipped until the encoder's next natural key frame (no forced key frames on the car stream).
 * If the recorder fails permanently ([onRecordFailed]), recording halts until the switch is turned
 * off and back on.
 */
internal class CaptureStreamState {
    var recorderActive: Boolean = false
        private set
    var recordFailed: Boolean = false
        private set
    private var awaitingRecordKeyFrame: Boolean = false
    private var recordKeyRequested: Boolean = false
    private var shotKeyRequested: Boolean = false

    fun onFrame(recordingWanted: Boolean, screenshotWanted: Boolean, keyFrame: Boolean): CaptureDecision {
        if (!recordingWanted && recordFailed) recordFailed = false
        val effectiveRecord = recordingWanted && !recordFailed
        if (!effectiveRecord && !recorderActive && !screenshotWanted) {
            shotKeyRequested = false
            return CaptureDecision.IDLE
        }
        var startRecorder = false
        var stopRecorder = false
        var recordFrame = false
        var captureScreenshot = false
        var requestKeyFrame = false

        if (!effectiveRecord && recorderActive) {
            recorderActive = false
            awaitingRecordKeyFrame = false
            recordKeyRequested = false
            stopRecorder = true
        } else if (effectiveRecord && !recorderActive) {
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

    /**
     * Recorder transiently dropped a frame (queue full or output format not ready yet): wait for
     * the encoder's natural key frame instead of forcing extra key frames on the car stream.
     */
    fun onRecordDropped() {
        if (recorderActive) {
            awaitingRecordKeyFrame = true
            recordKeyRequested = true
        }
    }

    /** Recorder failed permanently (unsupported codec, disk full, muxer error): stop retrying until reset. */
    fun onRecordFailed() {
        recorderActive = false
        awaitingRecordKeyFrame = false
        recordKeyRequested = false
        recordFailed = true
    }

    /** Recording switched off out-of-band (e.g. static car screen): clears recording and failure state so a re-toggle starts fresh. */
    fun onStopRequested(): Boolean {
        val wasActive = recorderActive
        recorderActive = false
        awaitingRecordKeyFrame = false
        recordKeyRequested = false
        recordFailed = false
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
 * When recording and screenshots are off (or after a permanent recorder failure), [onFrame] does
 * no copies, allocations, or locking.
 */
internal class CarScreenCaptureSink(
    private val context: Context,
    private val mime: String,
    private val width: Int,
    private val height: Int,
    private val upstream: VideoEncoder.Sink,
    private val isRecordingWanted: () -> Boolean,
    private val requestKeyFrame: () -> Unit,
    /** The recording ended by itself (it couldn't start, or the phone is nearly full). Encoder thread. */
    private val onRecordingOver: () -> Unit,
    private val newRecorder: () -> CarScreenRecorder = { CarScreenRecorder(context) },
) : VideoEncoder.Sink {

    private val state = CaptureStreamState()
    private val lock = Any()
    private var recorder: CarScreenRecorder? = null
    private var loggedDrop = false
    @Volatile private var recorderActiveFlag = false
    @Volatile private var recordFailedFlag = false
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
     * even on a static car screen (and clears any prior failure so a retry can start fresh).
     */
    fun onRecordingSettingChanged(enabled: Boolean) {
        if (closed) return
        if (enabled) {
            requestKeyFrame()
        } else {
            val active = synchronized(lock) {
                state.onStopRequested()
                recorderActiveFlag = false
                recordFailedFlag = false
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
            recordFailedFlag = false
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
        // Off (false == false) or permanently failed while switch is still on (true == true): zero-work fast path.
        if (recWanted == recordFailedFlag && !recorderActiveFlag && !shotWanted) {
            upstream.onFrame(data, offset, length, ptsUs, keyFrame)
            return
        }

        var stoppedRecorder: CarScreenRecorder? = null
        var activeRecorder: CarScreenRecorder? = null
        val decision = synchronized(lock) {
            if (closed) return@synchronized CaptureDecision.IDLE
            val d = state.onFrame(isRecordingWanted(), CarScreenshot.wanted, keyFrame)
            recorderActiveFlag = state.recorderActive
            recordFailedFlag = state.recordFailed
            if (d.stopRecorder) {
                stoppedRecorder = recorder
                recorder = null
                loggedDrop = false
            }
            if (d.startRecorder) {
                loggedDrop = false
            }
            if (d.recordFrame && !d.startRecorder) activeRecorder = recorder
            d
        }

        val copy = if (decision.recordFrame || decision.captureScreenshot) {
            data.copyOfRange(offset, offset + length)
        } else null

        // Always send to the car first (upstream owns and recycles `data`; we only touch `copy`).
        upstream.onFrame(data, offset, length, ptsUs, keyFrame)

        stoppedRecorder?.stop()

        if (decision.startRecorder) {
            val created = newRecorder()
            val keep = synchronized(lock) {
                if (!closed && state.recorderActive && recorder == null) {
                    recorder = created
                    true
                } else false
            }
            if (keep) {
                activeRecorder = created
            } else {
                created.stop()
            }
        }

        if (decision.recordFrame && copy != null) {
            val fmt = outputFormat
            val rec = activeRecorder
            val result = rec?.enqueue(copy, ptsUs, keyFrame, fmt) ?: CarScreenRecorder.EnqueueResult.DROPPED
            when (result) {
                CarScreenRecorder.EnqueueResult.QUEUED -> Unit
                CarScreenRecorder.EnqueueResult.DROPPED -> if (rec != null) {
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
                CarScreenRecorder.EnqueueResult.FAILED -> if (rec != null) {
                    val failedRec = synchronized(lock) {
                        if (recorder === rec) {
                            state.onRecordFailed()
                            recorderActiveFlag = false
                            recordFailedFlag = true
                            loggedDrop = false
                            recorder = null
                            rec
                        } else null
                    }
                    failedRec?.stop()
                    if (failedRec != null) onRecordingOver()
                }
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
