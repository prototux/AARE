package net.prototux.aare.aap.link

import aap_protobuf.service.control.message.NavFocusTypeOuterClass.NavFocusType
import aap_protobuf.service.mediaplayback.message.MediaPlaybackMetadataOuterClass.MediaPlaybackMetadata
import aap_protobuf.service.mediaplayback.message.MediaPlaybackStatusOuterClass.MediaPlaybackStatus
import aap_protobuf.service.phonestatus.message.PhoneStatusInputOuterClass.PhoneStatusInput
import aap_protobuf.service.phonestatus.message.PhoneStatusOuterClass.PhoneStatus
import aap_protobuf.shared.InstrumentClusterInputOuterClass.InstrumentClusterInput.InstrumentClusterAction
import com.google.protobuf.ByteString
import net.prototux.aare.aap.AapSession
import net.prototux.aare.aap.channels.MediaPlaybackChannel
import net.prototux.aare.aap.channels.PhoneStatusChannel
import net.prototux.aare.aap.channels.sendBatteryStatus
import net.prototux.aare.link.CallState
import net.prototux.aare.link.CarMediaDisplay
import net.prototux.aare.link.CarNotices
import net.prototux.aare.link.CarPhoneButton
import net.prototux.aare.link.CarPhoneDisplay
import net.prototux.aare.link.PhoneState
import net.prototux.aare.link.Track

class AapMediaDisplay(private val channel: MediaPlaybackChannel) : CarMediaDisplay {
    override fun track(track: Track) = channel.metadata(track.toMetadata())
    override fun playback(playing: Boolean, positionMillis: Long, app: String) = channel.status(playbackStatus(playing, positionMillis, app))
}

class AapPhoneDisplay(private val channel: PhoneStatusChannel) : CarPhoneDisplay {
    override fun show(state: PhoneState) = channel.status(state.toPhoneStatus())
}

class AapNotices(private val session: AapSession) : CarNotices {
    override fun guiding(byPhone: Boolean) =
        session.requestNavFocus(if (byPhone) NavFocusType.NAV_FOCUS_PROJECTED else NavFocusType.NAV_FOCUS_NATIVE)
    override fun battery(percent: Int, critical: Boolean, secondsLeft: Int?) = session.sendBatteryStatus(percent, critical, secondsLeft)
    override fun listening(on: Boolean) = session.voiceSession(on)
}

/**
 * Every field is `optional`: a head unit falls back to its own placeholder ("Live", a station name, a
 * scrubber with no end) for one left unset, but shows a blank one for a field sent as "" or 0.
 */
internal fun Track.toMetadata(): MediaPlaybackMetadata = MediaPlaybackMetadata.newBuilder().also { m ->
    title?.let { m.setSong(it) }
    artist?.let { m.setArtist(it) }
    album?.let { m.setAlbum(it) }
    durationMillis?.let { m.setDurationSeconds((it / 1000).toInt()) }
    cover?.let { m.setAlbumArt(ByteString.copyFrom(it)) }
}.build()

internal fun playbackStatus(playing: Boolean, positionMillis: Long, app: String): MediaPlaybackStatus = MediaPlaybackStatus.newBuilder()
    .setState(if (playing) MediaPlaybackStatus.State.PLAYING else MediaPlaybackStatus.State.PAUSED)
    .setMediaSource(app)
    .setPlaybackSeconds((positionMillis / 1000).toInt().coerceAtLeast(0))
    .build()

internal fun PhoneState.toPhoneStatus(): PhoneStatus = PhoneStatus.newBuilder().setSignalStrength(signalBars).also { status ->
    call?.let { c ->
        val call = PhoneStatus.Call.newBuilder()
            .setPhoneState(when (c.state) {
                CallState.RINGING -> PhoneStatus.State.INCOMING
                CallState.TALKING -> PhoneStatus.State.IN_CALL
                CallState.MUTED -> PhoneStatus.State.MUTED
            })
            .setCallDurationSeconds(c.seconds)
        c.number?.let { call.setCallerNumber(it) }
        c.name?.let { call.setCallerId(it) }
        c.numberType?.let { call.setCallerNumberType(it) }
        c.photo?.let { call.setCallerThumbnail(ByteString.copyFrom(it)) }
        status.addCalls(call)
    }
}.build()

fun PhoneStatusInput.toCarPhoneButton(): CarPhoneButton = when (input.action) {
    InstrumentClusterAction.UP -> CarPhoneButton.UP
    InstrumentClusterAction.DOWN -> CarPhoneButton.DOWN
    InstrumentClusterAction.LEFT -> CarPhoneButton.LEFT
    InstrumentClusterAction.RIGHT -> CarPhoneButton.RIGHT
    InstrumentClusterAction.ENTER -> CarPhoneButton.ENTER
    InstrumentClusterAction.BACK -> CarPhoneButton.BACK
    InstrumentClusterAction.CALL -> CarPhoneButton.CALL
    else -> CarPhoneButton.UNKNOWN
}
