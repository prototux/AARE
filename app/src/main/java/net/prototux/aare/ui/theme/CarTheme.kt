package net.prototux.aare.ui.theme

import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.prototux.aare.R

/**
 * Car-screen sizes. Car screens are viewed from ~70 cm at a glance, so sizes follow the car-UI rule
 * of thumb: touch targets ≥ 76 dp, body text ≥ 24 sp, and no more than two text styles per card.
 */
@Immutable
data class CarDimens(
    val touchTarget: Dp = 76.dp,
    val railWidth: Dp = 96.dp,
    val gutter: Dp = 12.dp,
    val cardRadius: Dp = 28.dp,
    val iconSize: Dp = 36.dp,
)

val LocalCarDimens = staticCompositionLocalOf { CarDimens() }

/**
 * [CarDimens] scaled by the control-size setting: touch targets, the rail and icons grow
 * together; corner radii stay a theme's own (a shape choice, not a control size).
 */
fun CarDimens.scaled(factor: Float): CarDimens = if (factor == 1f) this else copy(
    touchTarget = touchTarget * factor,
    railWidth = railWidth * factor,
    gutter = gutter * factor,
    iconSize = iconSize * factor,
)

/**
 * The control-size setting's current multiplier, ambient so it survives a nested [CarTheme]
 * (the dark-bar rail calls it again for night colours) without being reset by [theme]'s own dimens.
 */
val LocalCarControlScale = staticCompositionLocalOf { 1f }

/** The car screen's text-size setting: a font-scale multiplier on top of the car type scale. */
enum class CarTextSize(val id: String, @StringRes val labelRes: Int, val fontScale: Float) {
    DEFAULT("default", R.string.setup_choice_size_default, 1f),
    LARGER("larger", R.string.setup_choice_size_larger, 1.15f),
    LARGEST("largest", R.string.setup_choice_size_largest, 1.3f);

    companion object {
        fun byId(id: String) = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** The car screen's control-size setting: a multiplier on [CarDimens], independent of text size. */
enum class CarControlSize(val id: String, @StringRes val labelRes: Int, val scale: Float) {
    DEFAULT("default", R.string.setup_choice_size_default, 1f),
    LARGER("larger", R.string.setup_choice_size_larger, 1.15f),
    LARGEST("largest", R.string.setup_choice_size_largest, 1.3f);

    companion object {
        fun byId(id: String) = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** The colours a theme needs that Material's [ColorScheme] has no slot for, for one of day or night. */
@Immutable
data class CarColors(
    /** Answering a call. */
    val accept: Color,
    /** Declining or hanging up a call. */
    val decline: Color,
    /** Icons and text on [accept] and [decline]. */
    val onCall: Color,
    /** CarColor's standard colours, which apps use for status text, icons and buttons. */
    val red: Color,
    val green: Color,
    val blue: Color,
    val yellow: Color,
    /** Text on a light background an app supplied (white text goes on dark ones). */
    val inkOnLight: Color,
)

val LocalCarColors = staticCompositionLocalOf { AareTheme.nightColors }

/**
 * A car-screen theme: what things look like (colours, type, shapes, sizes), not where they go;
 * that is the layout's job (see `CarLayout`). Every value is plain data, so a theme could later be
 * read from a file; for now a new theme is a new entry in [CarThemes].
 */
@Immutable
data class CarThemeSpec(
    /** Stored in the settings: never change it once released. */
    val id: String,
    /** Shown in the settings: a name like "AARE" or "CarPlay", or [nameRes] if set (a word to translate). */
    val name: String,
    @StringRes val nameRes: Int = 0,
    val day: ColorScheme,
    val night: ColorScheme,
    val dayColors: CarColors,
    val nightColors: CarColors,
    val typography: Typography,
    val shapes: Shapes,
    /** App icons: round on Android, rounded squares on iOS. */
    val appIcon: Shape = CircleShape,
    /** The play, microphone and other single buttons, and the search box. */
    val controlShape: Shape = CircleShape,
    /** The play and microphone buttons without a colored fill: their icon alone, on a faint one. */
    val quietControls: Boolean = false,
    /** Its own buttons (colors, letters, icons); null: in the scheme's colors, like the rest. */
    val buttons: ButtonLook? = null,
    val dimens: CarDimens = CarDimens(),
    /**
     * The colours are the phone's own (Material You, Android 12 and later), set by [forPhone]; [day]
     * and [night] are only the stand-in for older phones.
     */
    val phoneColors: Boolean = false,
    /**
     * A single-colour theme: everything in one accent colour, by default the accent with this id
     * (`CarAccents`), or the one the settings pick. [day] and [night] are then rebuilt by `tinted`.
     */
    val singleColor: String? = null,
    /** An outline around the dashboard cards, in the outline colour, and a light edge on glass ones (0: neither). */
    val cardBorder: Dp = 0.dp,
    /** A phosphor-like halo around text, in the accent colour (single-colour themes). */
    val glow: Boolean = false,
    /** App icons drawn in the accent colour instead of their own (single-colour themes). */
    val tintIcons: Boolean = false,
    /** The clock on a seven-segment display ([SegmentFont]), its unlit segments faintly behind. */
    val segmentClock: Boolean = false,
    /**
     * A gradient behind the whole screen, for themes whose surfaces are translucent (glass); empty:
     * the background color alone.
     */
    val dayBackdrop: List<Color> = emptyList(),
    val nightBackdrop: List<Color> = emptyList(),
    /** The glass of the cards over a live map; null: they are plain, in the theme's card color. */
    val nightGlass: GlassLook? = null,
    val dayGlass: GlassLook? = null,
    /** The whole theme anew for some accents, by their id, where a new accent alone wouldn't suit it (`withAccent`). */
    val bases: Map<String, CarThemeSpec> = emptyMap(),
    /** The weather, calendar and music cards in their detailed form (RichCards.kt), on any layout. */
    val richCards: Boolean = false,
)

/**
 * No corners and nothing between the cards: they and the bar lie on one pane, not each on its own. Cards
 * that almost touch, or have a line between them, look like pieces for no reason.
 */
val CarThemeSpec.onePane: Boolean get() = dimens.gutter == 0.dp

/**
 * Its cards over a map are glass that shows it: the clear styles. Those of any other theme are plain there, on its own
 * background, as on its other layouts.
 */
val CarThemeSpec.glassy: Boolean get() = nightGlass != null

/** Colors move in its glass ([ColorFlow]). */
val CarThemeSpec.flows: Boolean get() = nightGlass?.flow != null

/**
 * This theme with its cards and the bar [on] one pane, or each on its own; null: as the theme has it.
 * One made with a single pane has no sizes for the other: small corners and gaps, but such as show.
 */
fun CarThemeSpec.withOnePane(on: Boolean?): CarThemeSpec = when {
    on == null || on == onePane -> this
    on -> copy(dimens = dimens.copy(cardRadius = 0.dp, gutter = 0.dp), cardBorder = 0.dp)
    else -> copy(dimens = dimens.copy(cardRadius = 12.dp, gutter = 8.dp))
}

/** The theme's glass in the colors now applied. */
@Composable
@ReadOnlyComposable
internal fun glassLook(): GlassLook? = LocalCarTheme.current.let { if (MaterialTheme.colorScheme == it.night) it.nightGlass else it.dayGlass }

/** The theme's backdrop gradient behind a whole screen, in the colors now applied; none when it has none. */
@Composable
fun Modifier.carBackdrop(): Modifier {
    val theme = LocalCarTheme.current
    val stops = if (MaterialTheme.colorScheme == theme.night) theme.nightBackdrop else theme.dayBackdrop
    glassLook()?.flow?.let { return flowBackdrop(it, stops) }
    return if (stops.size < 2) this else background(Brush.linearGradient(stops))
}

/**
 * DSEG7 Classic, a seven-segment display font (SIL Open Font License 1.1, bundled with its licence
 * in assets/licenses). Digits and a few capitals only: for the clock, never for running text.
 * Its "!" is a blank as wide as a digit, to line up with the unlit "88:88".
 */
val SegmentFont = FontFamily(Font(R.font.dseg7_classic_regular))

/** [CarThemeSpec.name], translated when the name is a word. */
@Composable
fun CarThemeSpec.label(): String = if (nameRes != 0) stringResource(nameRes) else name

val LocalCarTheme = staticCompositionLocalOf { AareTheme }

/**
 * Applies [theme] in its day or night colours. [theme] defaults to the one already applied, so a
 * part of the screen can switch to night colours (the "dark bar") without knowing which theme it is.
 */
@Composable
fun CarTheme(night: Boolean, theme: CarThemeSpec = LocalCarTheme.current, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (night) theme.night else theme.day,
        typography = theme.typography,
        shapes = theme.shapes,
    ) {
        val dimens = theme.dimens.scaled(LocalCarControlScale.current)
        val touch = LocalViewConfiguration.current
        CompositionLocalProvider(
            LocalCarTheme provides theme,
            LocalCarColors provides if (night) theme.nightColors else theme.dayColors,
            LocalCarDimens provides dimens,
            LocalViewConfiguration provides remember(touch, dimens.touchTarget) { CarTouch(touch, dimens.touchTarget) },
            content = content,
        )
    }
}

/**
 * Whatever is drawn smaller than a car's touch target (the bell, a card's minimize button, a chip) still takes
 * the touches of one that big, [side] by [side] around it, where nothing else is touched. Compose's own is a phone's 48 dp.
 */
private class CarTouch(base: ViewConfiguration, side: Dp) : ViewConfiguration by base {
    override val minimumTouchTargetSize = DpSize(side, side)
}

/**
 * [content] over a live map (a navigation app's map, the dashboard's map card): every translucent
 * surface and container color of the scheme laid over the theme's backdrop, so a glass theme's
 * cards, banners and buttons stay readable over a day map. Themes without a backdrop are opaque
 * already and stay as they are.
 */
@Composable
fun OverMap(content: @Composable () -> Unit) {
    val theme = LocalCarTheme.current
    val scheme = MaterialTheme.colorScheme
    val backdrop = (if (scheme == theme.night) theme.nightBackdrop else theme.dayBackdrop).firstOrNull()
    if (backdrop == null) { content(); return }
    val solid = remember(scheme, backdrop) { scheme.opaqueOver(backdrop) }
    MaterialTheme(colorScheme = solid, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = content)
}

/** [ColorScheme] with its translucent surfaces and containers solid over [base]; fully transparent ones stay so. */
fun ColorScheme.opaqueOver(base: Color): ColorScheme {
    fun solid(c: Color) = if (c.alpha > 0f && c.alpha < 1f) c.compositeOver(base) else c
    return copy(
        primaryContainer = solid(primaryContainer), secondaryContainer = solid(secondaryContainer),
        tertiaryContainer = solid(tertiaryContainer), errorContainer = solid(errorContainer),
        surface = solid(surface), surfaceVariant = solid(surfaceVariant), surfaceTint = solid(surfaceTint),
        inverseSurface = solid(inverseSurface), surfaceBright = solid(surfaceBright), surfaceDim = solid(surfaceDim),
        surfaceContainerLowest = solid(surfaceContainerLowest), surfaceContainerLow = solid(surfaceContainerLow),
        surfaceContainer = solid(surfaceContainer), surfaceContainerHigh = solid(surfaceContainerHigh),
        surfaceContainerHighest = solid(surfaceContainerHighest),
    )
}

/** Phone UI theme: AARE's palette, normal phone type scale. */
@Composable
fun PhoneTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) AareTheme.night else AareTheme.day, content = content)
}

/** The car type scale every theme starts from: big enough to read at a glance. */
internal val CarTypography = Typography(
    displaySmall = TextStyle(fontSize = 44.sp, lineHeight = 52.sp, fontWeight = FontWeight.Medium),
    headlineMedium = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Medium),
    headlineSmall = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Medium),
    titleLarge = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 24.sp, lineHeight = 32.sp),
    bodyMedium = TextStyle(fontSize = 22.sp, lineHeight = 30.sp),
    bodySmall = TextStyle(fontSize = 18.sp, lineHeight = 24.sp),
    labelLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
)

/**
 * AARE's corners. The car UI uses the scale by role: small for album art, thumbnails and keys,
 * medium for buttons and list rows, large for cards and banners, extraLarge for chips and sheets.
 */
internal val CarShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)
