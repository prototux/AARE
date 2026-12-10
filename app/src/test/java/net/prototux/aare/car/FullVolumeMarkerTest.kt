package net.prototux.aare.car

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which ending session may clear the full-volume marker. */
class FullVolumeMarkerTest {
    private val old = Any()
    private val new = Any()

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
}
