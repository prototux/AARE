package net.prototux.aare.car

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which ending session may clear the full-volume marker. */
class FullVolumeMarkerTest {
    private val old = Any()
    private val new = Any()

    /** The marker's holder is process-wide: a failed test must not leave one for the next. */
    @After fun release() {
        FullVolumeMarker.release(old)
        FullVolumeMarker.release(new)
    }

    @Test fun theSessionThatSetItClearsIt() {
        FullVolumeMarker.hold(old)
        assertTrue(FullVolumeMarker.release(old))
    }

    /** As before: a session that found the marker (a killed session's) and repaired clears it at its end. */
    @Test fun aSessionThatNeverSetItClearsItWhenNobodyHoldsIt() {
        assertTrue(FullVolumeMarker.release(old))
    }

    @Test fun anOldSessionLeavesTheNewSessionsMarker() {
        FullVolumeMarker.hold(old)
        FullVolumeMarker.hold(new)
        assertFalse(FullVolumeMarker.release(old))
        assertTrue(FullVolumeMarker.release(new))
    }

    @Test fun anOldSessionWithoutFullVolumeLeavesTheNewSessionsMarker() {
        FullVolumeMarker.hold(new)
        assertFalse(FullVolumeMarker.release(old))
        assertTrue(FullVolumeMarker.release(new))
    }

    @Test fun theOldSessionClearsItWhileTheNewOneHasNotSetIt() {
        FullVolumeMarker.hold(old)
        assertTrue(FullVolumeMarker.release(old))
        assertTrue(FullVolumeMarker.release(new))
    }

    /**
     * Known gap: a session only learns in its teardown that it was replaced. One whose capture
     * restarts before takes the marker back, and its end then clears it although the new session
     * still records at full volume. Pinned here so the step that closes the gap shows as a test change.
     */
    @Test fun knownGapAnOldSessionThatHoldsAgainClearsTheNewSessionsMarker() {
        FullVolumeMarker.hold(old)
        FullVolumeMarker.hold(new)
        FullVolumeMarker.hold(old)
        assertTrue(FullVolumeMarker.release(old))
    }
}
