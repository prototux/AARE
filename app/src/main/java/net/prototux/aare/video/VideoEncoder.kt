package net.prototux.aare.video

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface

/**
 * A video codec the phone can feed a head unit, mapped to its MediaCodec MIME type and the
 * profile/level we ask for. We only ever use codecs the phone can encode in *hardware* (see
 * [VideoEncoder.hardwareEncodes]); the level table is tuned for H.264, where it is well tested,
 * and left to the encoder for the others (the config fallback drops it if it is rejected anyway).
 */
enum class VideoCodecKind(val label: String, val mime: String, val profile: Int?) {
    H264("H.264", MediaFormat.MIMETYPE_VIDEO_AVC, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline),
    H265("H.265", MediaFormat.MIMETYPE_VIDEO_HEVC, MediaCodecInfo.CodecProfileLevel.HEVCProfileMain),
    VP9("VP9", MediaFormat.MIMETYPE_VIDEO_VP9, null),
    AV1("AV1", MediaFormat.MIMETYPE_VIDEO_AV1, null);

    /** H.264 pins the level to the macroblock rate; the others let the encoder choose. */
    fun levelFor(w: Int, h: Int, fps: Int): Int? = if (this == H264) h264LevelFor(w, h, fps) else null
}

/**
 * Hardware video encoder fed by a Surface (a virtual display renders into it); H.264 by default,
 * or another [VideoCodecKind] the head unit asked for and the phone can encode in hardware.
 * H.264 can use the phone's software encoder instead, as an opt-in (see [softwareH264]).
 *
 * Head units decode Annex-B access units, the same thing the official app sends; H.264 uses
 * Baseline/Constrained Baseline. Output buffers are copied into pooled arrays with [headroom] free
 * bytes in front, so the session can prepend its message header without another copy.
 */
class VideoEncoder(
    val width: Int,
    val height: Int,
    val fps: Int,
    private val kind: VideoCodecKind = VideoCodecKind.H264,
    /** The starting bitrate; [setBitrate] changes it while running. */
    val bitrate: Int = defaultBitrate(width, height, fps),
    private val headroom: Int = 10,
    /**
     * Constant bitrate instead of variable, if the encoder supports it: every frame stays near the
     * bitrate, where variable bitrate sends very large frames when the whole picture changes (a
     * mirrored phone screen, a video), which some head units drop the link over. Costs sharpness on
     * busy pictures.
     */
    private val constantBitrate: Boolean = false,
    /** SPS/PPS only in the codec config, not repeated before key frames (vehicles.json `videoHeadersOnce`). */
    private val headersOnce: Boolean = false,
    /**
     * Opt-in (Settings.softwareH264Encoder): H.264 from the phone's software encoder instead of the
     * default one, for head units that play the default encoder's stream as a slideshow. If the
     * phone has no software encoder or it fails to start, the default encoder is used.
     */
    private val softwareH264: Boolean = false,
    /** Never more frames a second than [fps], the rate the head unit offered (vehicles.json `limitFrameRate`). */
    private val limitFrameRate: Boolean = true,
    private val sink: Sink,
) {
    interface Sink {
        /** SPS/PPS. Sent once before the first frame, and again whenever the encoder restarts. */
        fun onCodecConfig(data: ByteArray, offset: Int, length: Int)

        /**
         * One access unit. [data] has [offset] bytes of headroom; give it back with [recycle].
         * [ptsUs] is on the elapsedRealtime clock, the one media is stamped with.
         */
        fun onFrame(data: ByteArray, offset: Int, length: Int, ptsUs: Long, keyFrame: Boolean)

        /** The encoder's output format once known (carries csd-0/csd-1 for a muxer). */
        fun onOutputFormat(format: MediaFormat) {}

        fun onError(e: Exception)
    }

    private var codec: MediaCodec? = null
    private var thread: HandlerThread? = null
    lateinit var inputSurface: Surface
        private set

    private val pool = ArrayDeque<ByteArray>()

    fun start() {
        if (kind == VideoCodecKind.H264 && softwareH264) {
            val name = runCatching { softwareH264Encoder(encoderNames(kind.mime)) }.getOrNull()
            if (name == null) {
                net.prototux.aare.SessionAapLog.i("video encoder: no software H.264 encoder on this phone, default encoder used")
            } else {
                try {
                    startCodec(name)
                    net.prototux.aare.SessionAapLog.i("video encoder: software H.264 encoder $name in use")
                    return
                } catch (e: Exception) {
                    // startCodec released what it made: the default path below starts from scratch.
                    net.prototux.aare.SessionAapLog.w("video encoder: software H.264 encoder $name failed, default encoder used", e)
                }
            }
        }
        startCodec(null)
    }

    /** [preferredName] null: the encoder MediaCodecList picks for the format (the default path). */
    private fun startCodec(preferredName: String?) {
        val t = HandlerThread("aare-video-enc", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY).also { it.start() }
        thread = t
        var bitrateMode = MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
        // Built afresh for each attempt (MediaFormat.removeKey is Android 10+).
        fun format(dropped: Set<String>) = MediaFormat.createVideoFormat(kind.mime, width, height).apply {
            fun int(key: String, value: Int) { if (key !in dropped) setInteger(key, value) }
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            // Only what the encoder plans its bitrate for: by itself it takes every frame drawn, and a
            // virtual display draws as often as the phone's own screen, 120 times a second on many.
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            if (limitFrameRate && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && MediaFormat.KEY_MAX_FPS_TO_ENCODER !in dropped) {
                setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, encoderFrameLimit(fps))
            }
            // Long GOP: the transport is reliable, and we ask for key frames when they're needed.
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            kind.profile?.let { int(MediaFormat.KEY_PROFILE, it) }
            kind.levelFor(width, height, fps)?.let { int(MediaFormat.KEY_LEVEL, it) }
            int(MediaFormat.KEY_BITRATE_MODE, bitrateMode)
            // Keep frames flowing on a static screen so the head unit's decoder never stalls.
            if (MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER !in dropped) setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 1_000_000L / 5)
            int(MediaFormat.KEY_PRIORITY, 0) // realtime
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) int(MediaFormat.KEY_LATENCY, 1)
            int(MediaFormat.KEY_MAX_B_FRAMES, 0)
            // SPS/PPS before every key frame, so a head unit that resets its decoder can resync.
            if (!headersOnce) int(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1)
        }
        // Until the codec runs, a failure must release what was made so far: the caller never
        // gets an encoder to stop, and a leaked codec holds one of the few hardware instances.
        var c: MediaCodec? = null
        var surface: Surface? = null
        try {
            var format = format(emptySet())
            val name = preferredName ?: MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(format)
            c = if (name != null) MediaCodec.createByCodecName(name) else MediaCodec.createEncoderByType(kind.mime)
            if (constantBitrate) {
                val cbr = MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                val supported = runCatching { c.codecInfo.getCapabilitiesForType(kind.mime).encoderCapabilities?.isBitrateModeSupported(cbr) == true }.getOrDefault(false)
                if (supported) bitrateMode = cbr
                Log.i(TAG, "constant bitrate ${if (supported) "on" else "not supported by ${c.name}, variable kept"}")
            }
            // Encoders differ in which tuning keys they accept: drop them step by step until one works.
            val fallbacks = listOf(
                emptyList(),
                listOf(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES),
                listOf(MediaFormat.KEY_LATENCY, MediaFormat.KEY_PRIORITY, MediaFormat.KEY_MAX_B_FRAMES),
                listOf(MediaFormat.KEY_PROFILE, MediaFormat.KEY_LEVEL, MediaFormat.KEY_BITRATE_MODE),
                listOf(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER),
                listOf("max-fps-to-encoder"), // KEY_MAX_FPS_TO_ENCODER, Android 10+
            )
            var configured = false
            var lastError: Exception? = null
            val dropped = HashSet<String>()
            for (drop in fallbacks) {
                dropped += drop
                format = format(dropped)
                try {
                    // Set before every configure(): on Android 8.x the reset() after a rejected format
                    // also drops the callback, the codec then runs in sync mode, no output ever reaches
                    // us and the encoder stalls once its output buffers are full (black car screen).
                    c.setCallback(Callback(), Handler(t.looper))
                    c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    configured = true
                    break
                } catch (e: Exception) {
                    lastError = e
                    net.prototux.aare.SessionAapLog.w("video encoder ${c.name} rejected $format: ${e.message}")
                    runCatching { c.reset() }
                }
            }
            if (!configured) throw IllegalStateException("no usable ${kind.label} encoder configuration for ${width}x$height@$fps", lastError)
            surface = c.createInputSurface()
            c.start()
            inputSurface = surface
            codec = c
            net.prototux.aare.SessionAapLog.i("video encoder ${c.name} ${width}x$height@$fps ${bitrate / 1000} kb/s")
        } catch (e: Throwable) {
            surface?.let { runCatching { it.release() } }
            c?.let { runCatching { it.release() } }
            t.quitSafely()
            thread = null
            throw e
        }
    }

    /** Asks for an IDR frame now (after focus changes, or when the head unit asks). */
    fun requestKeyFrame() {
        runCatching { codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) }
    }

    /** Changes the target bitrate of the running stream (adaptive bitrate, see [BitrateController]). */
    fun setBitrate(bps: Int) {
        runCatching { codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, bps) }) }
            .onFailure { Log.w(TAG, "can't change the bitrate to $bps: ${it.message}") }
    }

    /** Pauses or resumes output (no frames while the head unit shows its own UI). */
    fun setSuspended(suspended: Boolean) {
        runCatching { codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_SUSPEND, if (suspended) 1 else 0) }) }
        if (!suspended) requestKeyFrame()
    }

    fun recycle(buffer: ByteArray) {
        synchronized(pool) { if (pool.size < 8) pool.addLast(buffer) }
    }

    private fun obtain(size: Int): ByteArray {
        synchronized(pool) {
            val it = pool.iterator()
            while (it.hasNext()) {
                val b = it.next()
                if (b.size >= size) { it.remove(); return b }
            }
        }
        // round up so buffers get reused across frames of similar size
        return ByteArray(((size + 16383) / 16384) * 16384)
    }

    fun stop() {
        val c = codec ?: return
        codec = null
        runCatching { c.stop() }
        runCatching { c.release() }
        runCatching { inputSurface.release() }
        thread?.quitSafely()
        thread = null
    }

    private inner class Callback : MediaCodec.Callback() {
        // One per encoder instance, like this callback: a restarted encoder starts from nothing.
        private val configGate = CodecConfigGate(kind)
        override fun onInputBufferAvailable(codec: MediaCodec, index: Int) = Unit // Surface input

        override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            try {
                val buf = codec.getOutputBuffer(index)
                if (buf != null && info.size > 0) {
                    buf.position(info.offset).limit(info.offset + info.size)
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                        val cfg = ByteArray(info.size)
                        buf.get(cfg)
                        if (configGate.onFlaggedConfig(cfg)) sink.onCodecConfig(cfg, 0, cfg.size)
                    } else {
                        val keyFrame = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                        val out = obtain(headroom + info.size)
                        buf.get(out, headroom, info.size)
                        configGate.beforeFrame(out, headroom, info.size, keyFrame)?.let { sendSupplied(it) }
                        sink.onFrame(out, headroom, info.size, info.presentationTimeUs + bootClockOffsetUs(), keyFrame)
                    }
                }
                codec.releaseOutputBuffer(index, false)
            } catch (e: IllegalStateException) {
                // released while a callback was in flight
            }
        }

        override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
            Log.e(TAG, "encoder error", e)
            sink.onError(e)
        }

        override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
            net.prototux.aare.SessionAapLog.i("video encoder output: $format")
            sink.onOutputFormat(format)
            configGate.onOutputFormat(csd(format, "csd-0"), csd(format, "csd-1"))
        }

        /** The encoder gave no config of its own before this frame: the one the gate found goes first. */
        private fun sendSupplied(supplied: CodecConfigGate.Supplied) {
            net.prototux.aare.SessionAapLog.i(when (supplied.source) {
                CodecConfigGate.Source.KEY_FRAME -> "video codec config taken from a key frame"
                CodecConfigGate.Source.ENCODER_FORMAT -> "video codec config taken from the encoder format"
                CodecConfigGate.Source.NONE -> "video: no codec config from the encoder or the first frame"
            })
            supplied.config?.let { sink.onCodecConfig(it, 0, it.size) }
        }

        private fun csd(format: MediaFormat, key: String): ByteArray? = runCatching {
            // A duplicate: the format's own buffer keeps its position for whoever reads it next.
            // Rewound: a buffer someone already read from would otherwise look empty.
            format.getByteBuffer(key)?.duplicate()?.let { b -> b.rewind(); ByteArray(b.remaining()).also { b.get(it) } }
        }.getOrNull()
    }

    companion object {
        private const val TAG = "AareVideoEnc"

        /**
         * From the clock the input surface stamps frames with (System.nanoTime, which stops in deep
         * sleep) to elapsedRealtime (which doesn't): the clock media is timestamped on.
         * Read per frame: the two drift apart each time the phone sleeps.
         */
        private fun bootClockOffsetUs() = SystemClock.elapsedRealtimeNanos() / 1_000 - System.nanoTime() / 1_000

        fun defaultBitrate(w: Int, h: Int, fps: Int): Int {
            // ~0.12 bits per pixel per frame: crisp UI text without saturating USB 2 / Wi-Fi,
            // capped at the bitrates head units are specified for (more makes some decoders stall).
            val bpp = 0.12
            val short = minOf(w, h)
            val max = when {
                short <= 480 -> 4_000_000
                short <= 720 -> 6_000_000
                else -> 8_000_000
            }
            return (w * h * fps * bpp).toInt().coerceIn(2_000_000, max)
        }

        /**
         * Software H.264 encoders by preference: the Codec2 one (Android 10 and later), then the
         * OMX one older releases ship. Some releases list both names for the same encoder.
         */
        internal val SOFTWARE_H264_ENCODERS = listOf("c2.android.avc.encoder", "OMX.google.h264.encoder")

        /** The software H.264 encoder to use among the phone's [encoders] (names), or null for the default. */
        internal fun softwareH264Encoder(encoders: Collection<String>): String? =
            SOFTWARE_H264_ENCODERS.firstOrNull { it in encoders }

        /** Names of the phone's encoders for [mime]. */
        private fun encoderNames(mime: String): List<String> =
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { info -> info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) } }
                .map { it.name }

        /**
         * Whether the phone has a hardware encoder for [kind]. Video is hardware-encoded unless the
         * user opts in to the software H.264 encoder.
         */
        fun hardwareEncodes(kind: VideoCodecKind): Boolean {
            val probe = MediaFormat.createVideoFormat(kind.mime, 1280, 720).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            }
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val name = runCatching { list.findEncoderForFormat(probe) }.getOrNull() ?: return false
            // isHardwareAccelerated is API 29+; before that, trust only H.264 (universally hardware).
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return kind == VideoCodecKind.H264
            return list.codecInfos.firstOrNull { it.name == name }?.isHardwareAccelerated == true
        }
    }
}

/**
 * From how many frames a second on the encoder's input drops some, for a stream of [fps]. A hair above
 * it: the system lets a frame come 2 ms early at most, and a phone's 60 Hz are really 60.05 or so. At
 * exactly [fps] the frames creep up on that limit, until one is dropped that should have gone out. Not
 * more than a hair: a car that can't keep up falls behind by all of the excess.
 */
internal fun encoderFrameLimit(fps: Int): Float = fps * 1.005f

/** The lowest H.264 level whose macroblock rate (and frame size) covers the stream. */
private fun h264LevelFor(w: Int, h: Int, fps: Int): Int {
    val frameMbs = ((w + 15) / 16) * ((h + 15) / 16)
    val mbps = frameMbs * fps
    return when {
        frameMbs > 8_704 -> MediaCodecInfo.CodecProfileLevel.AVCLevel51 // beyond 1080p
        mbps <= 108_000 -> MediaCodecInfo.CodecProfileLevel.AVCLevel31 // 800x480@60, 720p30
        mbps <= 216_000 -> MediaCodecInfo.CodecProfileLevel.AVCLevel32 // 720p60
        mbps <= 245_760 -> MediaCodecInfo.CodecProfileLevel.AVCLevel4 // 1080p30
        else -> MediaCodecInfo.CodecProfileLevel.AVCLevel42 // 1080p60
    }
}
