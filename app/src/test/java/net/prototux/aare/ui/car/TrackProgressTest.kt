package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.ProgressLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackProgressTest {
    @Test fun aPlainLineIsAsHighAsItWas() {
        assertEquals(6.dp, trackProgressHeight(ProgressLook.LINE, 6.dp))
        assertEquals(8.dp, trackProgressHeight(ProgressLook.LINE, 8.dp))
        assertEquals(6.dp, trackProgressHeight(ProgressLook.RING, 6.dp))
    }

    @Test fun blocksLightUpOneByOne() {
        assertEquals(30, trackBlocks(404.dp))
        assertEquals(6, trackBlocks(20.dp))
        assertEquals(80, trackBlocks(4000.dp))
        assertEquals(0, playedBlocks(0f, 30))
        assertEquals(1, playedBlocks(0.01f, 30))
        assertEquals(15, playedBlocks(0.5f, 30))
        assertEquals(29, playedBlocks(0.96f, 30))
        assertEquals(30, playedBlocks(1f, 30))
        assertEquals(30, playedBlocks(1.5f, 30))
        assertEquals((0..30).toList(), (0..1000).map { playedBlocks(it / 1000f, 30) }.distinct())
    }

    @Test fun theWaveGlidesAtThirtyPicturesASecondOnAnyScreen() {
        for (hz in listOf(30, 60, 90)) {
            val pace = WavePace()
            val steps = (0..10L * hz).map { pace.step(7_000_000_000L + it * 1_000_000_000L / hz) }.filter { it > 0f }
            assertEquals("pictures at $hz Hz", 300, steps.size)
            assertEquals("lengths in ten seconds at $hz Hz", 5f, steps.sum(), 0.001f)
            assertTrue("no jump at $hz Hz", steps.max() < 0.018f)
        }
    }

    @Test fun aLatePictureDoesNotSlowTheWave() {
        val pace = WavePace()
        assertEquals(0f, pace.step(1_000_000_000L), 0f)
        assertEquals(0.1f, pace.step(1_200_000_000L), 0.0001f)
        // A beat that was set back is left out.
        assertEquals(0f, pace.step(1_190_000_000L), 0f)
        assertEquals(0.02f, pace.step(1_240_000_000L), 0.0001f)
    }

    @Test fun theWaveComesBackToWhereItWas() {
        assertEquals(0f, waveHeight(0f, 32f), 0.0001f)
        assertEquals(1f, waveHeight(8f, 32f), 0.0001f)
        // A whole length further on it's the same: that's why shifting the path is enough.
        for (x in 0..32) assertEquals(waveHeight(x.toFloat(), 32f), waveHeight(x + 32f, 32f), 0.0001f)
    }

    @Test fun theDisplaysDigits() {
        assertEquals("1:34", segmentDigits("1:34"))
        // The font has no other digits than these.
        assertEquals("12:05", segmentDigits("\u0661\u0662:\u0660\u0665"))
        assertEquals("8:88:88", unlitDigits("1:02:03"))
    }

    @Test fun thePositionRunsOnOnlyWhilePlaying() {
        assertEquals(12_000L, mediaPosition(10_000, playing = true, updatedAtMs = 1_000, nowMs = 3_000))
        assertEquals(10_000L, mediaPosition(10_000, playing = false, updatedAtMs = 1_000, nowMs = 3_000))
        assertEquals(10_000L, mediaPosition(10_000, playing = true, updatedAtMs = 3_000, nowMs = 1_000))
        assertEquals(0.5f, mediaProgress(10_000, 24_000, playing = true, updatedAtMs = 1_000, nowMs = 3_000), 0.0001f)
        assertTrue(mediaProgress(30_000, 24_000, playing = true, updatedAtMs = 0, nowMs = 0) == 1f)
    }
}
