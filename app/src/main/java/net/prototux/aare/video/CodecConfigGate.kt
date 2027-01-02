package net.prototux.aare.video

import net.prototux.aare.link.VideoCodecKind

/**
 * Makes sure the car gets a codec config before the first frame, one gate per encoder instance.
 *
 * An encoder normally emits its config as a flagged buffer before any frame, and then the gate adds
 * nothing. Some emit none: for those the gate supplies one, from the parameter sets in front of a
 * key frame, or else from what the encoder's output format carries. H.264 and H.265 only; the other
 * codecs have no such config and pass through untouched.
 *
 * Pure: the caller does the sending and the logging.
 */
internal class CodecConfigGate(private val kind: VideoCodecKind) {
    enum class Source { KEY_FRAME, ENCODER_FORMAT, NONE }

    /** What to send before the frame, and where it came from. [config] is null only for [Source.NONE]. */
    class Supplied(val source: Source, val config: ByteArray?)

    private val applies = kind == VideoCodecKind.H264 || kind == VideoCodecKind.H265
    private var configSent = false
    /** The config the gate supplied itself, kept to recognise the encoder's own copy coming late. */
    private var supplied: ByteArray? = null
    private var formatConfig: ByteArray? = null
    private var missReported = false

    /**
     * The encoder's output format: csd-0, and csd-1 where the codec splits its config in two. Kept
     * only when it holds every parameter set in Annex-B form: half a config, or one in another
     * layout, would end the search and leave the car with something it cannot decode, where the
     * next key frame may still carry a good one.
     */
    fun onOutputFormat(csd0: ByteArray?, csd1: ByteArray?) {
        val config = (csd0 ?: ByteArray(0)) + (csd1 ?: ByteArray(0))
        formatConfig = config.takeIf { parameterSets(kind, it, 0, it.size) != null }
    }

    /**
     * A config buffer from the encoder: whether to send it. Always, except when it repeats byte for
     * byte the config the gate already supplied (an encoder that sends its config after its first
     * frame): the car's decoder has it, and a second copy mid-stream only risks a decoder reset.
     * Every such copy is skipped, not only the first, until the encoder sends a different config;
     * from then on the encoder's configs are the stream's and all of them pass. The same parameter
     * sets in other bytes (another start code length) count as different and pass.
     */
    fun onFlaggedConfig(config: ByteArray): Boolean {
        configSent = true
        if (supplied?.contentEquals(config) == true) return false
        supplied = null
        return true
    }

    /**
     * Called with each frame before it is sent: the config to send first, or null (the usual case).
     * Until a config went out every frame is tried, so a stream whose first frame had nothing still
     * gets its config with the first key frame that carries one. [Source.NONE] is returned once.
     */
    fun beforeFrame(data: ByteArray, offset: Int, length: Int, keyFrame: Boolean): Supplied? {
        if (!applies || configSent) return null
        val inBand = if (keyFrame) parameterSets(kind, data, offset, length) else null
        val config = inBand ?: formatConfig
        if (config == null) {
            if (missReported) return null
            missReported = true
            return Supplied(Source.NONE, null)
        }
        configSent = true
        // A copy: the caller's sink gets the array itself and may not leave it as it is.
        supplied = config.copyOf()
        return Supplied(if (inBand != null) Source.KEY_FRAME else Source.ENCODER_FORMAT, config)
    }
}

/** The H.264 case of [parameterSets] under its first name: kept for H264HeadersTest, no other caller. */
internal fun h264ParameterSets(data: ByteArray, offset: Int, length: Int): ByteArray? =
    parameterSets(VideoCodecKind.H264, data, offset, length)

/**
 * The Annex-B parameter sets in front of a key frame's first slice, start codes included, or null
 * unless all of them are there (H.264: SPS and PPS; H.265: VPS, SPS and PPS). Other NAL units in
 * front (access unit delimiter, SEI) are skipped, and the scan ends at the first slice.
 */
internal fun parameterSets(kind: VideoCodecKind, data: ByteArray, offset: Int, length: Int): ByteArray? {
    val nal = NalTypes.of(kind) ?: return null
    val end = minOf(offset + length, data.size)
    fun startAt(i: Int): Int = when {
        i + 3 < end && data[i] == 0.toByte() && data[i + 1] == 0.toByte() &&
            data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte() -> 4
        i + 2 < end && data[i] == 0.toByte() && data[i + 1] == 0.toByte() &&
            data[i + 2] == 1.toByte() -> 3
        else -> 0
    }
    val config = java.io.ByteArrayOutputStream()
    val found = HashSet<Int>()
    var i = maxOf(offset, 0)
    while (i < end) {
        val prefix = startAt(i)
        if (prefix == 0 || i + prefix >= end) { i++; continue }
        val type = nal.typeOf(data[i + prefix].toInt())
        if (nal.isSlice(type)) break
        var next = i + prefix + 1
        while (next < end && startAt(next) == 0) next++
        if (type in nal.parameterSets) {
            config.write(data, i, next - i)
            found += type
        }
        i = next
    }
    return if (found.size == nal.parameterSets.size) config.toByteArray() else null
}

/** How a codec's NAL unit header gives the type, and which types matter to the config. */
private enum class NalTypes(val parameterSets: Set<Int>) {
    H264(setOf(7, 8)) {
        override fun typeOf(header: Int) = header and 0x1f
        override fun isSlice(type: Int) = type == 1 || type == 5
    },
    H265(setOf(32, 33, 34)) {
        override fun typeOf(header: Int) = (header shr 1) and 0x3f
        override fun isSlice(type: Int) = type < 32
    };

    abstract fun typeOf(header: Int): Int
    abstract fun isSlice(type: Int): Boolean

    companion object {
        fun of(kind: VideoCodecKind): NalTypes? = when (kind) {
            VideoCodecKind.H264 -> H264
            VideoCodecKind.H265 -> H265
            else -> null
        }
    }
}
