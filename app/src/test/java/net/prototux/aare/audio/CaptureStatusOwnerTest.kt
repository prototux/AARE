package net.prototux.aare.audio

import net.prototux.aare.audio.CaptureMethod.PLAYBACK_CAPTURE
import net.prototux.aare.audio.CaptureMethod.ROOT_POLICY
import net.prototux.aare.audio.CaptureMethod.SHIZUKU_POLICY
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The live capture state belongs to the session that published it last: an older session's end leaves it. */
class CaptureStatusOwnerTest {
    private val a = Any()
    private val b = Any()

    @After fun clear() {
        CaptureStatus.clear(a)
        CaptureStatus.clear(b)
    }

    @Test fun aSessionPublishesAndClearsItsState() {
        CaptureStatus.publish(a) { it.copy(active = ROOT_POLICY) }
        assertEquals(CaptureStatus.Live(ROOT_POLICY), CaptureStatus.live.value)
        CaptureStatus.clear(a)
        assertNull(CaptureStatus.live.value)
    }

    @Test fun aSessionsChangesAddUp() {
        CaptureStatus.publish(a) { it.copy(failed = it.failed + (ROOT_POLICY to "refused")) }
        CaptureStatus.publish(a) { it.copy(active = PLAYBACK_CAPTURE) }
        assertEquals(CaptureStatus.Live(PLAYBACK_CAPTURE, mapOf(ROOT_POLICY to "refused")), CaptureStatus.live.value)
    }

    @Test fun theOldSessionsEndLeavesTheNewSessionsState() {
        CaptureStatus.publish(a) { it.copy(active = ROOT_POLICY) }
        CaptureStatus.publish(b) { it.copy(active = SHIZUKU_POLICY) }
        CaptureStatus.clear(a)
        assertEquals(CaptureStatus.Live(SHIZUKU_POLICY), CaptureStatus.live.value)
        CaptureStatus.clear(b)
        assertNull(CaptureStatus.live.value)
    }

    @Test fun aNewSessionStartsFromAnEmptyState() {
        CaptureStatus.publish(a) { it.copy(failed = it.failed + (ROOT_POLICY to "refused")) }
        CaptureStatus.publish(b) { it.copy(active = PLAYBACK_CAPTURE) }
        assertEquals(CaptureStatus.Live(PLAYBACK_CAPTURE), CaptureStatus.live.value)
    }

    /**
     * Known gap: a session only learns in its teardown that it was replaced. One that publishes
     * again before takes the state back, and its end then clears what the new session had shown.
     * Pinned here so the step that closes the gap shows as a test change.
     */
    @Test fun knownGapAnOldSessionThatPublishesAgainClearsTheNewSessionsState() {
        CaptureStatus.publish(a) { it.copy(active = ROOT_POLICY) }
        CaptureStatus.publish(b) { it.copy(active = SHIZUKU_POLICY) }
        CaptureStatus.publish(a) { it.copy(active = ROOT_POLICY) }
        CaptureStatus.clear(a)
        assertNull(CaptureStatus.live.value)
    }

    @Test fun clearingWithNothingPublishedIsHarmless() {
        CaptureStatus.clear(a)
        assertNull(CaptureStatus.live.value)
    }
}
