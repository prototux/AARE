package net.prototux.aare.settings

import android.content.SharedPreferences

/** The voice assistant in the car. */
class AssistantPrefs internal constructor(private val prefs: SharedPreferences) {
    /**
     * Package of the assistant the steering-wheel voice button opens (a car app such as Lapin, or a
     * phone assistant); null = follow the phone's default digital assistant.
     */
    var assistantPackage: String? by prefs.textOrNull("assistant_pkg")

    /**
     * How the driver stops the assistant ([ASSISTANT_STOP_VOICE_BUTTON], the default: the voice button
     * turns into a stop button while the assistant is on; [ASSISTANT_STOP_RED_RESTART]: a big red stop
     * on the assistant bar, the voice button asks again; [ASSISTANT_STOP_RED_STOP]: the red stop, and
     * the voice button stops too). The steering wheel's voice key does what the voice button does.
     */
    var assistantStopStyle: String by prefs.text("assistant_stop", ASSISTANT_STOP_VOICE_BUTTON)

    /**
     * For an assistant without a car app: show its voice UI on the car screen (through the same
     * launcher as standalone apps) instead of opening it on the phone, while parked or in passenger
     * mode. Off by default (today's behaviour); needs root or Shizuku, checked separately
     * ([net.prototux.aare.privileged.PrivilegedState.appLauncher]).
     */
    var assistantOnCarScreen: Boolean by prefs.boolean("assistant_on_car_screen", false)

    /**
     * Act on `aare://` links from the chosen assistant (AssistantLinkActivity). Off by default: the
     * driver chooses to let the assistant's replies drive the car screen.
     */
    var assistantLinks: Boolean by prefs.boolean("assistant_links", false)

    companion object {
        const val ASSISTANT_STOP_VOICE_BUTTON = "voice_button"
        const val ASSISTANT_STOP_RED_RESTART = "red_restart"
        const val ASSISTANT_STOP_RED_STOP = "red_stop"
    }
}
