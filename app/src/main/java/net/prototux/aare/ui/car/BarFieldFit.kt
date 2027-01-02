package net.prototux.aare.ui.car

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.BarField

/** What a bar's field ([BarField]) has on it. */
internal enum class FieldShows { CALL, TURN, MUSIC }

/**
 * What the field shows: the call first; then, in a pill, the next turn while the map isn't on the
 * screen, else the music. A stereo's display keeps to the music, and has the turn without any.
 */
internal fun fieldShows(field: BarField, call: Boolean, guiding: Boolean, mapShown: Boolean, media: Boolean): FieldShows {
    val turn = guiding && !mapShown
    return when {
        call -> FieldShows.CALL
        turn && (field != BarField.DISPLAY || !media) -> FieldShows.TURN
        else -> FieldShows.MUSIC
    }
}

/**
 * Whether the navigation app's map, which shows the next turn itself, is on the screen: its own
 * screen, beside another app, or on the dashboard ([dashboardMap]: it has the map's card).
 */
internal fun mapOnScreen(screen: CarScreen, navId: String?, besideId: String?, dashboardMap: Boolean): Boolean = when (screen) {
    CarScreen.Dashboard -> dashboardMap
    CarScreen.Launcher -> false
    is CarScreen.App -> navId != null && (screen.appId == navId || besideId == navId)
}

/** What a bar along the bottom has besides what has to be there, the first to keep first. */
internal enum class RailExtra { WEATHER, HOME, RECENT }

/** The field's [width], and what else stays in the bar beside it. */
internal data class FieldFit(val width: Dp, val kept: List<RailExtra> = emptyList())

/**
 * Fits [field] into a bar [bar] long where everything else takes [rest]: about half of it for a pill,
 * a little more than a third for a display, less where there's less, and none (null) where its
 * buttons and a few words wouldn't fit. [extras] stay, in their order, as long as the field has the
 * width it wants.
 */
internal fun fieldFit(field: BarField, bar: Dp, rest: Dp, touch: Dp, extras: List<Pair<RailExtra, Dp>> = emptyList()): FieldFit? {
    if (field == BarField.NONE) return null
    val least = if (field == BarField.PILL) touch * 3 else touch * 2 + DISPLAY_TEXT
    val free = bar - rest
    if (free < least) return null
    val wanted = maxOf(bar * if (field == BarField.PILL) 0.5f else 0.375f, least)
    var left = free - wanted
    val kept = ArrayList<RailExtra>()
    for ((extra, width) in extras) {
        if (left < width) break
        left -= width
        kept += extra
    }
    return FieldFit(minOf(wanted, free), kept)
}

/** A pill has a place for the app's icon and for each button: without room for four, previous goes. */
internal fun fieldHasPrevious(width: Dp, touch: Dp): Boolean = width >= touch * 4

/** Whether a display has room for the levels of the music next to its two buttons and a title. */
internal fun fieldHasLevels(width: Dp, touch: Dp): Boolean = width >= touch * 2 + DISPLAY_TEXT + LEVELS_WIDTH + LEVELS_GAP * 2

/** The least a display's text is useful at. */
private val DISPLAY_TEXT = 150.dp
internal val LEVELS_WIDTH = 92.dp
internal val LEVELS_GAP = 10.dp

/**
 * About how long the status at the end of a bar along the bottom is: the clock, battery and bell in
 * their button, and the phone's [network] and the car's temperature next to it, at this [fontScale].
 * The weather is one of the [RailExtra]s.
 */
internal fun barStatusLength(widgets: List<RailWidget>, network: Boolean, touch: Dp, fontScale: Float, litClock: Boolean = false): Dp {
    val gap = 10.dp
    // Its segments are wider than the text's digits, and its glass than both.
    val clock = if (RailWidget.CLOCK in widgets) (if (litClock) 20.dp + 78.dp * fontScale else 64.dp * fontScale) + gap else 0.dp
    val battery = if (RailWidget.BATTERY in widgets) 30.dp + 28.dp * fontScale + gap else 0.dp
    val button = maxOf(touch, clock + battery + 24.dp + 24.dp)
    val signal = if (network) 42.dp + gap else 0.dp
    val temperature = if (RailWidget.TEMPERATURE in widgets) 22.dp + 46.dp * fontScale + gap else 0.dp
    return button + signal + temperature
}

/** The same for the weather's icon and temperature. */
internal fun barWeatherLength(fontScale: Float): Dp = 34.dp + 46.dp * fontScale

/** How long [count] buttons of [touch] are with [gap] between them. */
internal fun buttonsLength(count: Int, touch: Dp, gap: Dp): Dp = if (count <= 0) 0.dp else touch * count + gap * (count - 1)

/** Kept free on both sides of the field. */
internal val FIELD_GAP = 12.dp
