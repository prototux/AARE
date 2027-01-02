package net.prototux.aare.audio

import android.media.AudioDeviceInfo.TYPE_BLE_HEADSET
import android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
import android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
import android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
import android.media.AudioDeviceInfo.TYPE_USB_HEADSET
import android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which output the phone is told to stay on, and when Android is left alone. */
class SoundOutputTest {
    private val phone = setOf(TYPE_BUILTIN_EARPIECE, TYPE_BUILTIN_SPEAKER)
    private val everything = phone + TYPE_BLUETOOTH_A2DP + TYPE_WIRED_HEADPHONES

    @Test fun throughTheCarNothingIsHeld() = assertNull(SoundOutput.CAR.hold(everything))

    @Test fun theSpeakerIsHeldBeforeAnythingElseConnects() {
        assertEquals(listOf(TYPE_BUILTIN_SPEAKER), SoundOutput.SPEAKER.hold(phone))
        assertEquals(listOf(TYPE_BUILTIN_SPEAKER), SoundOutput.SPEAKER.hold(everything))
    }

    @Test fun bluetoothAndTheJackAreHeldOnlyNextToEachOther() {
        assertNull(SoundOutput.BLUETOOTH.hold(phone + TYPE_BLUETOOTH_A2DP))
        assertNull(SoundOutput.JACK.hold(phone + TYPE_WIRED_HEADPHONES))
        assertEquals(listOf(TYPE_BLUETOOTH_A2DP), SoundOutput.BLUETOOTH.hold(everything))
        assertEquals(listOf(TYPE_WIRED_HEADPHONES), SoundOutput.JACK.hold(everything))
        assertEquals(listOf(TYPE_USB_HEADSET), SoundOutput.JACK.hold(phone + TYPE_USB_HEADSET + TYPE_BLE_HEADSET))
    }

    @Test fun anOutputThatIsNotConnectedIsNotHeld() {
        assertNull(SoundOutput.BLUETOOTH.hold(phone + TYPE_WIRED_HEADPHONES))
        assertNull(SoundOutput.JACK.hold(phone + TYPE_BLUETOOTH_A2DP))
    }

    @Test fun theStoredNamesStay() {
        assertEquals(listOf("car", "bluetooth", "speaker", "jack"), SoundOutput.entries.map { it.id })
        assertNull(SoundOutput.byId("same"))
        assertNull(SoundOutput.byId(null))
    }
}
