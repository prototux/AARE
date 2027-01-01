package net.prototux.aare.aap.link

import aap_protobuf.service.media.shared.message.InsetsOuterClass.Insets
import aap_protobuf.service.media.shared.message.MediaCodecTypeOuterClass.MediaCodecType
import aap_protobuf.service.media.shared.message.UiConfigOuterClass.UiConfig
import aap_protobuf.service.media.shared.message.UiConfigOuterClass.UiElement
import aap_protobuf.service.media.sink.message.VideoCodecResolutionTypeOuterClass.VideoCodecResolutionType
import aap_protobuf.service.media.sink.message.VideoConfigurationOuterClass.VideoConfiguration
import aap_protobuf.service.media.sink.message.VideoFrameRateTypeOuterClass.VideoFrameRateType
import aap_protobuf.service.media.video.message.VideoFocusModeOuterClass.VideoFocusMode
import net.prototux.aare.link.CarChrome
import net.prototux.aare.link.ScreenArea
import net.prototux.aare.link.ScreenFocus
import net.prototux.aare.link.Sides
import net.prototux.aare.link.VideoCodecKind
import net.prototux.aare.link.VideoOffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AapScreenTest {
    private val rules = ScreenRules(atLeast43 = true, sessionBits = 0)

    private fun insets(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0): Insets =
        Insets.newBuilder().setLeft(left).setTop(top).setRight(right).setBottom(bottom).build()

    @Test
    fun everySizeIsTheOneItsNameSays() {
        for (r in VideoCodecResolutionType.entries) assertEquals(r.name, r.size().let { (w, h) -> "VIDEO_${w}x$h" })
    }

    /** The protocol's own defaults: a car that names no frame rate has always been read as one of 60. */
    @Test
    fun aConfigurationWithOnlyItsSizeIsH264At60() {
        val offer = VideoConfiguration.newBuilder().setCodecResolution(VideoCodecResolutionType.VIDEO_1280x720).build().toVideoOffer(rules)
        assertEquals(VideoOffer(1280, 720, fps = 60, codec = VideoCodecKind.H264, codecName = "H264_BP"), offer)
    }

    @Test
    fun aWholeConfiguration() {
        val config = VideoConfiguration.newBuilder().setCodecResolution(VideoCodecResolutionType.VIDEO_1920x1080)
            .setFrameRate(VideoFrameRateType.VIDEO_FPS_60).setDensity(185).setWidthMargin(878).setHeightMargin(4)
            .setPixelAspectRatioE4(11_500).setVideoCodecType(MediaCodecType.MEDIA_CODEC_VIDEO_H265)
            .setUiConfig(UiConfig.newBuilder().setMargins(insets(left = 1, top = 2, right = 3, bottom = 4)).addUiElements(UiElement.UI_ELEMENT_CLOCK))
            .build()
        val area = ScreenArea(margins = Sides(1, 2, 3, 4), drawn = CarChrome(clock = true, phoneSignal = false, battery = false))
        val offer = VideoOffer(1920, 1080, fps = 60, density = 185, codec = VideoCodecKind.H265, widthMargin = 878, heightMargin = 4,
            pixelAspectE4 = 11_500, area = area)
        assertEquals(offer, config.toVideoOffer(rules))
        // Older head units can't say their pixels' shape.
        assertNull(config.toVideoOffer(ScreenRules(true, 0, reportsPixelAspect = false)).pixelAspectE4)
    }

    @Test
    fun aCodecWeDontMakeKeepsItsNameForTheLog() {
        val offer = VideoConfiguration.newBuilder().setVideoCodecType(MediaCodecType.MEDIA_CODEC_AUDIO_PCM).build().toVideoOffer(rules)
        assertNull(offer.codec)
        assertEquals("MEDIA_CODEC_AUDIO_PCM", offer.codecName)
    }

    @Test
    fun theStableInsetsStandInForMissingOnes() {
        val stable = UiConfig.newBuilder().setStableContentInsets(insets(bottom = 12))
        assertEquals(Sides(0, 0, 0, 12), stable.build().toScreenArea(rules).insets)
        assertEquals(Sides(0, 30, 0, 0), stable.setContentInsets(insets(top = 30)).build().toScreenArea(rules).insets)
        assertEquals(ScreenArea(), UiConfig.getDefaultInstance().toScreenArea(rules))
    }

    @Test
    fun olderHeadUnitsSayWhatTheyDrawInTheSessionBits() {
        fun drawn(bits: Int, vararg elements: UiElement) = ScreenRules(atLeast43 = false, sessionBits = bits).drawn(elements.toList())
        assertEquals(CarChrome.NONE, drawn(0))
        assertEquals(CarChrome(clock = true, phoneSignal = false, battery = false), drawn(1))
        assertEquals(CarChrome(clock = false, phoneSignal = true, battery = false), drawn(2))
        assertEquals(CarChrome(clock = false, phoneSignal = false, battery = true), drawn(4))
        // Bit 8 (native media during voice) is not a status item.
        assertEquals(CarChrome.ALL, drawn(1 or 2 or 4 or 8))
        // UI elements are not read below 4.3.
        assertEquals(CarChrome.NONE, drawn(0, UiElement.UI_ELEMENT_CLOCK))
    }

    @Test
    fun newerHeadUnitsListIt() {
        fun drawn(bits: Int, vararg elements: UiElement) = ScreenRules(atLeast43 = true, sessionBits = bits).drawn(elements.toList())
        assertEquals(CarChrome.NONE, drawn(0))
        assertEquals(CarChrome(clock = true, phoneSignal = false, battery = false), drawn(0, UiElement.UI_ELEMENT_CLOCK))
        assertEquals(CarChrome(clock = false, phoneSignal = true, battery = true),
            drawn(0, UiElement.UI_ELEMENT_BATTERY_LEVEL, UiElement.UI_ELEMENT_PHONE_SIGNAL, UiElement.UI_ELEMENT_NATIVE_UI_AFFORDANCE))
        // The session bits are not read from 4.3 on.
        assertEquals(CarChrome.NONE, drawn(1 or 2 or 4))
    }

    /** The names are what the connection log shows, so they stay the ones head unit reports have always had. */
    @Test
    fun theFocusKeepsItsNames() {
        assertEquals(VideoFocusMode.entries.map { it.name.removePrefix("VIDEO_FOCUS_") }, VideoFocusMode.entries.map { it.toScreenFocus().name })
        assertEquals(ScreenFocus.entries.size, VideoFocusMode.entries.size)
    }

    @Test
    fun codecsThereAndBack() {
        for (kind in VideoCodecKind.entries) assertEquals(kind, kind.toMediaCodecType().toVideoCodecKind())
    }
}
