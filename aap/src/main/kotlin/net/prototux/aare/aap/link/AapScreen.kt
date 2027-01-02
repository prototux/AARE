package net.prototux.aare.aap.link

import aap_protobuf.service.media.shared.message.InsetsOuterClass.Insets
import aap_protobuf.service.media.shared.message.MediaCodecTypeOuterClass.MediaCodecType
import aap_protobuf.service.media.shared.message.UiConfigOuterClass.UiConfig
import aap_protobuf.service.media.shared.message.UiConfigOuterClass.UiElement
import aap_protobuf.service.media.sink.message.VideoCodecResolutionTypeOuterClass.VideoCodecResolutionType
import aap_protobuf.service.media.sink.message.VideoConfigurationOuterClass.VideoConfiguration
import aap_protobuf.service.media.sink.message.VideoFrameRateTypeOuterClass.VideoFrameRateType
import aap_protobuf.service.media.video.message.VideoFocusModeOuterClass.VideoFocusMode
import net.prototux.aare.aap.AapSession
import net.prototux.aare.aap.channels.VideoChannel
import net.prototux.aare.link.CarChrome
import net.prototux.aare.link.CarScreenListener
import net.prototux.aare.link.ScreenArea
import net.prototux.aare.link.ScreenFocus
import net.prototux.aare.link.Sides
import net.prototux.aare.link.VideoCodecKind
import net.prototux.aare.link.VideoOffer

/** Passes what a video channel says on to the app. [note]: takes its lines for the connection log. */
class AapScreenEvents(
    private val session: AapSession,
    private val listener: CarScreenListener,
    private val note: (String) -> Unit = {},
) : VideoChannel.Listener {
    override fun chooseConfiguration(configs: List<VideoConfiguration>, preferred: List<Int>): Int =
        listener.chooseOffer(configs.toVideoOffers(session), preferred)
    override fun onVideoStart(index: Int, config: VideoConfiguration) = listener.onVideoStart(config.toVideoOffer(session.screenRules()))
    override fun onVideoFocus(projected: Boolean) = listener.onVideoFocus(projected)
    override fun onKeyFrameNeeded() = listener.onKeyFrameNeeded()
    override fun onUiConfig(config: UiConfig, applied: () -> Unit) = listener.onArea(config.toScreenArea(session.screenRules()), applied)
    override fun onVideoFocusMessage(mode: VideoFocusMode, asked: Boolean, byItself: Boolean) = listener.onFocusMessage(mode.toScreenFocus(), asked, byItself)
    override fun onNote(line: String) = note(line)
}

fun List<VideoConfiguration>.toVideoOffers(session: AapSession): List<VideoOffer> = session.screenRules().let { rules -> map { it.toVideoOffer(rules) } }

/** What in a head unit's video configurations can be believed, which depends on its protocol version. */
internal class ScreenRules(
    private val atLeast43: Boolean,
    /** session_configuration of its service discovery response. */
    private val sessionBits: Int,
    /** From protocol 1.2 on, or without a make: older units can't say their pixels' shape, whatever they send. */
    val reportsPixelAspect: Boolean = true,
) {
    /**
     * The items the head unit draws itself. Those on protocol 4.3 and later list them in the UI
     * config of their video configuration (ui_elements); their session bits are not used then.
     * Older ones set those bits: 1 clock, 2 phone signal, 4 battery level.
     */
    fun drawn(uiElements: Collection<UiElement>): CarChrome =
        if (atLeast43) CarChrome(
            clock = UiElement.UI_ELEMENT_CLOCK in uiElements,
            phoneSignal = UiElement.UI_ELEMENT_PHONE_SIGNAL in uiElements,
            battery = UiElement.UI_ELEMENT_BATTERY_LEVEL in uiElements,
        ) else CarChrome(clock = sessionBits and 1 != 0, phoneSignal = sessionBits and 2 != 0, battery = sessionBits and 4 != 0)
}

private fun AapSession.screenRules() = ScreenRules(
    atLeast43 = headUnitAtLeast(4, 3),
    sessionBits = uiChrome?.bits ?: 0,
    reportsPixelAspect = headUnitVersion == null || headUnitAtLeast(1, 2) || discovery?.run { headunitInfo.make.ifEmpty { make } }.isNullOrEmpty(),
)

internal fun VideoConfiguration.toVideoOffer(rules: ScreenRules): VideoOffer {
    val (width, height) = codecResolution.size()
    // A configuration with no codec set means H.264 (proto default / older head units).
    val type = if (hasVideoCodecType()) videoCodecType else MediaCodecType.MEDIA_CODEC_VIDEO_H264_BP
    return VideoOffer(
        width = width,
        height = height,
        fps = if (frameRate == VideoFrameRateType.VIDEO_FPS_60) 60 else 30,
        density = density,
        codec = type.toVideoCodecKind(),
        codecName = type.name.removePrefix("MEDIA_CODEC_VIDEO_"),
        widthMargin = widthMargin,
        heightMargin = heightMargin,
        pixelAspectE4 = if (rules.reportsPixelAspect && hasPixelAspectRatioE4()) pixelAspectRatioE4 else null,
        area = uiConfig.toScreenArea(rules),
    )
}

internal fun UiConfig.toScreenArea(rules: ScreenRules) = ScreenArea(
    margins = if (hasMargins()) margins.toSides() else null,
    insets = when {
        hasContentInsets() -> contentInsets.toSides()
        // The stable insets stand in when a head unit only sends those.
        hasStableContentInsets() -> stableContentInsets.toSides()
        else -> null
    },
    drawn = rules.drawn(uiElementsList),
)

private fun Insets.toSides() = Sides(left = left, top = top, right = right, bottom = bottom)

internal fun VideoCodecResolutionType.size(): Pair<Int, Int> = when (this) {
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

internal fun MediaCodecType.toVideoCodecKind(): VideoCodecKind? = VideoCodecKind.entries.firstOrNull { it.toMediaCodecType() == this }

fun VideoCodecKind.toMediaCodecType(): MediaCodecType = when (this) {
    VideoCodecKind.H264 -> MediaCodecType.MEDIA_CODEC_VIDEO_H264_BP
    VideoCodecKind.H265 -> MediaCodecType.MEDIA_CODEC_VIDEO_H265
    VideoCodecKind.VP9 -> MediaCodecType.MEDIA_CODEC_VIDEO_VP9
    VideoCodecKind.AV1 -> MediaCodecType.MEDIA_CODEC_VIDEO_AV1
}

internal fun VideoFocusMode.toScreenFocus(): ScreenFocus = when (this) {
    VideoFocusMode.VIDEO_FOCUS_PROJECTED -> ScreenFocus.PROJECTED
    VideoFocusMode.VIDEO_FOCUS_NATIVE -> ScreenFocus.NATIVE
    VideoFocusMode.VIDEO_FOCUS_NATIVE_TRANSIENT -> ScreenFocus.NATIVE_TRANSIENT
    VideoFocusMode.VIDEO_FOCUS_PROJECTED_NO_INPUT_FOCUS -> ScreenFocus.PROJECTED_NO_INPUT_FOCUS
}
