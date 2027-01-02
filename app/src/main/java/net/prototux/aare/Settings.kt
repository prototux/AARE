package net.prototux.aare

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlin.concurrent.thread
import net.prototux.aare.settings.AppPrefs
import net.prototux.aare.settings.AppsPrefs
import net.prototux.aare.settings.AssistantPrefs
import net.prototux.aare.settings.BarPrefs
import net.prototux.aare.settings.CallsPrefs
import net.prototux.aare.settings.CarsPrefs
import net.prototux.aare.settings.ControlsPrefs
import net.prototux.aare.settings.DashboardPrefs
import net.prototux.aare.settings.DrivingPrefs
import net.prototux.aare.settings.ExtrasPrefs
import net.prototux.aare.settings.LinkPrefs
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.settings.MessagesPrefs
import net.prototux.aare.settings.ServerPrefs
import net.prototux.aare.settings.SoundPrefs
import net.prototux.aare.settings.VideoPrefs
import net.prototux.aare.settings.VideosPrefs
import net.prototux.aare.settings.VisualizerPrefs
import net.prototux.aare.ui.car.CardImages
import net.prototux.aare.ui.car.DashLayoutStore

/**
 * User settings, in one SharedPreferences file. Each topic has its class: a new setting goes in the
 * one it belongs to, and its key in one of [SettingsBackup]'s lists.
 */
class Settings(context: Context) {
    /** Not the Activity [Settings] may be made with, so an instance kept around does not leak it. */
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** The developer's head unit server, which accepts cars and car simulators over adb or the network. */
    val server by lazy { ServerPrefs(prefs) }
    /** How AARE meets a car: the protocol, the wireless connection, and who it says it is. */
    val link by lazy { LinkPrefs(prefs) }
    /** The picture sent to the car, and recordings of it. */
    val video by lazy { VideoPrefs(prefs) }
    /** The phone's sound in the car, and what pauses it. */
    val sound by lazy { SoundPrefs(prefs) }
    /** Calls in the car, and the Bluetooth they need. */
    val calls by lazy { CallsPrefs(prefs) }
    /** How the car screen looks: its theme, colours and sizes. */
    val look by lazy { LookPrefs(prefs) }
    /** The car screen's bar: where it is and what is on it. */
    val bar by lazy { BarPrefs(prefs) }
    /** The car screen's dashboard: its cards and layouts. */
    val dashboard by lazy { DashboardPrefs(prefs) }
    /** The apps on the car screen: their list, and phone apps launched there. */
    val apps by lazy { AppsPrefs(prefs) }
    /** The voice assistant in the car. */
    val assistant by lazy { AssistantPrefs(prefs) }
    /** The bars that move with the sound. */
    val visualizer by lazy { VisualizerPrefs(prefs) }
    /** The Videos app, and the Jellyfin server it can play from. */
    val videos by lazy { VideosPrefs(prefs) }
    /** Messages in the car, and answering them. */
    val messages by lazy { MessagesPrefs(prefs, appContext) }
    /** What changes while driving, and the location. */
    val driving by lazy { DrivingPrefs(prefs) }
    /** The cars AARE has met. */
    val cars by lazy { CarsPrefs(prefs) }
    /** The car's buttons, and a Bluetooth knob of the user's own. */
    val controls by lazy { ControlsPrefs(prefs) }
    /** Smart home, and data from the car. */
    val extras by lazy { ExtrasPrefs(prefs) }
    /** AARE itself: updates, certificates, permissions and logs. */
    val app by lazy { AppPrefs(prefs) }

    /**
     * Settles, once, the defaults that differ between a new install and an update (AareApp). Full
     * volume to the car is on for a new install only: an update that suddenly played much louder at
     * the next drive would be a hazard, so an existing install keeps what it had. The expert settings
     * are hidden on a new one only: nobody should miss a setting after an update.
     */
    fun settleDefaults() {
        settleNewInstall()
        cars.settleReconnects()
    }

    private fun settleNewInstall() {
        if (prefs.contains("defaults_settled")) return
        val fresh = prefs.all.isEmpty()
        prefs.edit {
            if (!prefs.contains("car_audio_full_volume")) putBoolean("car_audio_full_volume", fresh)
            if (fresh) putBoolean("expert_settings", false)
            putBoolean("defaults_settled", true)
        }
    }

    /** Also forgets who its head unit said it was (KnownHeadUnits) and its dashboard layouts. */
    fun forgetCar(name: String) {
        val layouts = DashLayoutStore.fromJson(dashboard.dashboardLayouts)
        val kept = layouts.forgetCar(name)
        prefs.edit {
            putStringSet("known_cars", (cars.knownCars - name).map { (n, t) -> "$n\t$t" }.toSet())
            // Layouts from a newer AARE read as none here: left alone (kept is the same store then).
            if (kept !== layouts) putString("dashboard_layouts", kept.toJson())
        }
        // The pictures only its layouts used go too (kept is a store this AARE reads whole).
        if (kept !== layouts) thread { CardImages.prune(appContext, kept.imageIds()) }
        cars.forgetReconnect(name)
        look.carThemes -= name.trim()
        KnownHeadUnits(appContext).forgetCar(name)
    }

    fun registerListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(l)
    fun unregisterListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(l)

    /** Every entry backing a setting, for [SettingsBackup.export] to filter and turn into JSON. */
    val all: Map<String, Any?> get() = prefs.all

    /**
     * Writes [values] (SettingsBackup.Imported.values: allowed keys with the types their getters
     * read, already checked) over the current settings. Existing keys not
     * in [values] are left alone: an older export (fewer settings than this version knows about)
     * only replaces what it has, it doesn't reset the rest to their defaults.
     */
    fun restore(values: Map<String, Any>) {
        prefs.edit {
            // SettingsBackup.import already leaves these out; a second check where they'd be written.
            for ((key, value) in values) if (key !in SettingsBackup.BLOCKED) when (value) {
                is String -> putString(key, value)
                is Boolean -> putBoolean(key, value)
                is Int -> putInt(key, value)
                is Long -> putLong(key, value)
                is Float -> putFloat(key, value)
                is Set<*> -> value.filterIsInstance<String>().toSet().let { new ->
                    putStringSet(key, if (key in CarsPrefs.BY_CAR) CarsPrefs.merged(prefs.getStringSet(key, null).orEmpty(), new) else new)
                }
            }
        }
        dashboard.settleOwnDashboards()
    }
}
