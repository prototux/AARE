package net.prototux.aare.audio

import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceLevelTest {
    /** A tone of [amp] in 16-bit PCM, 20 ms of it, after [before] other bytes. */
    private fun tone(amp: Int, before: Int = 0): ByteArray {
        val out = ByteArray(before + 640) { 0x55 }
        for (i in 0 until 320) {
            val v = (amp * sin(i * 0.3)).toInt()
            out[before + 2 * i] = v.toByte()
            out[before + 2 * i + 1] = (v shr 8).toByte()
        }
        return out
    }

    /** What [meter] shows after [ms] of a sound of [db]. */
    private fun VoiceMeter.after(ms: Int, db: Float): Float { var l = 0f; repeat(ms / 20) { l = level(db, 20) }; return l }

    @Test fun loudnessInDecibels() {
        assertEquals(-96f, decibels(ByteArray(640), 0, 640), 0f)
        assertEquals(-96f, decibels(ByteArray(0), 0, 0), 0f)
        // A full tone is 3 dB under a full square wave, and half of it 6 dB less.
        assertEquals(-3f, decibels(tone(32767), 0, 640), 0.3f)
        assertEquals(-9f, decibels(tone(16384), 0, 640), 0.3f)
        // Only the part it is told of: a message has its header before the sound.
        assertEquals(-9f, decibels(tone(16384, before = 8), 8, 640), 0.3f)
    }

    @Test fun aVoiceShowsAndSilenceDoesNot() {
        val m = VoiceMeter()
        assertEquals(0f, m.after(500, -60f), 0f)
        assertTrue(m.level(-30f, 20) > 0.8f)
        assertTrue(m.level(-45f, 20) in 0.2f..0.6f)
        assertEquals(0f, m.level(-60f, 20), 0f)
    }

    @Test fun theNoiseOfDrivingIsNoVoice() {
        val m = VoiceMeter()
        // It starts in the noise: nothing to see, and a voice over it is.
        assertEquals(0f, m.after(1000, -38f), 0f)
        assertTrue(m.level(-20f, 20) > 0.4f)
        // The window opens in the middle of it: that goes away by itself.
        val opened = VoiceMeter()
        opened.after(500, -60f)
        assertTrue(opened.level(-38f, 20) > 0.5f)
        assertEquals(0f, opened.after(40_000, -38f), 0f)
    }

    @Test fun aLongSentenceStaysVisible() {
        val m = VoiceMeter()
        m.after(500, -55f)
        assertTrue(m.after(8_000, -30f) > 0.4f)
    }

    @Test fun aNewRecordingStartsAnew() {
        val m = VoiceMeter()
        m.after(500, -60f)
        assertEquals(0f, m.level(-35f, 5_000), 0f)
    }

    @Test fun startingInTheMiddleOfAWordIsRightAfterIt() {
        val m = VoiceMeter()
        m.level(-22f, 5_000)
        m.level(-58f, 20)
        assertTrue(m.level(-30f, 20) > 0.8f)
    }
}
