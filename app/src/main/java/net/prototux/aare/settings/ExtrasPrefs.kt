package net.prototux.aare.settings

import android.content.SharedPreferences

/** Smart home, and data from the car. */
class ExtrasPrefs internal constructor(private val prefs: SharedPreferences) {
    /**
     * Smart-home actions and tiles for the car screen (`home.HomeJson`'s versioned JSON), without
     * their secrets: the broker password and header values are in `home.HomeStore`'s own file.
     */
    var homeActions: String? by prefs.textOrNull(HOME_ACTIONS_KEY)

    /** Also show the car data (speed, sensors…) as an app on the car screen, for diagnostics. */
    var carDataApp: Boolean by prefs.boolean("car_data_app", false)

    /**
     * Read an OBD2 adapter (ELM327 over Bluetooth, paired in the phone's settings) while the car is
     * connected, for engine data the head unit doesn't send. Read only. Off by default.
     */
    var obdAdapter: Boolean by prefs.boolean("obd_adapter", false)

    /** The adapter the user picked (Bluetooth address); null: any paired device clearly named as one. */
    var obdAdapterAddress: String? by prefs.textOrNull("obd_adapter_address")

    /** Debug builds: a pretend adapter instead of a real one, to try the Car data page without a car. */
    var obdSimulated: Boolean by prefs.boolean("obd_simulated", false)

    companion object {
        const val HOME_ACTIONS_KEY = "home_actions"
    }
}
