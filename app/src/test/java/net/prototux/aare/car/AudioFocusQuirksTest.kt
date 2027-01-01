package net.prototux.aare.car

import aap_protobuf.service.control.message.AudioFocusStateTypeOuterClass.AudioFocusStateType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the car's audio focus lets play. */
class AudioFocusQuirksTest {
    @Test fun gainTransientIsForNavigationVoiceOnly() {
        assertFalse(CarAudioFocus.mediaAllowed(AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN_TRANSIENT, gainTransientIsMedia = false))
        assertTrue(CarAudioFocus.guidanceAllowed(AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN_TRANSIENT))
    }

    @Test fun aGainTransientAnsweringTheMusicsRequestLetsItPlay() {
        // The music's own request, or the car on its own: music, as before.
        assertTrue(CarAudioFocus.gainTransientIsMedia(answersGuidance = false, quirk = false))
        // A navigation prompt's request: voice only, unless a rule says the head unit means music too.
        assertFalse(CarAudioFocus.gainTransientIsMedia(answersGuidance = true, quirk = false))
        assertTrue(CarAudioFocus.gainTransientIsMedia(answersGuidance = true, quirk = true))
    }

    @Test fun exceptForHeadUnitsWhoseGainTransientMeansMusicToo() =
        assertTrue(CarAudioFocus.mediaAllowed(AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN_TRANSIENT, gainTransientIsMedia = true))

    /** Music the car paused plays again on its own gain; on an answered request only after a pause for navigation voice. */
    @Test fun aPauseForNavigationVoiceEndsOnAnyGain() {
        assertTrue(MusicPauses.resumesAfterCarPause(unsolicited = true, pausedForGuidance = false))
        assertTrue(MusicPauses.resumesAfterCarPause(unsolicited = false, pausedForGuidance = true))
        assertFalse(MusicPauses.resumesAfterCarPause(unsolicited = false, pausedForGuidance = false))
    }

    /** Voice typing paused the music just before the car took the audio: it still waits for the car's gain. */
    @Test fun aLossDuringARecordingPauseStillWaitsForTheCar() {
        fun waits(transient: Boolean, playing: Boolean, pausedForRecording: Boolean) =
            MusicPauses.waitsForCarAfterLoss(transient, playing, pausedForRecording, alreadyWaiting = false)
        assertTrue(waits(transient = true, playing = false, pausedForRecording = true))
        assertTrue(waits(transient = true, playing = true, pausedForRecording = false))
        assertFalse(waits(transient = true, playing = false, pausedForRecording = false))
        assertFalse(waits(transient = false, playing = true, pausedForRecording = true))
    }

    /** A call during the car's own prompt: the music the first loss paused still waits for the car's gain. */
    @Test fun aSecondLossKeepsWaitingUntilTheCarTakesTheAudioForGood() {
        assertTrue(MusicPauses.waitsForCarAfterLoss(transient = true, playing = false, pausedForRecording = false, alreadyWaiting = true))
        assertFalse(MusicPauses.waitsForCarAfterLoss(transient = false, playing = false, pausedForRecording = false, alreadyWaiting = true))
    }

    /** A car gain arriving while a mic is open (or waiting to resume) hands resume to the mic-close path. */
    @Test fun gainWhileMicIsOpenDefersResumeUntilMicCloses() {
        assertTrue(MusicPauses.defersGainToMic(resume = true, micOpen = true, pausedForRecording = false))
        assertTrue(MusicPauses.defersGainToMic(resume = true, micOpen = false, pausedForRecording = true))
        assertFalse(MusicPauses.defersGainToMic(resume = true, micOpen = false, pausedForRecording = false))
        assertFalse(MusicPauses.defersGainToMic(resume = false, micOpen = true, pausedForRecording = true))
    }

    /** A call: Android paused the player before the car took the sound. Another pause, and it stays silent after the call. */
    @Test fun aPlayerPausedByACallIsNotPausedAgain() {
        assertFalse(MusicPauses.pausesOnCarLoss(transient = true, playing = false))
        assertTrue(MusicPauses.pausesOnCarLoss(transient = true, playing = true))
        // The driver chose the radio: the music doesn't come back after a call.
        assertTrue(MusicPauses.pausesOnCarLoss(transient = false, playing = false))
        assertTrue(MusicPauses.pausesOnCarLoss(transient = false, playing = true))
    }

    @Test fun theOtherStatesAreUnchanged() {
        for (s in listOf(AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN, AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN_MEDIA_ONLY,
            AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS_TRANSIENT_CAN_DUCK)) assertTrue(s.name, CarAudioFocus.mediaAllowed(s, false))
        for (s in listOf(AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN_TRANSIENT_GUIDANCE_ONLY, AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS,
            AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS_TRANSIENT)) assertFalse(s.name, CarAudioFocus.mediaAllowed(s, true))
        assertTrue(CarAudioFocus.guidanceAllowed(AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN_TRANSIENT_GUIDANCE_ONLY))
        assertTrue(CarAudioFocus.guidanceAllowed(AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS_TRANSIENT_CAN_DUCK))
        assertFalse(CarAudioFocus.guidanceAllowed(AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS))
    }
}
