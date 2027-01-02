package net.prototux.aare.aap.channels

import aap_protobuf.service.media.sink.message.VideoCodecResolutionTypeOuterClass.VideoCodecResolutionType
import aap_protobuf.service.media.sink.message.VideoConfigurationOuterClass.VideoConfiguration
import aap_protobuf.service.media.sink.message.VideoFrameRateTypeOuterClass.VideoFrameRateType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoNotesTest {
    private val config = VideoConfiguration.newBuilder().setCodecResolution(VideoCodecResolutionType.VIDEO_1280x720)
        .setFrameRate(VideoFrameRateType.VIDEO_FPS_60).setWidthMargin(0).setHeightMargin(0).setDensity(160).build()

    @Test
    fun aStartSaysWhatGoesAndWhen() {
        assertEquals("video: stream 1 starts with #2, 1280x720 at 60 fps, 340 ms after the car was ready for it, " +
            "2 ms after it gave its screen, codec config 27 bytes", VideoNotes.started(1, 2, config, 340, 2, 27))
        assertEquals("video: stream 0 starts with #0, 1280x720 at 60 fps, 0 ms after the car was ready for it, " +
            "before it gave its screen, codec config still to come", VideoNotes.started(0, 0, config, 0, null, null))
    }

    @Test
    fun aScreenTakenBackSoonIsNoted() {
        assertEquals("video: the car took its screen back after 850 ms, with 24 pictures sent and 22 acknowledged",
            VideoNotes.takenBack(850, 24, 22, phoneAsked = false))
        assertEquals("video: the car took its screen back after 10000 ms, with 0 pictures sent and 0 acknowledged",
            VideoNotes.takenBack(VideoNotes.SOON_MS, 0, 0, phoneAsked = false))
        assertNull("the driver, or the reverse camera", VideoNotes.takenBack(VideoNotes.SOON_MS + 1, 300, 300, phoneAsked = false))
        assertNull("the phone asked for it", VideoNotes.takenBack(850, 24, 22, phoneAsked = true))
    }
}
