package net.prototux.aare.settings

import android.content.SharedPreferences
import androidx.core.content.edit
import net.prototux.aare.car.CarKeyMapCodec

/** The car's buttons, and a Bluetooth knob of the user's own. */
class ControlsPrefs internal constructor(private val prefs: SharedPreferences) {
    /**
     * Keys AARE has seen from a car, code to a readable name (`KeyEvent.keyCodeToString`), for
     * the "Car buttons" chooser. Recorded as they arrive (`rememberCarKey`); never removed, so a
     * button pressed once on an earlier car still has a row (harmless if that car is gone).
     */
    var carKeysSeen: Map<Int, String>
        get() = CarKeyMapCodec.decode(prefs.getStringSet("car_keys_seen", emptySet()).orEmpty())
        set(v) = prefs.edit { putStringSet("car_keys_seen", CarKeyMapCodec.encode(v)) }

    fun rememberCarKey(code: Int, name: String) {
        val seen = carKeysSeen
        if (seen[code] == name) return
        carKeysSeen = seen + (code to name)
    }

    /**
     * User-chosen remaps: a car key code to a `CarKeyAction` id. A key with no entry here keeps
     * its normal behaviour (`SessionInput.onKey`).
     */
    var carKeyMap: Map<Int, String>
        get() = CarKeyMapCodec.decode(prefs.getStringSet("car_key_map", emptySet()).orEmpty())
        set(v) = prefs.edit { putStringSet("car_key_map", CarKeyMapCodec.encode(v)) }

    /** The same for holding the key (`KeyHolds`): no entry, and holding it does what it did before. */
    var carKeyHoldMap: Map<Int, String>
        get() = CarKeyMapCodec.decode(prefs.getStringSet("car_key_hold_map", emptySet()).orEmpty())
        set(v) = prefs.edit { putStringSet("car_key_hold_map", CarKeyMapCodec.encode(v)) }

    /** The Bluetooth LE knob the user paired (knob.BleKnob), by address; null: none. */
    var bleKnobAddress: String?
        get() = prefs.getString("ble_knob_address", null)
        set(v) = prefs.edit {
            if (v != bleKnobAddress) remove("ble_knob_tilts") // another knob: not known yet
            if (v == null) remove("ble_knob_address") else putString("ble_knob_address", v)
        }

    /** That knob has tilted (sent a D-pad direction) at some time: known from its first turn in the next sessions. */
    var bleKnobTilts: Boolean by prefs.boolean("ble_knob_tilts", false)

    /** That knob's name when it was paired, for the settings page. */
    var bleKnobName: String? by prefs.textOrNull("ble_knob_name")
}
