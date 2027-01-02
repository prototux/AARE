package net.prototux.aare.settings

import android.content.SharedPreferences
import androidx.core.content.edit

/** The bars that move with the sound. */
class VisualizerPrefs internal constructor(private val prefs: SharedPreferences) {
    /**
     * What the now-playing screen shows besides the art: [VISUAL_OFF] or [VISUAL_SPECTRUM] (the
     * spectrum of the sound going to the car). Read only through here, so more visuals can join.
     */
    var nowPlayingVisual: String by prefs.text("now_playing_visual", VISUAL_OFF)

    /** A corner button opens the visualizer on the whole car screen, with or without now playing's; while moving, only with [DrivingPrefs.ignoreDriving] (passenger mode). */
    var visualizerFullScreen: Boolean by prefs.boolean("visualizer_full_screen", false)

    /** The visualizer behind the dashboard's media card, apart from now playing's (unset: on when that is). */
    var visualizerOnCard: Boolean
        get() = prefs.getBoolean("visualizer_on_card", nowPlayingVisual != VISUAL_OFF)
        set(v) = prefs.edit { putBoolean("visualizer_on_card", v) }

    /** Any of the three visualizers on: now playing's, full screen or the dashboard card's. */
    val visualizerAnywhere: Boolean get() = nowPlayingVisual != VISUAL_OFF || visualizerFullScreen || visualizerOnCard

    /**
     * The visualizer's colors: [VISUAL_COLORS_SPECTRAL] (green, yellow, orange, red by height) or
     * [VISUAL_COLORS_SYSTEM] (the car theme's accent).
     */
    var visualizerColors: String by prefs.text("visualizer_colors", VISUAL_COLORS_SPECTRAL)

    /** [VISUAL_BARS_ROUNDED] or [VISUAL_BARS_SQUARE] corners (an older value reads as rounded). */
    var visualizerBars: String
        get() = if (prefs.getString("visualizer_bars", null) == VISUAL_BARS_SQUARE) VISUAL_BARS_SQUARE else VISUAL_BARS_ROUNDED
        set(v) = prefs.edit { putString("visualizer_bars", v) }

    /** How opaque the bars are, in percent ([VISUAL_OPACITY_MIN]..100). */
    var visualizerOpacityPct: Int by prefs.int("visualizer_opacity_pct", 100, VISUAL_OPACITY_MIN..100)

    /** A peak mark over each bar that holds a moment, then falls. */
    var visualizerPeaks: Boolean by prefs.boolean("visualizer_peaks", true)

    /** How fast the bars fall: [VISUAL_FALL_SLOW], [VISUAL_FALL_NORMAL] or [VISUAL_FALL_FAST]. */
    var visualizerFall: String by prefs.text("visualizer_fall", VISUAL_FALL_NORMAL)

    /** The album art, faded, behind now playing (as without a visualizer) and behind the full-screen visualizer. */
    var visualizerArtBackground: Boolean by prefs.boolean("visualizer_art_background", true)

    /** How late the visualizer shows the sound, in ms, to match what the car plays; below 0, a little early. */
    var visualizerDelayMs: Int by prefs.int("visualizer_delay_ms", 0, VISUAL_DELAY_MIN_MS..VISUAL_DELAY_MAX_MS)

    companion object {
        const val VISUAL_OFF = "off"
        const val VISUAL_SPECTRUM = "spectrum"
        const val VISUAL_COLORS_SPECTRAL = "spectral"
        const val VISUAL_COLORS_SYSTEM = "system"
        const val VISUAL_BARS_ROUNDED = "rounded"
        const val VISUAL_BARS_SQUARE = "square"
        const val VISUAL_OPACITY_MIN = 30
        const val VISUAL_FALL_SLOW = "slow"
        const val VISUAL_FALL_NORMAL = "normal"
        const val VISUAL_FALL_FAST = "fast"
        /** Early by at most this much: the playhead stays ~150 ms behind the newest capture, so it's there to show. */
        const val VISUAL_DELAY_MIN_MS = -50
        const val VISUAL_DELAY_MAX_MS = 200
        const val VISUAL_DELAY_STEP_MS = 10
    }
}
