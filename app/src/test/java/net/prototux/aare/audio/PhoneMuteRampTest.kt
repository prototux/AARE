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
}
