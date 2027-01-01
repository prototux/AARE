package net.prototux.aare.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class CarCaptureTest {
    private fun channels(argb: Int) = Triple((argb shr 16) and 0xff, (argb shr 8) and 0xff, argb and 0xff)

    @Test
    fun limitedRangeBlackAndWhite() {
        assertEquals(0xff000000.toInt(), yuvToArgb(16, 128, 128))
        // Below black clamps to black; white comes out within a step of 255 (integer maths).
        assertEquals(0xff000000.toInt(), yuvToArgb(0, 128, 128))
        val (r, g, b) = channels(yuvToArgb(235, 128, 128))
        assertTrue("white was $r,$g,$b", r >= 254 && g >= 254 && b >= 254)
        assertEquals(0xff, yuvToArgb(235, 128, 128) ushr 24)
    }

    @Test
    fun primaryColoursComeOutNearlyPure() {
        // BT.601 limited-range red, green and blue.
        fun near(expected: Triple<Int, Int, Int>, argb: Int) {
            val got = channels(argb)
            listOf(expected.first to got.first, expected.second to got.second, expected.third to got.third).forEach { (e, a) ->
                assertTrue("expected $expected, got $got", kotlin.math.abs(e - a) <= 3)
            }
        }
        near(Triple(255, 0, 0), yuvToArgb(81, 90, 240))
        near(Triple(0, 255, 0), yuvToArgb(145, 54, 34))
        near(Triple(0, 0, 255), yuvToArgb(41, 240, 110))
    }

    @Test
    fun treeLabelsAndDeliveredPaths() {
        assertEquals("Movies/AARE", treeLabel("primary:Movies/AARE"))
        assertEquals("DCIM", treeLabel("1234-5678:DCIM"))
        assertEquals("primary", treeLabel("primary:"))
        assertEquals("downloads", treeLabel("downloads"))

        assertEquals("Movies/AARE/car.mp4", deliveredLabel("Movies/AARE", "car.mp4"))
        assertEquals("car.mp4", deliveredLabel(null, "car.mp4"))
        assertEquals("car.mp4", deliveredLabel("", "car.mp4"))
    }

    @Test
    fun fileNamesCarryMillisecondsSoTheyDontCollide() {
        val now = Date()
        val name = captureFileName("png", now)
        assertTrue(name, Regex("""car-\d{8}-\d{6}-\d{3}\.png""").matches(name))
        assertNotEquals(name, captureFileName("png", Date(now.time + 1)))
        assertTrue(captureFileName("mp4", now).endsWith(".mp4"))
    }

    @Test
    fun sampleTimestampsStayMonotonic() {
        assertEquals(0L, nextSamplePtsUs(firstUs = 1_000_000L, lastWrittenUs = 0L, ptsUs = 1_000_000L))
        assertEquals(33_333L, nextSamplePtsUs(firstUs = 1_000_000L, lastWrittenUs = 0L, ptsUs = 1_033_333L))
        // Clock offset jitter backwards: clamps to lastWrittenUs instead of moving backwards.
        assertEquals(33_333L, nextSamplePtsUs(firstUs = 1_000_000L, lastWrittenUs = 33_333L, ptsUs = 1_033_000L))
        assertEquals(0L, nextSamplePtsUs(firstUs = 1_000_000L, lastWrittenUs = 0L, ptsUs = 999_000L))
    }

    @Test
    fun recordingStopsBeforeThePhoneIsFull() {
        assertTrue(roomToRecord(20_000_000_000L))
        assertTrue(roomToRecord(1_000_000_000L))
        assertFalse(roomToRecord(999_999_999L))
        // What File.usableSpace says when it can't tell.
        assertFalse(roomToRecord(0L))
    }

    @Test
    fun aMoveThatWouldFillThePhoneIsntTried() {
        assertTrue(copyFits("primary:Movies/AARE", size = 300_000_000L, usable = 900_000_000L))
        assertFalse(copyFits("primary:Movies/AARE", size = 3_000_000_000L, usable = 900_000_000L))
        // A memory card has its own space.
        assertTrue(copyFits("1234-5678:AARE", size = 3_000_000_000L, usable = 900_000_000L))
    }

    @Test
    fun idleStreamDoesNoWork() {
        val state = CaptureStreamState()
        val d1 = state.onFrame(recordingWanted = false, screenshotWanted = false, keyFrame = false)
        val d2 = state.onFrame(recordingWanted = false, screenshotWanted = false, keyFrame = true)
        assertSame(CaptureDecision.IDLE, d1)
        assertSame(CaptureDecision.IDLE, d2)
        assertFalse(state.recorderActive)
    }

    @Test
    fun recordingStartsOnKeyFrameWritesAndStopsCleanly() {
        val state = CaptureStreamState()
        // Turned on mid-stream on a delta frame: starts recorder, asks for key frame once, skips delta.
        val d1 = state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = false)
        assertEquals(CaptureDecision(startRecorder = true, requestKeyFrame = true), d1)
        assertTrue(state.recorderActive)

        // Second delta before key frame arrives: doesn't spam key-frame requests.
        val d2 = state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = false)
        assertEquals(CaptureDecision(), d2)

        // Key frame arrives: written to recorder.
        val d3 = state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = true)
        assertEquals(CaptureDecision(recordFrame = true), d3)

        // Subsequent delta frames write normally.
        val d4 = state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = false)
        assertEquals(CaptureDecision(recordFrame = true), d4)

        // Turned off: stops recorder and skips the frame.
        val d5 = state.onFrame(recordingWanted = false, screenshotWanted = false, keyFrame = false)
        assertEquals(CaptureDecision(stopRecorder = true), d5)
        assertFalse(state.recorderActive)

        // Next frame is back to idle zero-allocation path.
        assertSame(CaptureDecision.IDLE, state.onFrame(recordingWanted = false, screenshotWanted = false, keyFrame = false))
    }

    @Test
    fun recordingResyncsOnNaturalKeyFrameAfterDropWithoutForcingKeyFrames() {
        val state = CaptureStreamState()
        assertEquals(CaptureDecision(startRecorder = true, recordFrame = true),
            state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = true))
        state.onRecordDropped()

        // Deltas after a drop wait for the encoder's natural key frame and never force key frames on the car stream.
        assertEquals(CaptureDecision(),
            state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = false))
        assertEquals(CaptureDecision(),
            state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = false))

        // Natural key frame arrives and resumes writing; a repeated drop still never forces key frames.
        assertEquals(CaptureDecision(recordFrame = true),
            state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = true))
        state.onRecordDropped()
        assertEquals(CaptureDecision(),
            state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = false))
    }

    @Test
    fun failedRecorderHaltsRecordingUntilSwitchIsReset() {
        val state = CaptureStreamState()
        assertEquals(CaptureDecision(startRecorder = true, recordFrame = true),
            state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = true))

        state.onRecordFailed()
        assertFalse(state.recorderActive)
        assertTrue(state.recordFailed)

        // While the switch stays on, no retries, no copies, and no forced key frames.
        assertSame(CaptureDecision.IDLE,
            state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = false))
        assertSame(CaptureDecision.IDLE,
            state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = true))

        // Screenshots still work independently while recording is in the failed state.
        assertEquals(CaptureDecision(captureScreenshot = true),
            state.onFrame(recordingWanted = true, screenshotWanted = true, keyFrame = true))

        // Turning the switch off clears the failure so turning it back on starts a fresh recording.
        assertSame(CaptureDecision.IDLE,
            state.onFrame(recordingWanted = false, screenshotWanted = false, keyFrame = false))
        assertFalse(state.recordFailed)
        assertEquals(CaptureDecision(startRecorder = true, recordFrame = true),
            state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = true))
    }

    @Test
    fun outOfBandStopAllowsImmediateRestart() {
        val state = CaptureStreamState()
        state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = true)
        assertTrue(state.onStopRequested())
        assertFalse(state.recorderActive)
        // Turning back on before the next frame starts a fresh recorder.
        assertEquals(CaptureDecision(startRecorder = true, recordFrame = true),
            state.onFrame(recordingWanted = true, screenshotWanted = false, keyFrame = true))
        assertTrue(state.onClose())
        assertFalse(state.recorderActive)
    }

    @Test
    fun screenshotRequestsKeyFrameOnceAndCapturesAlongsideRecording() {
        val state = CaptureStreamState()
        // Screenshot while recording is off.
        assertEquals(CaptureDecision(requestKeyFrame = true),
            state.onFrame(recordingWanted = false, screenshotWanted = true, keyFrame = false))
        assertEquals(CaptureDecision(),
            state.onFrame(recordingWanted = false, screenshotWanted = true, keyFrame = false))
        assertEquals(CaptureDecision(captureScreenshot = true),
            state.onFrame(recordingWanted = false, screenshotWanted = true, keyFrame = true))

        // Screenshot while recording is active: both record and capture on the key frame.
        assertEquals(CaptureDecision(startRecorder = true, recordFrame = true, captureScreenshot = true),
            state.onFrame(recordingWanted = true, screenshotWanted = true, keyFrame = true))
    }
}
