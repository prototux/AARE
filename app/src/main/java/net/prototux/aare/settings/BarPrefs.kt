package net.prototux.aare.settings

import android.content.SharedPreferences
import androidx.core.content.edit

/** The car screen's bar: where it is and what is on it. */
class BarPrefs internal constructor(private val prefs: SharedPreferences) {
    /** Where the car screen's bar goes: next to the driver ([RAIL_AUTO]), [RAIL_LEFT], [RAIL_RIGHT] or [RAIL_BOTTOM]. */
    var railPosition: String
        get() = prefs.getString("rail_position", null)
            ?: if (prefs.contains("rail_right")) (if (prefs.getBoolean("rail_right", false)) RAIL_RIGHT else RAIL_LEFT) else RAIL_AUTO
        set(v) = prefs.edit {
            putString("rail_position", v)
            remove("rail_right")
            // The hidden bar's button follows the bar to its new side, rather than stay where it was dragged.
            remove("bar_button_x")
            remove("bar_button_y")
        }

    /**
     * Hide the car screen's bar behind a small button that brings it back for a few seconds. Off by
     * default: it changes how the screen looks and takes one more tap to reach home or the apps.
     */
    var hideBar: Boolean by prefs.boolean("hide_bar", false)

    /**
     * Where the user dragged the hidden bar's button, as fractions (0..1) of the room it can move in
     * across and down the screen; null: its place next to the bar (see barButtonDefaultX).
     */
    var barButtonPosition: Pair<Float, Float>?
        get() {
            val x = prefs.getFloat("bar_button_x", Float.NaN)
            val y = prefs.getFloat("bar_button_y", Float.NaN)
            return if (x.isFinite() && y.isFinite()) x.coerceIn(0f, 1f) to y.coerceIn(0f, 1f) else null
        }
        set(v) = prefs.edit {
            if (v == null) { remove("bar_button_x"); remove("bar_button_y") }
            else { putFloat("bar_button_x", v.first.coerceIn(0f, 1f)); putFloat("bar_button_y", v.second.coerceIn(0f, 1f)) }
        }

    /** Keep the car screen's bar dark even with day colors. */
    var darkBar: Boolean by prefs.boolean("dark_bar", false)

    /** A narrower rail, with smaller icons and tighter spacing. */
    var compactRail: Boolean by prefs.boolean("compact_rail", false)

    /** The space between the rail's apps in dp, or null for the standard one. */
    var railSpacing: Int?
        get() = if (prefs.contains("rail_spacing")) prefs.getInt("rail_spacing", 0) else null
        set(v) = prefs.edit { if (v == null) remove("rail_spacing") else putInt("rail_spacing", v) }

    /**
     * The rail's status widgets, in order: ids from `RailWidget` (ui.car). Default: today's rail
     * (the clock, the phone's battery, the weather); kept as raw ids here, not the enum, so this
     * file doesn't depend on the UI layer.
     */
    var railWidgets: List<String> by prefs.list("rail_widgets", ',', "clock", "battery", "weather")

    /** The buttons at the driver's end of the rail, the one in the corner first: ids from `RailEndButton` (ui.car). */
    var railButtons: List<String> by prefs.list("rail_buttons", ',', "mic", "apps")

    /** The rail's chosen apps, in order (keys as [AppsPrefs.appOrder]'s). Empty: the rail's built-in set. */
    var railApps: List<String> by prefs.list("rail_apps", '\n')

    companion object {
        const val RAIL_AUTO = "auto"
        const val RAIL_LEFT = "left"
        const val RAIL_RIGHT = "right"
        const val RAIL_BOTTOM = "bottom"
    }
}
