package net.prototux.aare.aap.link

import aap_protobuf.service.mediaplayback.message.MediaPlaybackStatusOuterClass.MediaPlaybackStatus
import aap_protobuf.service.phonestatus.message.PhoneStatusInputOuterClass.PhoneStatusInput
import aap_protobuf.service.phonestatus.message.PhoneStatusOuterClass.PhoneStatus
import aap_protobuf.shared.InstrumentClusterInputOuterClass.InstrumentClusterInput
import net.prototux.aare.link.CallState
import net.prototux.aare.link.CarPhoneButton
import net.prototux.aare.link.PhoneCall
import net.prototux.aare.link.PhoneState
import net.prototux.aare.link.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AapStatusTest {
    @Test
    fun aTrackWithEverything() {
        val meta = Track("Title", "Artist", "Album", 180_900, byteArrayOf(7)).toMetadata()
        assertEquals(listOf("Title", "Artist", "Album", 180), listOf(meta.song, meta.artist, meta.album, meta.durationSeconds))
        assertEquals(listOf<Byte>(7), meta.albumArt.toByteArray().toList())
    }

    @Test
    fun whatIsNotKnownIsLeftUnset() {
        val meta = Track("Live", null, null, null, null).toMetadata()
        assertTrue(meta.hasSong())
        assertFalse(meta.hasArtist() || meta.hasAlbum() || meta.hasDurationSeconds() || meta.hasAlbumArt())
    }

    @Test
    fun thePositionIsInWholeSecondsAndNeverNegative() {
        val playing = playbackStatus(true, 61_900, "Player")
        assertEquals(listOf(MediaPlaybackStatus.State.PLAYING, 61, "Player"), listOf(playing.state, playing.playbackSeconds, playing.mediaSource))
        val paused = playbackStatus(false, -1_500, "Player")
        assertEquals(listOf(MediaPlaybackStatus.State.PAUSED, 0), listOf(paused.state, paused.playbackSeconds))
    }

    /** No bars are sent as 0: a car must not keep the last signal it got. */
    @Test
    fun noSignalIsSentAsSuch() {
        val status = PhoneState(0).toPhoneStatus()
        assertTrue(status.hasSignalStrength())
        assertEquals(0, status.callsCount)
    }

    @Test
    fun aCallWithWhatIsKnownOfIt() {
        val known = PhoneState(3, PhoneCall(CallState.TALKING, 12, "123", "Ann", "Work", byteArrayOf(1))).toPhoneStatus().getCalls(0)
        assertEquals(listOf(PhoneStatus.State.IN_CALL, 12, "123", "Ann", "Work"),
            listOf(known.phoneState, known.callDurationSeconds, known.callerNumber, known.callerId, known.callerNumberType))
        assertTrue(known.hasCallerThumbnail())
        val unknown = PhoneState(3, PhoneCall(CallState.RINGING, 0)).toPhoneStatus().getCalls(0)
        assertEquals(PhoneStatus.State.INCOMING, unknown.phoneState)
        assertTrue(unknown.hasCallDurationSeconds())
        assertFalse(unknown.hasCallerNumber() || unknown.hasCallerId() || unknown.hasCallerNumberType() || unknown.hasCallerThumbnail())
        assertEquals(PhoneStatus.State.MUTED, PhoneState(3, PhoneCall(CallState.MUTED, 1)).toPhoneStatus().getCalls(0).phoneState)
    }

    @Test
    fun theCarsPhoneButtons() {
        val pressed = InstrumentClusterInput.InstrumentClusterAction.entries.map {
            PhoneStatusInput.newBuilder().setInput(InstrumentClusterInput.newBuilder().setAction(it)).build().toCarPhoneButton().name
        }
        assertEquals(InstrumentClusterInput.InstrumentClusterAction.entries.map { it.name }, pressed)
        assertEquals(CarPhoneButton.UNKNOWN, PhoneStatusInput.getDefaultInstance().toCarPhoneButton())
    }
}
