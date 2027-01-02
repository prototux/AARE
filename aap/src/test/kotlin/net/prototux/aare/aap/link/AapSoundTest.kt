package net.prototux.aare.aap.link

import aap_protobuf.service.control.message.AudioFocusNotificationOuterClass.AudioFocusNotification
import aap_protobuf.service.control.message.AudioFocusRequestTypeOuterClass.AudioFocusRequestType
import aap_protobuf.service.control.message.AudioFocusStateTypeOuterClass.AudioFocusStateType
import aap_protobuf.service.media.sink.message.AudioStreamTypeOuterClass.AudioStreamType
import net.prototux.aare.link.CarFocus
import net.prototux.aare.link.FocusRequest
import net.prototux.aare.link.FocusState
import net.prototux.aare.link.SoundStream
import org.junit.Assert.assertEquals
import org.junit.Test

class AapSoundTest {
    /** The names are what the connection log shows, so they stay the ones head unit reports have always had. */
    @Test
    fun theCarsWordsKeepTheirNames() {
        assertEquals(AudioFocusStateType.entries.map { it.name.removePrefix("AUDIO_FOCUS_STATE_") }, AudioFocusStateType.entries.map { it.toFocusState().name })
        assertEquals(FocusState.entries.size, AudioFocusStateType.entries.size)
        assertEquals(AudioStreamType.entries.map { it.name.removePrefix("AUDIO_STREAM_") }, AudioStreamType.entries.map { it.toSoundStream().name })
        assertEquals(SoundStream.entries.size, AudioStreamType.entries.size)
    }

    @Test
    fun aCarThatLeavesOutUnsolicitedAnswers() {
        val word = AudioFocusNotification.newBuilder().setFocusState(AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS)
        assertEquals(CarFocus(FocusState.LOSS, unsolicited = false), word.build().toCarFocus())
        assertEquals(CarFocus(FocusState.LOSS, unsolicited = true), word.setUnsolicited(true).build().toCarFocus())
    }

    @Test
    fun requests() {
        assertEquals(listOf(AudioFocusRequestType.AUDIO_FOCUS_GAIN, AudioFocusRequestType.AUDIO_FOCUS_GAIN_TRANSIENT_MAY_DUCK, AudioFocusRequestType.AUDIO_FOCUS_RELEASE),
            listOf(FocusRequest.MUSIC, FocusRequest.PROMPT, FocusRequest.RELEASE).map { it.toFocusRequestType() })
    }
}
