package net.prototux.aare.settings

import android.content.SharedPreferences

/** Calls in the car, and the Bluetooth they need. */
class CallsPrefs internal constructor(private val prefs: SharedPreferences) {
    /**
     * Put calls on the phone's loudspeaker and microphone while connected to a car (CallSpeaker),
     * for setups whose hands-free microphone doesn't work. Off: calls go where Android routes them.
     */
    var callsOnPhoneSpeaker: Boolean by prefs.boolean("calls_on_phone_speaker", false)

    /**
     * Move a call to the car's Bluetooth hands-free link as soon as Android lists it, while
     * connected (CallToCar). Off by default: it changes where calls go on every car, so it stays
     * opt-in until reporters confirm it. It only asks for the route a car call normally takes
     * anyway, once (plus one retry), and never after the user moves the call elsewhere.
     * "Calls on the phone's speaker" wins over it. Off: calls go where Android routes them.
     */
    var callsToCar: Boolean by prefs.boolean("calls_to_car", false)

    /**
     * After a call on the phone, or an assistant listening over Bluetooth, ask the car for the media
     * focus again and play on what its focus loss paused: some cars keep it until asked. Off by default.
     */
    var resumeAfterCall: Boolean by prefs.boolean("resume_after_call", false)

    /** Turn the phone's Bluetooth on when a car that takes calls connects (PhoneBluetoothPower). Off by default. */
    var bluetoothOnInCar: Boolean by prefs.boolean("bluetooth_on_in_car", false)

    /** Turn Bluetooth off again after the drive, if AARE turned it on. */
    var bluetoothOffAfterCar: Boolean by prefs.boolean("bluetooth_off_after_car", false)

    /** AARE turned Bluetooth on and nobody turned it off since: kept here so a crash doesn't lose it. Not a user setting. */
    var bluetoothTurnedOn: Boolean by prefs.boolean("bluetooth_turned_on", false)

    /** Where the user dragged the in-call bar on the car screen (px offset from the top centre). */
    var callBarOffsetX: Float by prefs.float("call_bar_x", 0f)
    var callBarOffsetY: Float by prefs.float("call_bar_y", 0f)
}
