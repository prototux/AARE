package net.prototux.aare.host

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullScreenAfterVoiceTest {
    private val v = FullScreenAfterVoice<String>()

    @Test fun comesBackOnceTheVoiceIsOverAndTheMusicPlays() {
        v.begin("player", 0)
        assertFalse(v.shouldReopen("player", playing = false, active = true, nowMs = 100))
        assertFalse(v.shouldReopen("player", playing = false, active = false, nowMs = 1_000))
        assertTrue(v.shouldReopen("player", playing = true, active = false, nowMs = 2_300))
        assertFalse(v.shouldReopen("player", playing = true, active = false, nowMs = 2_400))
    }

    @Test fun notWhileTheAssistantsBarIsUp() {
        v.begin("player", 0)
        assertFalse(v.shouldReopen("player", playing = true, active = true, nowMs = 20_000))
        // The bar stayed up a while: the window counts from when it went.
        assertTrue(v.shouldReopen("player", playing = true, active = false, nowMs = 45_000))
    }

    @Test fun waitsForBackFromTheAssistantsScreen() {
        v.begin("player", 0)
        assertFalse(v.shouldReopen("assistant", playing = true, active = true, nowMs = 500))
        assertFalse(v.shouldReopen("assistant", playing = true, active = false, nowMs = 2_000))
        assertTrue(v.shouldReopen("player", playing = true, active = false, nowMs = 6_000))
    }

    @Test fun theVoiceButtonsScreenChangeBeforeTheMicKeepsIt() {
        v.begin("player", 0)                // voice button, full screen open
        v.begin(null, 800)                  // the mic opens after the assistant's screen closed it
        v.shouldReopen("assistant", playing = false, active = true, nowMs = 900)
        v.shouldReopen("assistant", playing = false, active = false, nowMs = 4_000)
        assertTrue(v.shouldReopen("player", playing = true, active = false, nowMs = 6_000))
    }

    @Test fun notAfterTheWindow() {
        v.begin("player", 0)
        v.shouldReopen("player", playing = false, active = true, nowMs = 100)
        v.shouldReopen("player", playing = false, active = false, nowMs = 1_000)
        assertFalse(v.shouldReopen("player", playing = true, active = false, nowMs = 1_000 + FullScreenAfterVoice.WINDOW_MS + 1))
    }

    @Test fun anOldVoiceDoesntComeBackWithANewOne() {
        v.begin("player", 0)
        v.shouldReopen("player", playing = false, active = true, nowMs = 100)
        v.shouldReopen("player", playing = false, active = false, nowMs = 3_000) // music stayed paused
        v.begin(null, 600_000)              // full screen off this time
        v.shouldReopen("player", playing = false, active = true, nowMs = 600_100)
        v.shouldReopen("player", playing = false, active = false, nowMs = 603_000)
        assertFalse(v.shouldReopen("player", playing = true, active = false, nowMs = 604_000))
    }

    @Test fun aCallForgetsIt() {
        v.begin("player", 0)
        v.shouldReopen("player", playing = false, active = true, nowMs = 100)
        v.cancel()
        v.shouldReopen("player", playing = false, active = false, nowMs = 1_000)
        assertFalse(v.shouldReopen("player", playing = true, active = false, nowMs = 2_000))
    }

    @Test fun nothingWhenItWasntOpen() {
        v.begin(null, 0)
        v.shouldReopen("player", playing = false, active = true, nowMs = 100)
        assertFalse(v.shouldReopen("player", playing = true, active = false, nowMs = 2_000))
    }
}
