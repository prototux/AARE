package net.prototux.aare.audio

import net.prototux.aare.audio.CaptureMethod.PLAYBACK_CAPTURE
import net.prototux.aare.audio.CaptureMethod.ROOT_POLICY
import net.prototux.aare.audio.CaptureMethod.SHIZUKU
import net.prototux.aare.audio.CaptureMethod.SHIZUKU_POLICY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a drive's capture is planned again, and which failed methods get another try. */
class CaptureReplanTest {
    private fun env(privileged: Boolean = false, shizuku: Boolean = false, root: Boolean = false, playback: Boolean = false) =
        CaptureOrder.Env(privileged, shizuku, root, playback)

    private val nothing = env()
    private val shizuku = env(shizuku = true)
    private val silent = CaptureReplan.Decision(plan = false)

    private fun decide(before: CaptureOrder.Env, now: CaptureOrder.Env, closed: Boolean = false, nothingPlaying: Boolean = true,
        carAudioOn: Boolean = true, forcedBefore: CaptureMethod? = null, forcedNow: CaptureMethod? = forcedBefore,
        failed: Set<CaptureMethod> = emptySet()) =
        CaptureReplan.decide(closed, nothingPlaying, before, now, carAudioOn, forcedBefore, forcedNow, failed)

    @Test fun nothingPlayingAndAMethodGainedPlans() {
        val d = decide(nothing, shizuku)
        assertTrue(d.plan)
        assertEquals("Shizuku is available now", d.what)
        assertEquals("root is available now", decide(nothing, env(root = true)).what)
        assertEquals("the screen-capture consent is there now", decide(nothing, env(playback = true)).what)
    }

    @Test fun aRunningStreamIsNeverPlannedAgainWhateverChanged() {
        assertEquals(silent, decide(nothing, shizuku, nothingPlaying = false))
        assertEquals(silent, decide(env(playback = true), env(privileged = true, shizuku = true, root = true, playback = true), nothingPlaying = false))
        assertEquals(silent, decide(shizuku, shizuku, nothingPlaying = false, forcedBefore = null, forcedNow = SHIZUKU_POLICY))
        // Its failed methods stay as they are too: clearing them would change what a later step down takes.
        assertEquals(silent, decide(env(playback = true), env(shizuku = true, playback = true), nothingPlaying = false, failed = setOf(SHIZUKU_POLICY)))
    }

    @Test fun carAudioOffPlansNothing() {
        assertEquals(silent, decide(nothing, shizuku, carAudioOn = false))
        assertEquals(silent, decide(nothing, shizuku, carAudioOn = false, failed = setOf(SHIZUKU_POLICY)))
    }

    @Test fun carAudioSwitchedOnPlansWithWhatThePhoneAlreadyOffers() {
        val d = decide(shizuku, shizuku)
        assertTrue(d.plan)
        assertEquals("switched on", d.what)
    }

    @Test fun carAudioSwitchedOnWithNoMethodPlansNothing() {
        assertEquals(silent, decide(nothing, nothing))
    }

    @Test fun aForcedMethodChangedToOneThePhoneOffersPlans() {
        val both = env(shizuku = true, playback = true)
        // Screen capture was forced without a consent: nothing ran.
        val d = decide(shizuku, shizuku, forcedBefore = PLAYBACK_CAPTURE, forcedNow = SHIZUKU_POLICY)
        assertTrue(d.plan)
        assertEquals("the capture method was changed", d.what)
        assertTrue(decide(both, both, forcedBefore = ROOT_POLICY, forcedNow = null).plan)
    }

    @Test fun aForcedMethodThePhoneDoesNotOfferPlansNothing() {
        assertEquals(silent, decide(shizuku, shizuku, forcedBefore = null, forcedNow = ROOT_POLICY))
        assertEquals(silent, decide(nothing, shizuku, forcedBefore = PLAYBACK_CAPTURE))
    }

    @Test fun aRefusedMethodStaysExcludedWhileWhatItNeedsDidNotChange() {
        val failed = setOf(SHIZUKU_POLICY, SHIZUKU)
        assertEquals(silent, decide(shizuku, shizuku, failed = failed))
        // The consent arrived: screen capture is planned, Shizuku's methods stay out.
        val d = decide(shizuku, env(shizuku = true, playback = true), failed = failed)
        assertTrue(d.plan)
        assertEquals(emptySet<CaptureMethod>(), d.clear)
        // Forcing the refused method doesn't bring it back either.
        assertEquals(silent, decide(shizuku, shizuku, forcedBefore = null, forcedNow = SHIZUKU_POLICY, failed = failed))
    }

    @Test fun aRefusedMethodIsClearedWhenWhatItNeedsArrived() {
        val d = decide(nothing, shizuku, failed = setOf(SHIZUKU_POLICY, SHIZUKU, PLAYBACK_CAPTURE))
        assertTrue(d.plan)
        assertEquals(setOf(SHIZUKU_POLICY, SHIZUKU), d.clear)
    }

    @Test fun theMixedMethodIsClearedByEitherHelperArriving() {
        val root = env(root = true)
        val d = decide(root, env(root = true, shizuku = true), failed = setOf(ROOT_POLICY, SHIZUKU))
        assertTrue(d.plan)
        assertEquals(setOf(SHIZUKU), d.clear)
    }

    @Test fun aMethodWhoseMeansWentAwayIsNotCleared() {
        assertEquals(silent, decide(shizuku, nothing, failed = setOf(SHIZUKU_POLICY)))
        assertEquals(silent, decide(env(root = true, shizuku = true), shizuku, failed = setOf(SHIZUKU_POLICY, SHIZUKU)))
    }

    @Test fun aClearedMethodIsKeptClearedEvenWhenTheForcedOneLeavesNothingToPlan() {
        val d = decide(nothing, shizuku, forcedBefore = PLAYBACK_CAPTURE, failed = setOf(SHIZUKU_POLICY))
        assertFalse(d.plan)
        assertEquals(setOf(SHIZUKU_POLICY), d.clear)
        assertNull(d.what)
    }

    @Test fun aClosedSessionPlansNothing() {
        assertEquals(silent, decide(nothing, shizuku, closed = true))
        assertEquals(silent, decide(nothing, shizuku, closed = true, failed = setOf(SHIZUKU_POLICY)))
    }

    @Test fun carAudioSwitchedOffMidDriveDoesNothing() {
        // The stream keeps running until the next connection; the model has no "stop".
        assertEquals(silent, decide(shizuku, shizuku, carAudioOn = false, nothingPlaying = false))
    }
}
