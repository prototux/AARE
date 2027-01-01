package net.prototux.aare.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneMuteRampTest {
    @Test
    fun stepsUpOneLevelAtATimeToTheSavedVolume() {
        var level = 0
        val seen = mutableListOf<Int>()
        while (true) {
            val next = PhoneMute.nextRampLevel(level, level, 4) ?: break
            seen += next
            if (next >= 4) break
            level = next
        }
        assertEquals(listOf(1, 2, 3, 4), seen)
    }

    @Test
    fun theUsersButtonsWin() {
        // Turned up (or down) during the ramp: it stops where they put it.
        assertNull(PhoneMute.nextRampLevel(current = 9, expected = 2, target = 12))
        assertNull(PhoneMute.nextRampLevel(current = null, expected = 2, target = 12))
    }

    @Test
    fun aSavedVolumeOfZeroStopsAtOnce() {
        assertEquals(0, PhoneMute.nextRampLevel(0, 0, 0))
    }

    @Test
    fun aSessionStartingWhileTheVolumeWaitsKeepsItMuted() {
        assertEquals(PhoneMute.Companion.OnCancel.KEEP, PhoneMute.onCancel(current = 0, setLast = 0))
    }

    @Test
    fun aSessionStartingHalfWayUpMutesAgain() {
        assertEquals(PhoneMute.Companion.OnCancel.MUTE, PhoneMute.onCancel(current = 3, setLast = 3))
    }

    @Test
    fun aVolumeTheUserChangedMeanwhileIsTheOneTheNextSessionSaves() {
        // Turned up during the wait or the ramp: the saved level goes, so the new session saves theirs and mutes.
        assertEquals(PhoneMute.Companion.OnCancel.FORGET, PhoneMute.onCancel(current = 12, setLast = 0))
        assertEquals(PhoneMute.Companion.OnCancel.FORGET, PhoneMute.onCancel(current = 12, setLast = 3))
    }
}
