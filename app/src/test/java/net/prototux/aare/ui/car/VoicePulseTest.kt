package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePulseTest {
    private fun VoicePulse.run(seconds: Float, voice: Voice, level: Float?, fps: Int = 60) = apply {
        repeat((seconds * fps).toInt()) { step(1f / fps, voice, level) }
    }

    @Test fun growsWithTheVoiceAndFallsSlower() {
        val p = VoicePulse().run(1f, Voice.LISTENS, 0f)
        val quiet = p.swell
        p.run(0.15f, Voice.LISTENS, 1f)
        assertTrue(p.swell > 0.9f)
        p.run(0.15f, Voice.LISTENS, 0f)
        assertTrue("between two words", p.swell > quiet + 0.2f)
        p.run(1.5f, Voice.LISTENS, 0f)
        assertTrue(p.swell < 0.3f)
    }

    @Test fun breathesWithoutAVoiceToGoBy() {
        val p = VoicePulse().run(1f, Voice.LISTENS, null)
        val seen = List(150) { p.step(1 / 60f, Voice.LISTENS, null); p.swell }
        assertTrue(seen.max() - seen.min() > 0.2f)
    }

    @Test fun goesOutAndThenStops() {
        val p = VoicePulse()
        assertEquals(0f, p.on, 0f)
        p.run(1f, Voice.LISTENS, null)
        assertTrue(p.on > 0.99f)
        p.run(1f, Voice.QUIET, null)
        assertEquals(0f, p.on, 0f)
    }

    @Test fun movesTheSameAtAnyFrameRate() {
        val slow = VoicePulse().run(0.2f, Voice.LISTENS, 1f, fps = 30)
        val fast = VoicePulse().run(0.2f, Voice.LISTENS, 1f, fps = 60)
        assertEquals(slow.swell, fast.swell, 0.01f)
        assertEquals(slow.on, fast.on, 0.01f)
    }
}
