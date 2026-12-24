package net.prototux.aare.car

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.session.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Test

class AfterDriveTest {
    private val sound = AfterDrive.Sound(
        outputs = listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER), volume = 6, maxVolume = 25, muted = false, bluetooth = false,
        mode = AudioManager.MODE_NORMAL, active = false, apps = listOf("org.example" to PlaybackState.STATE_PAUSED),
    )

    @Test
    fun aPhoneOnItsOwn() = assertEquals(
        "sound goes to the phone's speaker; volume 6/25; no Bluetooth audio; nothing sounds; org.example paused", sound.line())

    /** The phone stays silent as the car's Bluetooth still has its sound. */
    @Test
    fun soundThatStillGoesToTheCar() = assertEquals(
        "sound goes to Bluetooth; volume 0/25 MUTED; Bluetooth audio connected; in an app's call; sound is playing; org.example plays, org.other loads",
        sound.copy(outputs = listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP), volume = 0, muted = true, bluetooth = true, mode = AudioManager.MODE_IN_COMMUNICATION,
            active = true, apps = listOf("org.example" to PlaybackState.STATE_PLAYING, "org.other" to PlaybackState.STATE_BUFFERING)).line())

    @Test
    fun nothingToTell() = assertEquals(
        "sound goes to nowhere known; volume 6/25; no Bluetooth audio; nothing sounds; no app has media",
        sound.copy(outputs = emptyList(), apps = emptyList()).line())
}
