package net.prototux.aare.settings

import android.content.SharedPreferences
import androidx.core.content.edit
import net.prototux.aare.launch.StandaloneDrivingRule
import net.prototux.aare.launch.formatDrivingRules
import net.prototux.aare.launch.parseDrivingRules

/** The apps on the car screen: their list, and phone apps launched there. */
class AppsPrefs internal constructor(private val prefs: SharedPreferences) {
    /** How the car's app list shows the apps, an id of `AppListStyle`: a grid, or a list with the app in the middle the biggest. */
    var appListStyle: String by prefs.text("app_list_style", "grid")

    /** The look of the app list when it's a list: an `AppListLook` ("arc,glow,bar"). */
    var appListLook: String by prefs.text("app_list_look", "")

    /** The car launcher's order: app keys (package names, or the built-in apps' ids), first first. */
    var appOrder: List<String> by prefs.list("app_order", '\n')

    /** Apps hidden from the car launcher. */
    var hiddenApps: Set<String> by prefs.texts("hidden_apps")

    /** Last navigation and media apps used, restored on the next connection. */
    var lastNavApp: String? by prefs.textOrNull("last_nav")
    var lastMediaApp: String? by prefs.textOrNull("last_media")

    /** Offer "Phone screen" in the car: the phone's own screen, for apps AARE can't host (Google Maps, Waze). */
    var phoneScreen: Boolean by prefs.boolean("phone_screen", false)

    /**
     * Launch ordinary phone apps on the car screen (NewPipe, emulators, a browser…): an opt-in
     * convenience that needs root or Shizuku. These apps are not Android Auto apps; AARE mirrors
     * their normal phone UI and injects the car's touches, so by default they are paused while
     * driving (see [standaloneDrivingRules]).
     */
    var standaloneApps: Boolean by prefs.boolean("standalone_apps", false)

    /** The packages the user allows onto the car screen (see [standaloneApps]). */
    var standaloneAppPackages: Set<String> by prefs.texts("standalone_app_pkgs")

    /**
     * What each launched app may do while driving, by package: parked only (also for a package with
     * no rule), audio only, or, for navigation apps only, navigation.
     */
    var standaloneDrivingRules: Map<String, StandaloneDrivingRule>
        get() = parseDrivingRules(prefs.getStringSet("standalone_driving_rules", emptySet()).orEmpty())
        set(v) = prefs.edit { putStringSet("standalone_driving_rules", formatDrivingRules(v)) }

    /** Keep standalone apps active when Android links their display to the phone display. */
    var standaloneKeepScreenAwake: Boolean by prefs.boolean("standalone_keep_screen_awake", false)

    /** Show a web browser (a WebView) on the car screen. Off by default; paused while driving. */
    var browser: Boolean by prefs.boolean("browser", false)

    /** The page the car browser opens. */
    var browserUrl: String by prefs.text("browser_url", BROWSER_DEFAULT_URL)

    companion object {
        const val BROWSER_DEFAULT_URL = "https://duckduckgo.com/"
    }
}
