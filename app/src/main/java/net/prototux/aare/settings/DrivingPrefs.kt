package net.prototux.aare.settings

import android.content.SharedPreferences

/** What changes while driving, and the location. */
class DrivingPrefs internal constructor(private val prefs: SharedPreferences) {
    /**
     * Passenger mode: ignore the car's "driving" signal, so a passenger can type a destination or
     * browse long lists while moving. The driver must not use the screen then.
     */
    var ignoreDriving: Boolean by prefs.boolean("ignore_driving", false)

    /** While connected, the car's GPS becomes the phone's location (needs AARE as mock location app). */
    var carGpsForPhone: Boolean by prefs.boolean("car_gps", true)

    /**
     * When a drive starts, Shizuku or root starts the location bridge (LocationBridgeService), so car
     * apps that only have the location while in use get the position although AARE started by
     * itself. On by default: it only acts where Shizuku or root is allowed.
     */
    var locationForCarApps: Boolean by prefs.boolean("location_for_car_apps", true)

    /** When a car connects, the phone's location goes on (with Shizuku or root). */
    var locationOnInCar: Boolean by prefs.boolean("location_on_in_car", false)

    /** When the car goes, the phone's location goes off (with Shizuku or root). */
    var locationOffAfterCar: Boolean by prefs.boolean("location_off_after_car", false)

    /** With [locationOffAfterCar]: off even when it was already on as the car connected. */
    var locationOffAlways: Boolean by prefs.boolean("location_off_always", false)
}
