package net.prototux.aare.car

import net.prototux.aare.media.MediaHub

/**
 * Pauses the current playback when the car session ends while its audio was going to the car,
 * as players do when any audio output disappears; otherwise it would fall back to the phone speaker.
 * [mayPlayOn]: paused already, but maybe only until a call ends: it would start on the phone's
 * speaker then. Returns whether something played, and so fades out now.
 */
internal fun pauseIfFeedingCar(media: MediaHub, feedingCar: Boolean, mayPlayOn: Boolean = false): Boolean {
    // A press still waiting for its player, or made again, must not start it on the phone's speaker.
    media.forgetPress()
    val playing = media.playback.value?.playWanted == true
    if (!feedingCar || !(playing || mayPlayOn)) return false
    media.pause()
    return playing
}

/**
 * Whether the phone's music, paused while a mic was open, may play again. Not when the phone's
 * output fell back to its own speaker meanwhile: walking away from the car while voice typing,
 * or the car switching off, drops its Bluetooth before the Wi-Fi session ends, and playing then
 * would come out of the phone. A phone that played on its speaker all along (a car without
 * Bluetooth audio, where the sound reaches the car by capture) still plays again.
 */
internal fun mayResumeAfterMic(speakerAtPause: Boolean, speakerNow: Boolean): Boolean = speakerAtPause || !speakerNow

/** Whether the phone's music goes to its own speaker now (no Bluetooth, wired or USB output). */
internal fun mediaOnPhoneSpeaker(audioManager: android.media.AudioManager?): Boolean {
    audioManager ?: return false
    return runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val music = android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).build()
            // Empty while a route changes over: not known to be the speaker.
            val devices = audioManager.getAudioDevicesForAttributes(music)
            devices.isNotEmpty() && devices.all { it.type in SPEAKERS }
        } else {
            audioManager.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).none { it.type in EXTERNAL_OUTPUTS }
        }
    }.getOrDefault(false)
}

@Suppress("InlinedApi") // plain ints: older phones never report them
private val SPEAKERS = setOf(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE)

/** Outputs music can go to other than the phone's speaker (not SCO: calls only). */
@Suppress("InlinedApi") // plain ints: older phones never report them
private val EXTERNAL_OUTPUTS = setOf(
    android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
    android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER, android.media.AudioDeviceInfo.TYPE_HEARING_AID,
    android.media.AudioDeviceInfo.TYPE_USB_ACCESSORY,
    android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    android.media.AudioDeviceInfo.TYPE_USB_DEVICE, android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
    android.media.AudioDeviceInfo.TYPE_LINE_ANALOG, android.media.AudioDeviceInfo.TYPE_LINE_DIGITAL,
    android.media.AudioDeviceInfo.TYPE_HDMI, android.media.AudioDeviceInfo.TYPE_AUX_LINE,
)
