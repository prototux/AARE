package net.prototux.aare.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlockFreezeGuardTest {
    private class FakeTrack : UnlockFreezeGuard.Track {
        var alive = true
        var released = false
        private var at = 0
        override val position: Int get() { if (alive) at += 48_000; return at }
        override fun release() { released = true }
    }

    private var now = 0L
    private var pending: Runnable? = null
    private var sound = false
    private var refuse = false
    private var tries = 0
    private val tracks = mutableListOf<FakeTrack>()

    private fun guard() = UnlockFreezeGuard(
        later = { r, _ -> pending = r },
        cancel = { pending = null },
        clock = { now },
        newTrack = { tries++; check(!refuse) { "refused" }; FakeTrack().also { tracks += it } },
        sounding = { sound },
    )

    /** Lets [seconds] of checks run. */
    private fun pass(seconds: Int) = repeat(seconds) {
        now += UnlockFreezeGuard.CHECK_MS
        val r = pending
        pending = null
        r?.run()
    }

    @Test fun playsOnlyWhileTheCarGetsSound() {
        val g = guard().apply { start() }
        assertFalse(g.playing)
        assertEquals("nothing to check without sound", null, pending)
        sound = true; g.soundChanged()
        assertTrue("at once, not at the next check", g.playing)
        pass(60)
        assertEquals(1, tracks.size)
        sound = false; g.soundChanged()
        assertFalse(g.playing)
        assertTrue(tracks.single().released)
        assertEquals(null, pending)
    }

    @Test fun secondStreamKeepsTheSameTrack() {
        val g = guard().apply { start() }
        sound = true
        // A prompt beside the music opens and closes its own stream.
        repeat(4) { g.soundChanged() }
        assertEquals(1, tracks.size)
        assertFalse(tracks.single().released)
    }

    @Test fun replacesATrackThatStopped() {
        val g = guard().apply { start() }
        sound = true; g.soundChanged()
        pass(3)
        tracks[0].alive = false
        pass(1)
        assertEquals("one still check can be the sound changing outputs", 1, tracks.size)
        pass(1)
        assertTrue(tracks[0].released)
        assertEquals(2, tracks.size)
        assertTrue(g.playing)
    }

    @Test fun aFailureIsTriedAgainLessAndLess() {
        val g = guard().apply { start() }
        refuse = true
        sound = true; g.soundChanged()
        assertFalse(g.playing)
        assertEquals(1, tries)
        pass(1); assertEquals(2, tries)
        pass(4); assertEquals(2, tries)
        pass(1); assertEquals(3, tries)
        pass(29); assertEquals(3, tries)
        refuse = false
        pass(1)
        assertTrue(g.playing)
    }

    @Test fun aNewStreamDoesNotWaitOutTheLastOnesFailures() {
        val g = guard().apply { start() }
        refuse = true
        sound = true; g.soundChanged()
        pass(6)
        assertEquals("the next try is 30 s away", 3, tries)
        sound = false; g.soundChanged()
        refuse = false
        sound = true; g.soundChanged()
        assertTrue(g.playing)
    }

    @Test fun stopBeforeStartAndStartTwiceAreHarmless() {
        val g = guard()
        g.stop()
        sound = true
        g.start(); g.start()
        assertEquals(1, tracks.size)
    }

    @Test fun nothingUntilStarted() {
        val g = guard()
        sound = true; g.soundChanged()
        assertFalse(g.playing)
        assertEquals(0, tries)
    }

    @Test fun startsWithSoundAlreadyPlaying() {
        sound = true
        assertTrue(guard().apply { start() }.playing)
    }

    @Test fun stopReleasesAndIgnoresLateChanges() {
        val g = guard().apply { start() }
        sound = true; g.soundChanged()
        g.stop()
        assertTrue(tracks.single().released)
        assertEquals(null, pending)
        g.soundChanged()
        assertFalse(g.playing)
        assertEquals(1, tracks.size)
    }

    @Test fun loopIsBelowTheCarSilenceThreshold() {
        val s = UnlockFreezeGuard.loopSamples(48_000, UnlockFreezeGuard.LOOP_MS)
        assertEquals(96_000, s.size)
        assertTrue(s.all { it.toInt() == 1 || it.toInt() == -1 })
        assertTrue("joins cleanly", s.first() != s.last())
        val bytes = ByteArray(s.size * 2).also { b -> s.forEachIndexed { i, v -> b[2 * i] = (v.toInt() and 0xff).toByte(); b[2 * i + 1] = (v.toInt() shr 8).toByte() } }
        assertTrue(CarAudioOut.isSilent(bytes, 0, bytes.size))
    }

    @Test fun onByItselfOnlyOnSamsung() {
        assertTrue(UnlockFreezeGuard.byDefault("samsung"))
        assertTrue(UnlockFreezeGuard.byDefault("Samsung"))
        assertFalse(UnlockFreezeGuard.byDefault("Google"))
    }
}
