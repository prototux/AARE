package net.prototux.aare.aap.link

import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.control.message.AudioFocusNotificationOuterClass.AudioFocusNotification
import aap_protobuf.service.control.message.AudioFocusRequestTypeOuterClass.AudioFocusRequestType
import aap_protobuf.service.control.message.AudioFocusStateTypeOuterClass.AudioFocusStateType
import aap_protobuf.service.media.shared.message.AudioConfigurationOuterClass.AudioConfiguration
import aap_protobuf.service.media.shared.message.MediaCodecTypeOuterClass.MediaCodecType
import aap_protobuf.service.media.sink.message.AudioStreamTypeOuterClass.AudioStreamType
import net.prototux.aare.aap.AapSession
import net.prototux.aare.aap.Priority
import net.prototux.aare.link.CarFocus
import net.prototux.aare.link.CarSoundFocus
import net.prototux.aare.link.FocusRequest
import net.prototux.aare.link.FocusState
import net.prototux.aare.link.SoundFormat
import net.prototux.aare.link.SoundStream

class AapSoundFocus(private val session: AapSession) : CarSoundFocus {
    /** The send queue is ordered by priority: at the sound's own, a request stays behind it. */
    override fun request(request: FocusRequest, afterSound: Boolean) =
        session.requestAudioFocus(request.toFocusRequestType(), if (afterSound) Priority.AUDIO else Priority.CONTROL)
}

internal fun FocusRequest.toFocusRequestType(): AudioFocusRequestType = when (this) {
    FocusRequest.MUSIC -> AudioFocusRequestType.AUDIO_FOCUS_GAIN
    FocusRequest.PROMPT -> AudioFocusRequestType.AUDIO_FOCUS_GAIN_TRANSIENT_MAY_DUCK
    FocusRequest.RELEASE -> AudioFocusRequestType.AUDIO_FOCUS_RELEASE
}

fun AudioFocusNotification.toCarFocus() = CarFocus(focusState.toFocusState(), unsolicited)

internal fun AudioFocusStateType.toFocusState(): FocusState = when (this) {
    AudioFocusStateType.AUDIO_FOCUS_STATE_INVALID -> FocusState.INVALID
    AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN -> FocusState.GAIN
    AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN_TRANSIENT -> FocusState.GAIN_TRANSIENT
    AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS -> FocusState.LOSS
    AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS_TRANSIENT_CAN_DUCK -> FocusState.LOSS_TRANSIENT_CAN_DUCK
    AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS_TRANSIENT -> FocusState.LOSS_TRANSIENT
    AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN_MEDIA_ONLY -> FocusState.GAIN_MEDIA_ONLY
    AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN_TRANSIENT_GUIDANCE_ONLY -> FocusState.GAIN_TRANSIENT_GUIDANCE_ONLY
}

internal fun AudioStreamType.toSoundStream(): SoundStream = when (this) {
    AudioStreamType.AUDIO_STREAM_MEDIA -> SoundStream.MEDIA
    AudioStreamType.AUDIO_STREAM_GUIDANCE -> SoundStream.GUIDANCE
    AudioStreamType.AUDIO_STREAM_SYSTEM_AUDIO -> SoundStream.SYSTEM_AUDIO
    AudioStreamType.AUDIO_STREAM_TELEPHONY -> SoundStream.TELEPHONY
}

internal fun AudioConfiguration.toSoundFormat() = SoundFormat(samplingRate, numberOfChannels)

/**
 * Which audio sinks to open. AARE only encodes PCM, and a few head units list an AAC sink for a
 * stream next to a PCM one (sometimes before it): fed PCM, that AAC sink stays silent, so it is
 * left closed and the PCM sink plays the stream.
 *
 * Only then, though. A head unit whose only sink for a stream asks for AAC still gets PCM on it,
 * as before 1.5.0: on #82's (built on Google's receiver library) the music plays that way, and
 * leaving its AAC sink closed left the car with no music at all.
 */
object AudioSinks {
    /** Whether [sink] stays closed: it asks for another codec, and [all] has a PCM sink of its stream. */
    fun skip(sink: Service, all: List<Service>): Boolean {
        val s = sink.mediaSinkService
        if (s.availableType == MediaCodecType.MEDIA_CODEC_AUDIO_PCM) return false
        return all.any { other ->
            other !== sink && other.hasMediaSinkService() && other.mediaSinkService.videoConfigsCount == 0 &&
                other.mediaSinkService.audioType == s.audioType &&
                other.mediaSinkService.availableType == MediaCodecType.MEDIA_CODEC_AUDIO_PCM
        }
    }
}
