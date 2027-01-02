package net.prototux.aare.audio

import android.media.AudioDeviceInfo

/**
 * Where the phone's sound plays during a drive: one choice for every car (Settings.sound.soundOutput), and
 * one per car that replaces it (KnownHeadUnits.soundOutput). With anything but [CAR], AARE opens no
 * sound channel, captures and mutes nothing, and leaves the music alone when the car takes its sound
 * back: the phone plays as it does without AARE.
 */
enum class SoundOutput(val id: String, private val types: List<Int>) {
    /** Over AARE's connection, as the phone's sound settings say. */
    CAR("car", emptyList()),
    /** The phone's normal output, for a car or speaker that gets the sound over Bluetooth. */
    BLUETOOTH("bluetooth", BLUETOOTH_TYPES),
    SPEAKER("speaker", listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)),
    /** The headphone jack, or what stands in for it on the USB port. */
    JACK("jack", WIRED_TYPES);

    val throughCar: Boolean get() = this == CAR

    /**
     * The kinds of output to keep the sound on while [present] are connected, best first, or null to
     * leave it to Android. Android prefers what was connected last, so Bluetooth and the jack need
     * it only next to each other; the speaker always, or Bluetooth connecting would take the sound.
     */
    fun hold(present: Set<Int>): List<Int>? {
        val mine = types.filter { it in present }
        val rivals = (BLUETOOTH_TYPES + WIRED_TYPES - types.toSet()).any { it in present }
        return mine.takeIf { it.isNotEmpty() && (this == SPEAKER || rivals) }
    }

    companion object {
        fun byId(id: String?): SoundOutput? = entries.firstOrNull { it.id == id }
    }
}

// Constants of newer Android versions are only compared with what the phone reports.
private val BLUETOOTH_TYPES = listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER)
private val WIRED_TYPES = listOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG,
    AudioDeviceInfo.TYPE_USB_HEADSET)
