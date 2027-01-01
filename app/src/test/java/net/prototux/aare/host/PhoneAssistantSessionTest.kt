package net.prototux.aare.host

import android.media.AudioAttributes
import net.prototux.aare.host.PhoneAssistantSession.End
import net.prototux.aare.host.PhoneAssistantSession.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneAssistantSessionTest {
    private val s = PhoneAssistantSession().apply { start(0) }

    @Test
    fun listensThinksSpeaksThenEndsAfterTheQuietWindow() {
        assertEquals(State.OPENING, s.state)
        assertEquals(State.LISTENING, s.onRecording(true, 1_000))
        assertEquals(State.WAITING, s.onRecording(false, 4_000))
        // Looking the answer up for longer than the quiet window doesn't end it: no answer yet.
        assertEquals(State.WAITING, s.onTick(4_000 + PhoneAssistantSession.QUIET_MS))
        assertEquals(State.SPEAKING, s.onSpeaking(true, 7_000))
        assertEquals(State.WAITING, s.onSpeaking(false, 10_000))
        assertEquals(10_000 + PhoneAssistantSession.QUIET_MS, s.nextTick())
        assertEquals(State.WAITING, s.onTick(11_000))
        assertEquals(State.ENDED, s.onTick(11_500))
        assertEquals(End.QUIET, s.end)
        assertEquals(-1, s.nextTick())
    }

    @Test
    fun aShortBreakInTheRecordingDoesNotEndIt() {
        // The recording moves to the car's microphone: stopped and started again a moment later.
        s.onRecording(true, 500)
        s.onRecording(false, 900)
        s.onTick(1_200)
        assertEquals(State.LISTENING, s.onRecording(true, 1_200))
        assertTrue(s.running)
    }

    @Test
    fun aFollowUpQuestionKeepsItGoing() {
        s.onRecording(true, 0)
        s.onRecording(false, 2_000)
        s.onSpeaking(true, 3_000)
        s.onSpeaking(false, 5_000)
        // It listens again for the follow-up within the quiet window, then waits for a new answer.
        assertEquals(State.LISTENING, s.onRecording(true, 5_800))
        s.onRecording(false, 8_000)
        assertEquals(State.WAITING, s.onTick(8_000 + PhoneAssistantSession.QUIET_MS))
        assertEquals(State.ENDED, s.onTick(8_000 + PhoneAssistantSession.ANSWER_WAIT_MS))
        assertEquals(End.QUIET, s.end)
    }

    @Test
    fun noAnswerEndsItAfterTheAnswerWait() {
        s.onRecording(true, 0)
        s.onRecording(false, 3_000)
        assertEquals(3_000 + PhoneAssistantSession.ANSWER_WAIT_MS, s.nextTick())
        assertEquals(State.ENDED, s.onTick(3_000 + PhoneAssistantSession.ANSWER_WAIT_MS))
    }

    @Test
    fun speakingAndListeningTogetherShowsSpeakingAndNeverEndsMeanwhile() {
        s.onRecording(true, 0)
        assertEquals(State.SPEAKING, s.onSpeaking(true, 1_000))
        assertEquals(State.SPEAKING, s.onTick(20_000))
        assertEquals(State.LISTENING, s.onSpeaking(false, 21_000))
    }

    @Test
    fun speechBeforeItListensDoesNotCount() {
        // A podcast fading out as the focus is taken: it must not end the session before the assistant opens.
        assertEquals(State.OPENING, s.onSpeaking(true, 0))
        assertEquals(State.OPENING, s.onSpeaking(false, 200))
        assertEquals(State.OPENING, s.onTick(200 + PhoneAssistantSession.QUIET_MS))
        assertEquals(PhoneAssistantSession.IDLE_MS, s.nextTick())
        // Once it listened, its voice counts.
        s.onRecording(true, 2_000)
        s.onRecording(false, 4_000)
        assertEquals(State.SPEAKING, s.onSpeaking(true, 5_000))
    }

    @Test
    fun nothingFromTheAssistantEndsItAfterTheIdleTimeout() {
        assertEquals(PhoneAssistantSession.IDLE_MS, s.nextTick())
        assertEquals(State.OPENING, s.onTick(PhoneAssistantSession.IDLE_MS - 1))
        assertEquals(State.ENDED, s.onTick(PhoneAssistantSession.IDLE_MS))
        assertEquals(End.IDLE, s.end)
    }

    @Test
    fun theOverallLimitEndsEvenAStuckRecording() {
        s.onRecording(true, 1_000)
        assertEquals(PhoneAssistantSession.MAX_MS, s.nextTick())
        assertEquals(State.LISTENING, s.onTick(PhoneAssistantSession.MAX_MS - 1))
        assertEquals(State.ENDED, s.onTick(PhoneAssistantSession.MAX_MS))
        assertEquals(End.MAX, s.end)
    }

    @Test
    fun stopAndDisconnectEndItAndLateCallbacksChangeNothing() {
        s.onRecording(true, 0)
        s.stop()
        assertEquals(End.STOPPED, s.end)
        assertEquals(State.ENDED, s.onRecording(true, 100))
        assertEquals(State.ENDED, s.onSpeaking(true, 100))
        s.disconnect()
        assertEquals(End.STOPPED, s.end)

        val other = PhoneAssistantSession().apply { start(0) }
        other.disconnect()
        assertEquals(End.DISCONNECTED, other.end)
    }

    @Test
    fun startingAgainResetsTheTimers() {
        s.onRecording(true, 0)
        s.onRecording(false, 1_000)
        s.start(5_000)
        assertNull(s.end)
        assertEquals(State.OPENING, s.state)
        assertEquals(5_000 + PhoneAssistantSession.IDLE_MS, s.nextTick())
        // Recording from before the restart doesn't carry over: a fresh session ends on its own terms.
        s.stop()
        s.start(10_000)
        assertTrue(s.running)
    }

    @Test
    fun notStartedIsEnded() {
        val fresh = PhoneAssistantSession()
        assertFalse(fresh.running)
        assertEquals(State.ENDED, fresh.onRecording(true, 0))
        assertEquals(-1, fresh.nextTick())
    }

    @Test
    fun assistantSpeechIsTheAssistantUsageOrSpeechThatIsNotNavigationOrACall() {
        assertTrue(PhoneAssistantSession.isAssistantSpeech(AudioAttributes.USAGE_ASSISTANT, AudioAttributes.CONTENT_TYPE_UNKNOWN))
        assertTrue(PhoneAssistantSession.isAssistantSpeech(AudioAttributes.USAGE_MEDIA, AudioAttributes.CONTENT_TYPE_SPEECH))
        assertFalse(PhoneAssistantSession.isAssistantSpeech(AudioAttributes.USAGE_MEDIA, AudioAttributes.CONTENT_TYPE_MUSIC))
        assertFalse(PhoneAssistantSession.isAssistantSpeech(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, AudioAttributes.CONTENT_TYPE_SPEECH))
        assertFalse(PhoneAssistantSession.isAssistantSpeech(AudioAttributes.USAGE_VOICE_COMMUNICATION, AudioAttributes.CONTENT_TYPE_SPEECH))
    }
}
