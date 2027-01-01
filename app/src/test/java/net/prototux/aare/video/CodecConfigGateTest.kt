package net.prototux.aare.video

import net.prototux.aare.link.VideoCodecKind
import net.prototux.aare.video.CodecConfigGate.Source
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecConfigGateTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private val sps = bytes(0, 0, 0, 1, 0x67, 11, 12)
    private val pps = bytes(0, 0, 0, 1, 0x68, 13)
    private val idr = bytes(0, 0, 0, 1, 0x65, 14, 15)
    private val delta = bytes(0, 0, 0, 1, 0x41, 16)
    private val csd0 = bytes(0, 0, 0, 1, 0x67, 21)
    private val csd1 = bytes(0, 0, 0, 1, 0x68, 22)
    private val vps = bytes(0, 0, 0, 1, 0x40, 1, 31)
    private val sps265 = bytes(0, 0, 0, 1, 0x42, 1, 32)
    private val pps265 = bytes(0, 0, 1, 0x44, 1, 33)
    private val idr265 = bytes(0, 0, 1, 0x26, 1, 34)

    private fun CodecConfigGate.frame(data: ByteArray, keyFrame: Boolean = true) = beforeFrame(data, 0, data.size, keyFrame)

    @Test
    fun flaggedConfigThenFramesAddsNothing() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        gate.onOutputFormat(csd0, csd1)
        assertTrue(gate.onFlaggedConfig(sps + pps))
        assertNull(gate.frame(sps + pps + idr))
        assertNull(gate.frame(delta, keyFrame = false))
        assertNull(gate.frame(sps + pps + idr))
    }

    @Test
    fun repeatedFlaggedConfigsAllPassWhenTheGateSuppliedNone() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        assertTrue(gate.onFlaggedConfig(sps + pps))
        assertTrue(gate.onFlaggedConfig(sps + pps))
        assertNull(gate.frame(idr))
        assertTrue(gate.onFlaggedConfig(sps + pps))
    }

    @Test
    fun keyFrameWithParameterSetsSuppliesThemOnce() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        val supplied = gate.frame(sps + pps + idr)!!
        assertEquals(Source.KEY_FRAME, supplied.source)
        assertArrayEquals(sps + pps, supplied.config)
        assertNull(gate.frame(sps + pps + idr))
    }

    @Test
    fun firstFrameWinsOverTheEncoderFormat() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        gate.onOutputFormat(csd0, csd1)
        assertArrayEquals(sps + pps, gate.frame(sps + pps + idr)!!.config)
    }

    @Test
    fun threeByteStartCodesAndLeadingUnitsAreHandled() {
        val aud = bytes(0, 0, 0, 1, 0x09, 0xf0)
        val sei = bytes(0, 0, 1, 0x06, 5, 1)
        val sps3 = bytes(0, 0, 1, 0x67, 11, 12)
        val pps3 = bytes(0, 0, 1, 0x68, 13)
        val frame = aud + sei + sps3 + pps + bytes(0, 0, 1, 0x65, 14)
        assertArrayEquals(sps3 + pps, parameterSets(VideoCodecKind.H264, frame, 0, frame.size))
        assertArrayEquals(sps + pps3, parameterSets(VideoCodecKind.H264, sps + pps3 + idr, 0, sps.size + pps3.size + idr.size))
    }

    @Test
    fun h265NeedsVpsSpsAndPps() {
        val aud = bytes(0, 0, 0, 1, 0x46, 1, 0x50)
        val sei = bytes(0, 0, 1, 0x4e, 1, 5)
        val gate = CodecConfigGate(VideoCodecKind.H265)
        val supplied = gate.frame(aud + vps + sps265 + pps265 + sei + idr265)!!
        assertEquals(Source.KEY_FRAME, supplied.source)
        assertArrayEquals(vps + sps265 + pps265, supplied.config)
        val noVps = sps265 + pps265 + idr265
        assertNull(parameterSets(VideoCodecKind.H265, noVps, 0, noVps.size))
        // H.264's type bits read these as something else: the codec decides how a header is read.
        val all = vps + sps265 + pps265 + idr265
        assertNull(parameterSets(VideoCodecKind.H264, all, 0, all.size))
    }

    @Test
    fun keyFrameWithoutParameterSetsUsesTheEncoderFormat() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        gate.onOutputFormat(csd0, csd1)
        val supplied = gate.frame(idr)!!
        assertEquals(Source.ENCODER_FORMAT, supplied.source)
        assertArrayEquals(csd0 + csd1, supplied.config)
        assertNull(gate.frame(idr))
    }

    @Test
    fun nonKeyFirstFrameUsesTheEncoderFormat() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        gate.onOutputFormat(csd0, csd1)
        // Not scanned: a frame that is not a key frame is never the source of the config.
        val supplied = gate.frame(sps + pps + delta, keyFrame = false)!!
        assertEquals(Source.ENCODER_FORMAT, supplied.source)
        assertArrayEquals(csd0 + csd1, supplied.config)
    }

    @Test
    fun h265IncompleteKeyFrameUsesTheEncoderFormat() {
        val gate = CodecConfigGate(VideoCodecKind.H265)
        gate.onOutputFormat(vps + sps265 + pps265, null)
        val supplied = gate.frame(sps265 + pps265 + idr265)!!
        assertEquals(Source.ENCODER_FORMAT, supplied.source)
        assertArrayEquals(vps + sps265 + pps265, supplied.config)
    }

    @Test
    fun encoderFormatWithEverythingInCsd0IsEnough() {
        val gate = CodecConfigGate(VideoCodecKind.H265)
        gate.onOutputFormat(vps + sps265 + pps265, null)
        assertArrayEquals(vps + sps265 + pps265, gate.frame(idr265, keyFrame = false)!!.config)
    }

    @Test
    fun emptyOrMissingCsd0IsNoConfig() {
        for (csd in listOf(ByteArray(0), null)) {
            val gate = CodecConfigGate(VideoCodecKind.H264)
            gate.onOutputFormat(csd, csd1)
            assertEquals(Source.NONE, gate.frame(idr)!!.source)
        }
    }

    @Test
    fun incompleteEncoderFormatIsNotSentAndKeyFramesAreStillTried() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        // An SPS without its PPS.
        gate.onOutputFormat(csd0, null)
        assertEquals(Source.NONE, gate.frame(delta, keyFrame = false)!!.source)
        val supplied = gate.frame(sps + pps + idr)!!
        assertEquals(Source.KEY_FRAME, supplied.source)
        assertArrayEquals(sps + pps, supplied.config)
    }

    @Test
    fun encoderFormatWithoutStartCodesIsNotSent() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        // Length-prefixed parameter sets: not what the car's decoder reads.
        gate.onOutputFormat(bytes(1, 0x64, 0, 0x1f, 0xff, 0xe1, 0, 2, 0x67, 21), bytes(1, 0, 2, 0x68, 22))
        assertEquals(Source.NONE, gate.frame(idr)!!.source)
    }

    @Test
    fun aNewOutputFormatReplacesTheStoredOne() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        gate.onOutputFormat(csd0, csd1)
        gate.onOutputFormat(null, null)
        assertEquals(Source.NONE, gate.frame(idr)!!.source)
    }

    @Test
    fun offsetAndLengthReachTheScanThroughTheGate() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        gate.onOutputFormat(csd0, csd1)
        // The PPS sits in the headroom, not in the frame: the frame alone has no full config.
        val data = pps + sps + idr
        val supplied = gate.beforeFrame(data, pps.size, sps.size + idr.size, true)!!
        assertEquals(Source.ENCODER_FORMAT, supplied.source)
        assertArrayEquals(csd0 + csd1, supplied.config)
    }

    @Test
    fun nothingAvailableIsReportedOnce() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        val miss = gate.frame(idr)!!
        assertEquals(Source.NONE, miss.source)
        assertNull(miss.config)
        assertNull(gate.frame(delta, keyFrame = false))
        assertNull(gate.frame(idr))
    }

    @Test
    fun laterKeyFrameStillSuppliesAfterAMiss() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        assertEquals(Source.NONE, gate.frame(delta, keyFrame = false)!!.source)
        val supplied = gate.frame(sps + pps + idr)!!
        assertEquals(Source.KEY_FRAME, supplied.source)
        assertArrayEquals(sps + pps, supplied.config)
        assertNull(gate.frame(sps + pps + idr))
    }

    @Test
    fun lateFlaggedConfigIdenticalToTheSuppliedOneIsSkipped() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        gate.frame(sps + pps + idr)
        // Every identical copy, for as long as the encoder sends nothing else.
        assertFalse(gate.onFlaggedConfig(sps + pps))
        assertFalse(gate.onFlaggedConfig(sps + pps))
        assertNull(gate.frame(sps + pps + idr))
    }

    @Test
    fun lateFlaggedConfigIdenticalToTheEncoderFormatOneIsSkipped() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        gate.onOutputFormat(csd0, csd1)
        assertEquals(Source.ENCODER_FORMAT, gate.frame(idr)!!.source)
        assertFalse(gate.onFlaggedConfig(csd0 + csd1))
        assertTrue(gate.onFlaggedConfig(sps + pps))
    }

    @Test
    fun lateFlaggedConfigIsStillRecognisedWhenTheSinkChangedTheArray() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        gate.frame(sps + pps + idr)!!.config!!.fill(0)
        assertFalse(gate.onFlaggedConfig(sps + pps))
    }

    @Test
    fun sameParameterSetsWithOtherStartCodesCountAsDifferent() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        gate.frame(sps + pps + idr)
        assertTrue(gate.onFlaggedConfig(bytes(0, 0, 1, 0x67, 11, 12) + pps))
    }

    @Test
    fun flaggedConfigAfterAMissPassesAndEndsTheSearch() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        assertEquals(Source.NONE, gate.frame(idr)!!.source)
        assertTrue(gate.onFlaggedConfig(sps + pps))
        assertNull(gate.frame(sps + pps + idr))
    }

    @Test
    fun lateFlaggedConfigThatDiffersPassesThrough() {
        val gate = CodecConfigGate(VideoCodecKind.H264)
        gate.frame(sps + pps + idr)
        val other = sps + bytes(0, 0, 0, 1, 0x68, 99)
        assertTrue(gate.onFlaggedConfig(other))
        // From here the encoder's configs are the stream's: none is held back any more.
        assertTrue(gate.onFlaggedConfig(sps + pps))
        assertNull(gate.frame(sps + pps + idr))
    }

    @Test
    fun offsetAndLengthBoundTheScan() {
        val frame = bytes(9, 9) + sps + pps + idr + pps
        assertArrayEquals(sps + pps, parameterSets(VideoCodecKind.H264, frame, 2, sps.size + pps.size + idr.size))
        // The PPS lies beyond the length given: not read.
        assertNull(parameterSets(VideoCodecKind.H264, sps + pps, 0, sps.size))
        // Headroom that happens to hold a parameter set is not part of the frame.
        val headroom = pps + sps + idr
        assertNull(parameterSets(VideoCodecKind.H264, headroom, pps.size, sps.size + idr.size))
    }

    @Test
    fun truncatedInputIsSafe() {
        assertNull(parameterSets(VideoCodecKind.H264, ByteArray(0), 0, 0))
        assertNull(parameterSets(VideoCodecKind.H264, bytes(0, 0, 0, 1), 0, 4))
        assertNull(parameterSets(VideoCodecKind.H264, bytes(0, 0, 1), 0, 3))
        val cut = sps + bytes(0, 0, 0, 1)
        assertNull(parameterSets(VideoCodecKind.H264, cut, 0, cut.size))
        // A length beyond the array is cut to the array.
        assertArrayEquals(sps + pps, parameterSets(VideoCodecKind.H264, sps + pps, 0, 1000))
        // A PPS cut right after its header byte still counts: what is there is what gets sent.
        val headerOnly = sps + bytes(0, 0, 0, 1, 0x68)
        assertArrayEquals(headerOnly, parameterSets(VideoCodecKind.H264, headerOnly, 0, headerOnly.size))
    }

    @Test
    fun scanStopsAtTheFirstSlice() {
        val spsAfter = sps + idr + pps
        assertNull(parameterSets(VideoCodecKind.H264, spsAfter, 0, spsAfter.size))
        val repeated = sps + pps + idr + bytes(0, 0, 0, 1, 0x68, 77)
        assertArrayEquals(sps + pps, parameterSets(VideoCodecKind.H264, repeated, 0, repeated.size))
        val nonIdrFirst = delta + sps + pps
        assertNull(parameterSets(VideoCodecKind.H264, nonIdrFirst, 0, nonIdrFirst.size))
        val h265 = bytes(0, 0, 1, 0x40, 1) + bytes(0, 0, 1, 0x42, 1) + bytes(0, 0, 1, 0x02, 1) + bytes(0, 0, 1, 0x44, 1)
        assertNull(parameterSets(VideoCodecKind.H265, h265, 0, h265.size))
    }

    @Test
    fun vp9AndAv1AreUntouched() {
        for (kind in listOf(VideoCodecKind.VP9, VideoCodecKind.AV1)) {
            val gate = CodecConfigGate(kind)
            gate.onOutputFormat(csd0, csd1)
            assertNull(gate.frame(sps + pps + idr))
            assertNull(gate.frame(delta, keyFrame = false))
            assertTrue(gate.onFlaggedConfig(csd0))
            assertTrue(gate.onFlaggedConfig(csd0))
            assertNull(parameterSets(kind, sps + pps + idr, 0, sps.size + pps.size + idr.size))
        }
    }
}
