package net.prototux.aare.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class CarAudioOutFadeTest {
    private fun pcm(vararg samples: Int) = ByteArray(samples.size * 2).also { b ->
        samples.forEachIndexed { i, v -> b[2 * i] = v.toByte(); b[2 * i + 1] = (v shr 8).toByte() }
    }
    private fun sample(b: ByteArray, i: Int) = (b[2 * i + 1].toInt() shl 8) or (b[2 * i].toInt() and 0xff)

    @Test fun fullGainLeavesSoundAlone() {
        val b = pcm(1000, -1000)
        assertEquals(1f, CarAudioOut.fade(b, 0, b.size, 1, 1f, 1f, 0.5f))
        assertEquals(1000, sample(b, 0)); assertEquals(-1000, sample(b, 1))
    }

    @Test fun fadesOutFrameByFrame() {
        val b = pcm(1000, -1000, 1000, 1000)
        assertEquals(0f, CarAudioOut.fade(b, 0, b.size, 1, 1f, 0f, 0.5f))
        assertEquals(500, sample(b, 0)); assertEquals(0, sample(b, 1)); assertEquals(0, sample(b, 3))
    }

    @Test fun stereoFramesShareTheGain() {
        val b = pcm(1000, -1000, 1000, -1000)
        assertEquals(0.5f, CarAudioOut.fade(b, 0, b.size, 2, 0f, 1f, 0.25f))
        assertEquals(250, sample(b, 0)); assertEquals(-250, sample(b, 1)); assertEquals(500, sample(b, 2))
    }
}
