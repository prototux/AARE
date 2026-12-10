package net.prototux.aare.video

import net.prototux.aare.video.VideoEncoder.Companion.softwareH264Encoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which software H.264 encoder the opt-in picks from the phone's encoder list (null: the default path). */
class SoftwareH264EncoderTest {
    @Test
    fun codec2EncoderOnAndroid10AndLater() {
        val phone = listOf("c2.qti.avc.encoder", "c2.android.avc.encoder", "c2.android.hevc.encoder")
        assertEquals("c2.android.avc.encoder", softwareH264Encoder(phone))
    }

    @Test
    fun omxEncoderBeforeAndroid10() {
        val phone = listOf("OMX.qcom.video.encoder.avc", "OMX.google.h264.encoder")
        assertEquals("OMX.google.h264.encoder", softwareH264Encoder(phone))
    }

    @Test
    fun codec2WinsWhenBothNamesAreListed() {
        // Some releases keep the OMX name as an alias of the Codec2 encoder; the list order doesn't matter.
        val phone = listOf("OMX.google.h264.encoder", "c2.android.avc.encoder")
        assertEquals("c2.android.avc.encoder", softwareH264Encoder(phone))
    }

    @Test
    fun noSoftwareEncoderMeansTheDefaultPath() {
        assertNull(softwareH264Encoder(listOf("c2.exynos.h264.encoder", "OMX.Exynos.AVC.Encoder")))
        assertNull(softwareH264Encoder(emptyList()))
    }

    @Test
    fun otherSoftwareEncodersAreNotMistakenForIt() {
        // The software HEVC or VP8 encoder must not be picked for H.264.
        assertNull(softwareH264Encoder(listOf("c2.android.hevc.encoder", "OMX.google.vp8.encoder")))
    }
}
