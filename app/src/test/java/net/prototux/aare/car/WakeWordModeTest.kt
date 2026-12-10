package net.prototux.aare.car

import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordModeTest {
    @Test fun assistantConversationCountsAsWakeWord() {
        @Suppress("InlinedApi")
        assertTrue(isWakeWordMode(AudioManager.MODE_ASSISTANT_CONVERSATION))
    }

    @Test fun normalAndCallModesDoNotCountAsWakeWord() {
        assertFalse(isWakeWordMode(AudioManager.MODE_NORMAL))
        assertFalse(isWakeWordMode(AudioManager.MODE_RINGTONE))
        assertFalse(isWakeWordMode(AudioManager.MODE_IN_CALL))
        assertFalse(isWakeWordMode(AudioManager.MODE_IN_COMMUNICATION))
        assertFalse(isWakeWordMode(AudioManager.MODE_CALL_SCREENING))
    }
}
