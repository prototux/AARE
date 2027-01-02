package net.prototux.aare.settings

import android.content.SharedPreferences
import androidx.core.content.edit

/** How the car screen looks: its theme, colours and sizes. */
class LookPrefs internal constructor(private val prefs: SharedPreferences) {
    /**
     * The car screen's theme, an id from `CarThemes`. Before themes, the only choice was the style
     * ("car_style"): CarPlay's keeps its look, everyone else gets AARE's.
     */
    var carThemeId: String
        get() = prefs.getString("style_theme", null) ?: if (legacyCarPlay) "carplay" else "aare"
        set(v) = prefs.edit { putString("style_theme", v) }

    /** The car screen's layout, an id from `CarLayout`: [carThemeId]'s rule for the old setting. */
    var carLayoutId: String
        get() = prefs.getString("style_layout", null) ?: if (legacyCarPlay) "dock" else "taskbar"
        set(v) = prefs.edit { putString("style_layout", v) }
    private val legacyCarPlay: Boolean get() = prefs.getString("car_style", null) == "carplay"

    /**
     * The accent colour, an id from `CarAccents`: the theme's own ("theme"), the phone's ("phone",
     * Android 12 and later) or a colour. On a single-colour theme it colours everything.
     */
    var carAccent: String by prefs.text("style_accent", "theme")

    /** Car screen colors: follow the car's day/night signal ([THEME_AUTO]), or always [THEME_DARK] / [THEME_LIGHT]. */
    var carTheme: String by prefs.text("car_theme", THEME_AUTO)

    /**
     * Where [THEME_AUTO] takes night mode from: the car's own day/night signal ([NIGHT_SOURCE_CAR],
     * the default), the phone's ambient light sensor ([NIGHT_SOURCE_LIGHT_SENSOR], with
     * hysteresis — see `LightNightDecider`) or the sun where the car is ([NIGHT_SOURCE_SUNSET], see
     * `SunNight`). Has no effect with [THEME_DARK] or [THEME_LIGHT]. One car can have its own
     * (`KnownHeadUnits.nightSource`).
     */
    var nightSource: String by prefs.text("night_source", NIGHT_SOURCE_CAR)

    /** Behind the dashboard: none, one of the built-in gradients, or [WALLPAPER_CUSTOM] (filesDir/wallpaper.jpg). */
    var wallpaper: String by prefs.text("wallpaper", "none")

    /** The car screen's text size, an id from `CarTextSize`: default, larger or largest. */
    var carTextSize: String by prefs.text("car_text_size", "default")

    /** The car screen's control (touch target) size, an id from `CarControlSize`. Independent of [carTextSize]. */
    var carControlSize: String by prefs.text("car_control_size", "default")

    /**
     * Two apps side by side on the car screen (the taskbar layout only, and only when the screen is
     * wide enough): off by default, like any screen real estate change the driver didn't ask for.
     */
    var splitScreen: Boolean by prefs.boolean("split_screen", false)

    /**
     * The clock, phone signal and battery in the car screen's bar: [CHROME_AUTO] leaves out those
     * the car shows itself, [CHROME_SHOW] / [CHROME_HIDE] always show or hide all three.
     */
    var carChrome: String by prefs.text("car_chrome", CHROME_AUTO)

    /** The weather next to the clock (from Open-Meteo, with an approximate position). */
    var showWeather: Boolean by prefs.boolean("show_weather", true)

    /**
     * Room (dp) kept free along the bottom of the dashboard's map card, in the visible area given
     * to the navigation app: lifts what the app draws there itself (HERE WeGo's speed, over its
     * logo). 0 gives the app the whole card.
     */
    var mapCardBottomInset: Int by prefs.int("map_card_bottom_inset", 0)

    companion object {
        const val THEME_AUTO = "auto"
        const val THEME_DARK = "dark"
        const val THEME_LIGHT = "light"
        const val CHROME_AUTO = "auto"
        const val CHROME_SHOW = "show"
        const val CHROME_HIDE = "hide"
        const val NIGHT_SOURCE_CAR = "car"
        const val NIGHT_SOURCE_LIGHT_SENSOR = "light_sensor"
        const val NIGHT_SOURCE_SUNSET = "sunset"
        val NIGHT_SOURCES = listOf(NIGHT_SOURCE_CAR, NIGHT_SOURCE_LIGHT_SENSOR, NIGHT_SOURCE_SUNSET)
        const val WALLPAPER_CUSTOM = "custom"
        /** The user's wallpaper photo, in the app's files. */
        const val WALLPAPER_FILE = "wallpaper.jpg"
    }
}
