package net.prototux.aare.tts

import net.prototux.aare.link.pcm.PcmFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenTonesTest {
    private fun sample(b: ByteArray, frame: Int, channels: Int = 1) =
        ((b[frame * channels * 2 + 1].toInt() shl 8) or (b[frame * channels * 2].toInt() and 0xff)).toShort().toInt()

    private fun zeroCrossings(b: ByteArray, fromFrame: Int, toFrame: Int): Int {
        var count = 0
        var prev = sample(b, fromFrame)
        for (f in (fromFrame + 1) until toFrame) {
            val cur = sample(b, f)
            if ((prev < 0 && cur >= 0) || (prev >= 0 && cur < 0)) count++
            prev = cur
        }
        return count
    }

    @Test fun lengthIsTwoNotesAndAGap() {
        val t = ListenTones.tone(PcmFormat(16_000, 1), start = true)
        assertEquals((16_000 * ListenTones.NOTE_MS / 1000 * 2 + 16_000 * ListenTones.GAP_MS / 1000) * 2, t.size)
    }

    @Test fun edgesAreSilentSoNoClick() {
        val t = ListenTones.tone(PcmFormat(16_000, 1), start = false)
        assertEquals(0, sample(t, 0))
        assertTrue(kotlin.math.abs(sample(t, t.size / 2 - 1)) < 200)
    }

    @Test fun stereoChannelsMatch() {
        val t = ListenTones.tone(PcmFormat(48_000, 2), start = true)
        for (f in listOf(100, 500, 2000)) assertEquals(sample(t, f, 2), ((t[f * 4 + 3].toInt() shl 8) or (t[f * 4 + 2].toInt() and 0xff)).toShort().toInt())
    }

    @Test fun startRisesAndStopFalls() {
        val rate = 16_000
        val noteFrames = rate * ListenTones.NOTE_MS / 1000
        val secondStart = noteFrames + rate * ListenTones.GAP_MS / 1000
        val startTone = ListenTones.tone(PcmFormat(rate, 1), start = true)
        val stopTone = ListenTones.tone(PcmFormat(rate, 1), start = false)
        assertTrue(zeroCrossings(startTone, 0, noteFrames) < zeroCrossings(startTone, secondStart, secondStart + noteFrames))
        assertTrue(zeroCrossings(stopTone, 0, noteFrames) > zeroCrossings(stopTone, secondStart, secondStart + noteFrames))
    }

    @Test fun resetAllowsStartChimeAgainAfterDisconnect() {
        val src = CarVoice.Source(PcmFormat(16_000, 1))
        src.start()
        try {
            val q = CarVoice.current!!
            val expectedBytes = ListenTones.tone(PcmFormat(16_000, 1), true).size
            ListenTones.reset()
            ListenTones.play(start = true)
            assertEquals(expectedBytes, q.pendingBytes)
            // Duplicate start without close or reset pushes nothing new.
            ListenTones.play(start = true)
            assertEquals(expectedBytes, q.pendingBytes)
            // After reset (session teardown), start chimes again.
            q.flush()
            ListenTones.reset()
            ListenTones.play(start = true)
            assertEquals(expectedBytes, q.pendingBytes)
        } finally {
            ListenTones.reset()
            src.release()
        }
    }
}
