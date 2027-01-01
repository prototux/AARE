package net.prototux.aare.car

import android.util.Log
import net.prototux.aare.link.VideoCodecKind
import net.prototux.aare.link.VideoOffer

/** Which of the video configurations a head unit offers is used, and what they mean in pixels. */
object VideoChoice {
    private const val TAG = "AareSession"

    /** The part of [o] the car shows: its size less its declared margins. */
    fun visibleSize(o: VideoOffer): Pair<Int, Int> =
        (o.width - o.widthMargin.coerceIn(0, o.width)).coerceAtLeast(1) to (o.height - o.heightMargin.coerceIn(0, o.height)).coerceAtLeast(1)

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
    fun chooseVideo(offers: List<VideoOffer>, preferred: List<Int>, maxHeight: Int, prefer60: Boolean, codec: VideoCodecKind,
                    resolutions: Set<String>? = null): Int {
        fun portrait(i: Int) = offers[i].height > offers[i].width
        val wanted = resolutions.orEmpty()
        fun allowed(i: Int) = offers[i].let { o -> wanted.any { it.equals("${o.width}x${o.height}", ignoreCase = true) } }
        // A screen has one shape: when a head unit offers both, the shape of its first preferred
        // configuration is the screen's (the other one would be letterboxed or squeezed).
        val candidates = videoCandidates(offers, preferred, codec, TAG).let { all ->
            if (wanted.isEmpty()) all else all.filter(::allowed).ifEmpty { all }
        }.let { all ->
            val shape = portrait(preferred.firstOrNull { it in all } ?: all.firstOrNull() ?: return 0)
            all.filter { portrait(it) == shape }
        }
        fun shortSide(i: Int) = visibleSize(offers[i]).let { minOf(it.first, it.second) }
        fun score(i: Int): Long {
            val o = offers[i]
            val s = shortSide(i)
            val fits = s <= maxHeight
            val fps60 = o.fps == 60
            // Same short side: the wider visible picture is the car's real shape (the other gets stretched).
            val long = visibleSize(o).let { maxOf(it.first, it.second) }
            return (if (fits) 1_000_000_000L else 0L) + (if (fits) s else -s) * 100_000L + long * 10L + (if (fps60 == prefer60) 1 else 0)
        }
        return candidates.maxByOrNull(::score) ?: 0
    }

    /**
     * The configurations worth choosing from: the head unit's preferred ones, and only those in
     * the matched [codec]. With none in that codec at
     * all, the old choice anyway: better a try than no video.
     */
    fun videoCandidates(offers: List<VideoOffer>, preferred: List<Int>, codec: VideoCodecKind, tag: String): List<Int> {
        fun matches(i: Int) = offers[i].codec == codec
        val all = offers.indices.filter { preferred.isEmpty() || it in preferred }.ifEmpty { offers.indices.toList() }
        all.filter(::matches).ifEmpty { offers.indices.filter(::matches) }.let { if (it.isNotEmpty()) return it }
        Log.w(tag, "no ${codec.label} video configuration offered (${offers.map { it.codecName }}), trying one anyway")
        return all
    }

    /** The offered video configurations for the connection log: "#0 1920x1080@30 (shows 1042x1080) 185dpi H264_BP, ...". */
    fun describeOffers(offers: List<VideoOffer>): String = offers.withIndex().joinToString { (i, o) ->
        val shown = visibleSize(o)
        "#$i ${o.width}x${o.height}@${o.fps}" + (if (shown != o.width to o.height) " (shows ${shown.first}x${shown.second})" else "") +
            " ${o.density}dpi ${o.codecName}"
    }

    /**
     * The best codec both sides can do: the most efficient one the head unit advertises and the
     * phone can hardware-encode. Falls back to H.264 (universal). [forceH264] pins H.264 for head
     * units that advertise a newer codec but decode it poorly. [hwEncodes] is the phone's side.
     */
    fun matchVideoCodec(advertised: Set<VideoCodecKind>, forceH264: Boolean, hwEncodes: (VideoCodecKind) -> Boolean): VideoCodecKind {
        if (forceH264) return VideoCodecKind.H264
        // Best -> worst by compression efficiency; the first both sides support wins.
        for (kind in listOf(VideoCodecKind.AV1, VideoCodecKind.H265, VideoCodecKind.VP9, VideoCodecKind.H264)) {
            if (kind in advertised && hwEncodes(kind)) return kind
        }
        return VideoCodecKind.H264
    }
}
