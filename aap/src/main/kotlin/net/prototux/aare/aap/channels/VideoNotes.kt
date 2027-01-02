package net.prototux.aare.aap.channels

import aap_protobuf.service.media.sink.message.VideoConfigurationOuterClass.VideoConfiguration

/** The connection log's lines about the main screen's streams, for a car that stays black or goes back to its own screen. */
internal object VideoNotes {
    /** A car that takes its screen back within this didn't get what it waits for. Later it is the driver, or the reverse camera. */
    const val SOON_MS = 10_000L

    /**
     * Stream [stream] starts with configuration [index]. [sinceReadyMs]: since that was chosen. [sinceGivenMs]: since the
     * car gave its screen, null if it hasn't. [configBytes]: the codec config that goes with it, null before the encoder made one.
     */
    fun started(stream: Int, index: Int, config: VideoConfiguration, sinceReadyMs: Long, sinceGivenMs: Long?, configBytes: Int?): String =
        "video: stream $stream starts with #$index, ${config.codecResolution.name.removePrefix("VIDEO_")} " +
            "at ${config.frameRate.name.removePrefix("VIDEO_FPS_")} fps, $sinceReadyMs ms after the car was ready for it, " +
            (sinceGivenMs?.let { "$it ms after it gave its screen" } ?: "before it gave its screen") +
            (configBytes?.let { ", codec config $it bytes" } ?: ", codec config still to come")

    /** The car has its screen back [afterMs] after it gave it. Null when that needs no line: late, or because the phone asked. */
    fun takenBack(afterMs: Long, sent: Int, acknowledged: Int, phoneAsked: Boolean): String? =
        if (phoneAsked || afterMs > SOON_MS) null
        else "video: the car took its screen back after $afterMs ms, with $sent pictures sent and $acknowledged acknowledged"
}
