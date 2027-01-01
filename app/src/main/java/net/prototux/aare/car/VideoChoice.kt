package net.prototux.aare.car

import aap_protobuf.service.media.shared.message.MediaCodecTypeOuterClass.MediaCodecType
import aap_protobuf.service.media.sink.message.VideoCodecResolutionTypeOuterClass.VideoCodecResolutionType
import aap_protobuf.service.media.sink.message.VideoConfigurationOuterClass.VideoConfiguration
import aap_protobuf.service.media.sink.message.VideoFrameRateTypeOuterClass.VideoFrameRateType
import android.util.Log
import net.prototux.aare.car.VideoChoice.chooseVideo
import net.prototux.aare.car.VideoChoice.configCodec
import net.prototux.aare.car.VideoChoice.defaultDensity
import net.prototux.aare.car.VideoChoice.describeOffers
import net.prototux.aare.car.VideoChoice.matchVideoCodec
import net.prototux.aare.car.VideoChoice.resolution
import net.prototux.aare.car.VideoChoice.videoType
import net.prototux.aare.car.VideoChoice.visibleSize
import net.prototux.aare.video.VideoCodecKind

/** Which of the video configurations a head unit offers is used, and what they mean in pixels. */
object VideoChoice {
    private const val TAG = "AareSession"

    /** The part of [c]'s resolution the car shows: the resolution less its declared margins. */
    fun visibleSize(c: VideoConfiguration): Pair<Int, Int> {
        val (w, h) = resolution(c.codecResolution)
        return (w - c.widthMargin.coerceIn(0, w)).coerceAtLeast(1) to (h - c.heightMargin.coerceIn(0, h)).coerceAtLeast(1)
    }

    fun resolution(r: VideoCodecResolutionType): Pair<Int, Int> = when (r) {
        VideoCodecResolutionType.VIDEO_800x480 -> 800 to 480
        VideoCodecResolutionType.VIDEO_1280x720 -> 1280 to 720
        VideoCodecResolutionType.VIDEO_1920x1080 -> 1920 to 1080
        VideoCodecResolutionType.VIDEO_2560x1440 -> 2560 to 1440
        VideoCodecResolutionType.VIDEO_3840x2160 -> 3840 to 2160
        VideoCodecResolutionType.VIDEO_720x1280 -> 720 to 1280
        VideoCodecResolutionType.VIDEO_1080x1920 -> 1080 to 1920
        VideoCodecResolutionType.VIDEO_1440x2560 -> 1440 to 2560
        VideoCodecResolutionType.VIDEO_2160x3840 -> 2160 to 3840
    }

    /**
     * Head units should always send a density; when one doesn't, keep the UI readable. By the
     * short side, so a 1080x1920 portrait screen gets the same density as a 1920x1080 one.
     */
    fun defaultDensity(shortSide: Int) = when {
        shortSide >= 1440 -> 320
        shortSide >= 1080 -> 240
        shortSide >= 720 -> 160
        else -> 140
    }

    /**
     * Picks the best configuration the phone can encode comfortably: the largest one within
     * [maxHeight] (short side), preferring 60 fps when asked, among the head unit's preferred
     * indices when it gave any.
     *
     * Sizes are what the car shows: the configuration's resolution less its margins. A wide
     * screen can offer 1920x1080 with 360 rows of margin for a 1920x720 picture, which is
     * within a 720 limit, while its 1280x720 configuration gets stretched across that width.
     *
     * [resolutions] ("800x480"…, from vehicles.json) leaves only those, when the head unit
     * offers any of them: some head units only get 800x480.
     */
    fun chooseVideo(configs: List<VideoConfiguration>, preferred: List<Int>, maxHeight: Int, prefer60: Boolean, codec: MediaCodecType,
                    resolutions: Set<String>? = null): Int {
        fun portrait(i: Int) = resolution(configs[i].codecResolution).let { it.second > it.first }
        val wanted = resolutions.orEmpty()
        fun allowed(i: Int) = resolution(configs[i].codecResolution).let { (w, h) -> wanted.any { it.equals("${w}x$h", ignoreCase = true) } }
        // A screen has one shape: when a head unit offers both, the shape of its first preferred
        // configuration is the screen's (the other one would be letterboxed or squeezed).
        val candidates = videoCandidates(configs, preferred, codec, TAG).let { all ->
            if (wanted.isEmpty()) all else all.filter(::allowed).ifEmpty { all }
        }.let { all ->
            val shape = portrait(preferred.firstOrNull { it in all } ?: all.firstOrNull() ?: return 0)
            all.filter { portrait(it) == shape }
        }
        fun shortSide(i: Int) = visibleSize(configs[i]).let { minOf(it.first, it.second) }
        fun score(i: Int): Long {
            val c = configs[i]
            val s = shortSide(i)
            val fits = s <= maxHeight
            val fps60 = c.frameRate == VideoFrameRateType.VIDEO_FPS_60
            // Same short side: the wider visible picture is the car's real shape (the other gets stretched).
            val long = visibleSize(c).let { maxOf(it.first, it.second) }
            return (if (fits) 1_000_000_000L else 0L) + (if (fits) s else -s) * 100_000L + long * 10L + (if (fps60 == prefer60) 1 else 0)
        }
        return candidates.maxByOrNull(::score) ?: 0
    }

    /**
     * The configurations worth choosing from: the head unit's preferred ones, and only those in
     * the matched [codec] (a config with no codec given means H.264). With none in that codec at
     * all, the old choice anyway: better a try than no video.
     */
    fun videoCandidates(configs: List<VideoConfiguration>, preferred: List<Int>, codec: MediaCodecType, tag: String): List<Int> {
        fun matches(i: Int) = configCodec(configs[i]) == codec
        val all = configs.indices.filter { preferred.isEmpty() || it in preferred }.ifEmpty { configs.indices.toList() }
        all.filter(::matches).ifEmpty { configs.indices.filter(::matches) }.let { if (it.isNotEmpty()) return it }
        Log.w(tag, "no ${codec.name.removePrefix("MEDIA_CODEC_VIDEO_")} video configuration offered (${configs.map { it.videoCodecType }}), trying one anyway")
        return all
    }

    /** The offered video configurations for the connection log: "#0 1920x1080@30 (shows 1042x1080) 185dpi H264_BP, ...". */
    fun describeOffers(configs: List<VideoConfiguration>): String = configs.withIndex().joinToString { (i, c) ->
        val size = resolution(c.codecResolution)
        val shown = visibleSize(c)
        val fps = if (c.frameRate == VideoFrameRateType.VIDEO_FPS_60) 60 else 30
        "#$i ${size.first}x${size.second}@$fps" + (if (shown != size) " (shows ${shown.first}x${shown.second})" else "") +
            " ${c.density}dpi ${configCodec(c).name.removePrefix("MEDIA_CODEC_VIDEO_")}"
    }

    /** A configuration with no codec set means H.264 (proto default / older head units). */
    fun configCodec(c: VideoConfiguration): MediaCodecType =
        if (c.hasVideoCodecType()) c.videoCodecType else MediaCodecType.MEDIA_CODEC_VIDEO_H264_BP

    /** The head unit's codec type for one of the kinds the phone can hardware-encode. */
    fun videoType(k: VideoCodecKind): MediaCodecType = when (k) {
        VideoCodecKind.H264 -> MediaCodecType.MEDIA_CODEC_VIDEO_H264_BP
        VideoCodecKind.H265 -> MediaCodecType.MEDIA_CODEC_VIDEO_H265
        VideoCodecKind.VP9 -> MediaCodecType.MEDIA_CODEC_VIDEO_VP9
        VideoCodecKind.AV1 -> MediaCodecType.MEDIA_CODEC_VIDEO_AV1
    }

    /**
     * The best codec both sides can do: the most efficient one the head unit advertises and the
     * phone can hardware-encode. Falls back to H.264 (universal). [forceH264] pins H.264 for head
     * units that advertise a newer codec but decode it poorly. [hwEncodes] is the phone's side.
     */
    fun matchVideoCodec(advertised: Set<MediaCodecType>, forceH264: Boolean, hwEncodes: (VideoCodecKind) -> Boolean): VideoCodecKind {
        if (forceH264) return VideoCodecKind.H264
        // Best -> worst by compression efficiency; the first both sides support wins.
        for (kind in listOf(VideoCodecKind.AV1, VideoCodecKind.H265, VideoCodecKind.VP9, VideoCodecKind.H264)) {
            if (videoType(kind) in advertised && hwEncodes(kind)) return kind
        }
        return VideoCodecKind.H264
    }
}
