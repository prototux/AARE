package net.prototux.aare.ui.car

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.theme.AareTheme
import net.prototux.aare.ui.theme.CarAccents
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.OwnTheme
import net.prototux.aare.ui.theme.ThemeStore
import net.prototux.aare.ui.theme.ThemeTrial
import net.prototux.aare.ui.theme.colorOf
import net.prototux.aare.ui.theme.label

/** Where things go on the car screen. What they look like is the theme's job (`CarThemeSpec`). */
enum class CarLayout(
    /** Stored in the settings: never change it once released. */
    val id: String,
    @StringRes val labelRes: Int,
) {
    /** A taskbar on the driver's side or along the bottom, and a dashboard of cards, like Android Auto's. */
    TASKBAR("taskbar", R.string.setup_layout_taskbar),

    /** A dock on the driver's side and a home screen of app pages, like CarPlay's. */
    DOCK("dock", R.string.setup_layout_dock),

    /** A bar along the bottom and the app grid as the home screen, like Android Auto's from 2019 to 2022. */
    CLASSIC("classic", R.string.setup_layout_classic);

    companion object {
        fun byId(id: String?): CarLayout = entries.firstOrNull { it.id == id } ?: TASKBAR
    }
}

/** A theme on a layout: the one it was designed for ([CarStyles]), or another one, picked under *Customize*. */
data class CarStyle(val themeId: String, val layout: CarLayout) {
    /** Names it among the options of a choice. */
    val value: String get() = "$themeId/${layout.id}"
}

/** The theme in use, on its layout. */
internal var LookPrefs.style: CarStyle
    get() = ThemeStore.find(carThemeId)?.style ?: CarStyle(CarThemes.byId(carThemeId).id, CarLayout.byId(carLayoutId))
    set(v) {
        ThemeTrial(this).choosing(v.themeId)
        store(v)
    }

internal fun LookPrefs.store(style: CarStyle) {
    carThemeId = style.themeId
    carLayoutId = (if (ThemeStore.find(style.themeId) == null) style.layout else CarLayout.TASKBAR).id
}

/** An own theme has its layout with it. */
internal val OwnTheme.style: CarStyle get() = CarStyle(id, file.layout)

/** The theme in the car called [car] in the car list: its own, or the one for every car. */
internal fun LookPrefs.styleIn(car: String): CarStyle = ownStyleOf(car) ?: style

/** Null for a car that has the theme of every car. */
internal fun LookPrefs.ownStyleOf(car: String): CarStyle? = carThemes[car.trim()]?.takeIf(CarThemes::knows)?.let(CarStyles::of)

/** Uses [style] in the car called [car] alone if it has a theme of its own, else in every car. */
internal fun LookPrefs.useIn(car: String?, style: CarStyle) {
    if (car != null && ownStyleOf(car) != null) setStyleOf(car, style.themeId) else this.style = style
}

internal fun LookPrefs.setStyleOf(car: String, themeId: String?) {
    carThemes = if (themeId == null) carThemes - car.trim() else carThemes + (car.trim() to themeId)
}

/** What the settings call it: the theme's name, with the layout's if it isn't the theme's own. */
@Composable
internal fun CarStyle.label(): String {
    val theme = CarThemes.byId(themeId).label()
    return if (this == CarStyles.of(themeId)) theme else "$theme · ${stringResource(layout.labelRes)}"
}

object CarStyles {
    val all: List<CarStyle> = listOf(
        CarStyle("aare", CarLayout.TASKBAR),
        CarStyle("autodroid_2026", CarLayout.TASKBAR),
        CarStyle("android_auto", CarLayout.TASKBAR),
        CarStyle("android_auto_2019", CarLayout.CLASSIC),
        CarStyle("autodroid_2015", CarLayout.TASKBAR),
        CarStyle("carplay", CarLayout.DOCK),
        CarStyle("retro", CarLayout.TASKBAR),
        CarStyle("retro_90s", CarLayout.TASKBAR),
        CarStyle("retro_2000s", CarLayout.TASKBAR),
        CarStyle("glass", CarLayout.TASKBAR),
        CarStyle("high_contrast", CarLayout.TASKBAR),
        CarStyle("material_you", CarLayout.TASKBAR),
        CarStyle("night", CarLayout.TASKBAR),
        CarStyle("frosted_glass", CarLayout.TASKBAR),
        CarStyle("dark_glass", CarLayout.TASKBAR),
    )

    /** The styles this phone can show (Material You needs Android 12). */
    val available: List<CarStyle> get() = CarThemes.available.map { it.id }.let { ids -> all.filter { it.themeId in ids } }

    /** Looks of earlier versions, kept for who uses them: out of the way of the others. */
    private val older = setOf("material_you", "night", "frosted_glass", "dark_glass")
    val shownFirst: List<CarStyle> get() = available.filter { it.themeId !in older }
    val shownLast: List<CarStyle> get() = available.filter { it.themeId in older }

    /** What there is to choose from: the user's own themes, then the built-in ones. */
    val choices: List<CarStyle> get() = ThemeStore.own.value.map { it.style } + available

    /** The theme [themeId] on the layout it was designed for. */
    fun of(themeId: String): CarStyle =
        ThemeStore.find(themeId)?.style ?: (CarThemes.builtIn(themeId) ?: AareTheme).id.let { id -> all.first { it.themeId == id } }
}

/**
 * What a style, theme or accent looks like, for the dot next to its name: its night background to
 * its accent, or its one color. Empty for one without a color of its own (a mix, the theme's or the
 * phone's accent).
 */
internal fun styleSwatch(value: String): List<Color> {
    (CarAccents.byId(value)?.dark?.primary ?: colorOf(value))?.let { return listOf(it) }
    val theme = CarThemes.find(value.substringBefore('/')) ?: return emptyList()
    // A glass theme's background is transparent: its backdrop shows its color instead.
    val background = theme.night.background.takeIf { it.alpha == 1f } ?: theme.nightBackdrop.firstOrNull() ?: theme.night.background
    return listOf(background, theme.night.primary)
}

/** A dot in [colors] (see [styleSwatch]). */
@Composable
internal fun Swatch(colors: List<Color>, size: Dp) {
    Box(Modifier.size(size).clip(CircleShape)
        .background(Brush.linearGradient(if (colors.size == 1) colors + colors else colors))
        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
}

/** The accent colours to choose from, by their ids; [used] too if it is a theme file's own colour. */
@Composable
internal fun accentOptions(used: String = CarAccents.THEME): List<Pair<String, String>> =
    listOf(CarAccents.THEME to stringResource(R.string.accent_theme)) +
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf(CarAccents.PHONE to stringResource(R.string.accent_phone)) else emptyList()) +
        CarAccents.all.map { it.id to stringResource(it.nameRes) } + (if (used.startsWith('#')) listOf(used to used) else emptyList())

/** The theme in the car's settings, and its accent, drawn by [select]. Everything else a theme lets change is changed on the phone. */
@Composable
internal fun ThemeChoices(
    style: CarStyle,
    accentId: String,
    select: @Composable (title: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) -> Unit,
    onStyle: (CarStyle) -> Unit,
    onAccent: (accentId: String) -> Unit,
) {
    val styles = CarStyles.choices.let { if (style in it) it else it + style }
    select(stringResource(R.string.setup_choice_theme), styles.map { it.value to it.label() }, style.value) { picked ->
        styles.firstOrNull { it.value == picked }?.let(onStyle)
    }
    Spacer(Modifier.height(12.dp))
    select(stringResource(R.string.setup_choice_accent), accentOptions(accentId), accentId, onAccent)
}
