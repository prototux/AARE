package net.prototux.aare.settings

import android.content.SharedPreferences
import androidx.core.content.edit
import net.prototux.aare.audio.CaptureMethod
import net.prototux.aare.audio.CaptureStatus
import net.prototux.aare.audio.SoundOutput

/** The phone's sound in the car, and what pauses it. */
class SoundPrefs internal constructor(private val prefs: SharedPreferences) {
    /** Where the phone's sound plays during a drive, unless the car has its own choice (KnownHeadUnits.soundOutput). */
    var soundOutput: SoundOutput
        get() = SoundOutput.byId(prefs.getString("sound_output", null)) ?: SoundOutput.CAR
        set(v) = prefs.edit { putString("sound_output", v.id) }

    /** Stream phone audio to the car (needs the screen-capture consent for audio). Only with [soundOutput] through the car. */
    var carAudio: Boolean by prefs.boolean(CAR_AUDIO_KEY, true)

    /** The car audio capture method the user forced (it never falls back), or null for automatic. */
    var forcedCaptureMethod: CaptureMethod?
        get() = prefs.getString(CAPTURE_METHOD_KEY, null)?.let { name -> CaptureMethod.entries.firstOrNull { it.name == name } }
        set(v) = prefs.edit { if (v == null) remove(CAPTURE_METHOD_KEY) else putString(CAPTURE_METHOD_KEY, v.name) }

    /** Car audio methods this phone refused at drives, and why (CaptureStatus): cleared when one works again. */
    var captureRefusals: Map<CaptureMethod, CaptureStatus.Refusal>
        get() = CaptureStatus.decode(prefs.getString("capture_refusals", null))
        set(v) = prefs.edit { if (v.isEmpty()) remove("capture_refusals") else putString("capture_refusals", CaptureStatus.encode(v)) }

    /**
     * Phone media volume at 0 while the car plays a screen-capture copy of its sound (see PhoneMute).
     * Off by default: most users capture with root or Shizuku, which don't leave the phone playing too.
     */
    var mutePhoneWhileCapturing: Boolean by prefs.boolean("mute_phone_capturing", false)

    /**
     * Let the user share "A single app" when giving the screen-capture consent for car audio, so
     * Android doesn't mute notifications as it does while the entire screen is shared. Off by default:
     * asks for the entire screen, which the phone screen in the car needs.
     */
    var keepNotificationsWhileCapturing: Boolean by prefs.boolean("keep_notifications_capturing", false)

    /**
     * Car audio at full volume: the loop back AARE records from gets full volume while it records,
     * as Android Auto sends, and the car sets the level. Off: the phone's media volume applies
     * (at its default, some 30 dB below full). Audio policy capture only. Off by default.
     */
    var carAudioFullVolume: Boolean by prefs.boolean("car_audio_full_volume", false)

    /**
     * A session recorded at full volume and hasn't closed cleanly since: the loop back may still be
     * at full volume (AARE or its helper killed while recording), so the next capture puts it back.
     */
    var carAudioFullVolumeLeft: Boolean by prefs.boolean("car_audio_full_volume_left", false)

    /**
     * Send navigation prompts spoken through AARE's voice engine to the car's guidance channel
     * (needs AARE chosen as the phone's voice engine). Independent of [carAudio].
     */
    var carVoice: Boolean by prefs.boolean("car_voice", true)

    /** The engine AARE's voice engine speaks with (package name), or null for the best installed. */
    var voiceEngine: String? by prefs.textOrNull("voice_engine")

    /**
     * The car's microphone for the phone's own apps while connected (audio/CarMicForApps): voice
     * typing, voice recorders and voice messages hear the car instead of the phone. Needs Shizuku
     * on Android 10+; calls keep their own microphone. Off: they record from the phone's mic.
     */
    var carMicForPhoneApps: Boolean
        // On unless the user turned it off: it only works where root or Shizuku does (owner's choice, 2.0).
        get() = prefs.getBoolean("car_mic_for_phone_apps", true)
        set(v) = prefs.edit { putBoolean("car_mic_for_phone_apps", v) }

    /** Start the last media app playing when the car connects. */
    var resumeMedia: Boolean by prefs.boolean("resume_media", false)

    /**
     * Pause what plays while a phone app records (a voice message, an assistant listening), and
     * play it on once the app is done. Off by default.
     */
    var pauseWhileRecording: Boolean by prefs.boolean("pause_while_recording", false)

    /**
     * Pause what plays while a car app has the car's mic (an assistant listening), and play it on
     * once the mic stays closed. Off by default.
     */
    var pauseForCarMic: Boolean by prefs.boolean("pause_for_car_mic", false)

    /**
     * Pause the music while an app without a media browser plays (an app reading aloud, an
     * assistant answering), and play it again 2 s after it stops. Off by default.
     */
    var pauseWhileAppTalks: Boolean by prefs.boolean("pause_while_app_talks", false)

    /**
     * A soft chime in the car when a car app (an assistant) starts and stops listening on the car's
     * mic (`ListenTones`). Off by default: it uses the car's voice channel, and asks for the sound.
     */
    var listenChime: Boolean by prefs.boolean("listen_chime", false)

    companion object {
        const val CAR_AUDIO_KEY = "car_audio"
        const val CAPTURE_METHOD_KEY = "capture_method"
    }
}
