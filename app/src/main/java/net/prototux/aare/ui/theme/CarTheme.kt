package net.prototux.aare.ui.theme

import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.unit.Dp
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
 * together; corner radii stay a theme's own (a shape choice, not a control size). Smaller than the
 * default, only the icons, the gaps and the rail's spare width shrink: what is touched keeps
 * [MIN_TOUCH], to be hit without looking while driving. That's as large as [MIN_TOUCH] is at the
 * car's own density: [touchScale] times as many dp on a dashboard layout drawn at a lower one.
 */
fun CarDimens.scaled(factor: Float, touchScale: Float = 1f): CarDimens = if (factor == 1f && touchScale == 1f) this else copy(
    touchTarget = (touchTarget * factor).coerceAtLeast(minOf(touchTarget, MIN_TOUCH) * touchScale),
    railWidth = (railWidth * factor).coerceAtLeast(minOf(railWidth, MIN_TOUCH) * touchScale),
    gutter = gutter * factor,
    iconSize = iconSize * factor,
)

/** The smallest a control may get on the car screen, whatever the control size. */
private val MIN_TOUCH = 76.dp

/**
 * The control-size setting's current multiplier, ambient so it survives a nested [CarTheme]
 * (the dark-bar rail calls it again for night colours) without being reset by [theme]'s own dimens.
 */
val LocalCarControlScale = staticCompositionLocalOf { 1f }

/** [carTouchScale] of the screen now, ambient like [LocalCarControlScale]. For a size in dp that is touched and isn't one of [CarDimens]. */
val LocalCarTouchScale = staticCompositionLocalOf { 1f }

/**
 * How many of the dp drawn now make one at the car's own density, never under 1: a dashboard layout
 * with a lower density shows more at once, but a finger on the screen is as wide as before.
 */
fun carTouchScale(carDpi: Int, drawnDpi: Int): Float = if (carDpi <= 0 || drawnDpi <= 0) 1f else (carDpi.toFloat() / drawnDpi).coerceAtLeast(1f)

/** The car screen's text-size setting: a font-scale multiplier on top of the car type scale. */
enum class CarTextSize(val id: String, @StringRes val labelRes: Int, val fontScale: Float) {
    SMALLEST("smallest", R.string.setup_choice_size_smallest, 0.7f),
    SMALLER("smaller", R.string.setup_choice_size_smaller, 0.85f),
    DEFAULT("default", R.string.setup_choice_size_default, 1f),
    LARGER("larger", R.string.setup_choice_size_larger, 1.15f),
    LARGEST("largest", R.string.setup_choice_size_largest, 1.3f);

    companion object {
        fun byId(id: String) = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/** The car screen's control-size setting: a multiplier on [CarDimens], independent of text size. */
enum class CarControlSize(val id: String, @StringRes val labelRes: Int, val scale: Float) {
    SMALLEST("smallest", R.string.setup_choice_size_smallest, 0.7f),
    SMALLER("smaller", R.string.setup_choice_size_smaller, 0.85f),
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
    /** A second accent for what is running ([running]); null: the accent. */
    val run: Color? = null,
    /** A third one for what warns ([warning]); null: [red]. */
    val warn: Color? = null,
    /** The digits of clocks and gauges ([digits]); null: the text's. */
    val display: Color? = null,
    /** A dial's face, and its ticks and numbers; null: the lowest surface, and the text's colour. */
    val dial: Color? = null,
    val dialInk: Color? = null,
    /** App icons drawn as symbols; null: the accent inside a frame, else the text's colour. */
    val icon: Color? = null,
    /** The picture on the button that switches dashboard layouts; null: in the colour of the bar's other icons. */
    val layoutIcon: LayoutIconColors? = null,
)

/** The colours of a layout's outline: its [line], and what fills the [map]'s box and the other [card]s'. */
@Immutable
data class LayoutIconColors(val line: Color, val map: Color, val card: Color = Color.Transparent) {
    companion object {
        /** All in [tint], the map's box a lighter shade of it. */
        fun of(tint: Color) = LayoutIconColors(line = tint, map = tint.copy(alpha = tint.alpha * 0.45f))
    }
}

val LocalCarColors = staticCompositionLocalOf { AareTheme.nightColors }

/**
 * A car-screen theme: what things look like (colours, type, shapes, sizes), not where they go;
 * that is the layout's job (see `CarLayout`). Every value is plain data.
 */
@Immutable
data class CarThemeSpec(
    /** Stored in the settings: never change it once released. */
    val id: String,
    /** Shown in the settings: a name like "AARE" or "Playful", or [nameRes] if set (a word to translate). */
    val name: String,
    @StringRes val nameRes: Int = 0,
    /** What it looks like, in a sentence. */
    @StringRes val aboutRes: Int,
    val day: ColorScheme,
    val night: ColorScheme,
    val dayColors: CarColors,
    val nightColors: CarColors,
    val typography: Typography,
    /** The letters [typography] is set in where the theme is drawn (`CarThemes.drawn`), if not its own. */
    val font: CarFont = CarFont(),
    val shapes: Shapes,
    /** App icons: round on Android, rounded squares on iOS. */
    val appIcon: Shape = CircleShape,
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
    /** A phosphor-like halo around text, in the accent colour (single-colour themes). */
    val glow: Boolean = false,
    /**
     * A gradient behind the whole screen, for themes whose surfaces are translucent (glass); empty:
     * the background color alone.
     */
    val dayBackdrop: List<Color> = emptyList(),
    val nightBackdrop: List<Color> = emptyList(),
    /** How its parts are drawn, by night and, unless [daySkin] says otherwise, by day. */
    val skin: CarSkin = CarSkin(),
    val daySkin: CarSkin = skin,
    /** Arrangements of the cards it brings, offered beside the user's own; the first shows by default. None: the automatic one. */
    val layouts: List<ThemeLayout> = emptyList(),
)

/**
 * What lies behind a whole screen: the theme's backdrop gradient, in the colours now applied, and the
 * skin's background pattern; nothing when it has neither. What is drawn over this must then let it
 * show: see [carSurfaceColor].
 */
@Composable
fun Modifier.carBackdrop(): Modifier {
    val theme = LocalCarTheme.current
    val scheme = MaterialTheme.colorScheme
    val stops = if (scheme == theme.night) theme.nightBackdrop else theme.dayBackdrop
    val gradient = if (stops.size < 2) this else background(Brush.linearGradient(stops))
    val pattern = LocalCarSkin.current.background
    if (pattern == Pattern.NONE) return gradient
    return if (stops.size < 2) {
        gradient.background(scheme.background).carPattern(pattern, scheme.background, listOf(scheme.background, scheme.primary, scheme.tertiary, scheme.secondary))
    } else {
        gradient.carPattern(pattern, stops.first(), stops, CURVES_BACKDROP)
    }
}

/** The colour of a screen's own surface over [carBackdrop]: clear where the backdrop drew a pattern. */
@Composable
fun carSurfaceColor(): Color = if (LocalCarSkin.current.background == Pattern.NONE) MaterialTheme.colorScheme.background else Color.Transparent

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
        // A glow is light: there is none around dark text.
        typography = if (theme.glow && !night && !isLightText(theme.day.onSurface)) remember(theme.typography) { theme.typography.unlit() } else theme.typography,
        shapes = theme.shapes,
    ) {
        CompositionLocalProvider(
            LocalCarTheme provides theme,
            LocalCarColors provides if (night) theme.nightColors else theme.dayColors,
            LocalCarSkin provides if (night) theme.skin else theme.daySkin,
            LocalCarDimens provides theme.dimens.scaled(LocalCarControlScale.current, LocalCarTouchScale.current),
            content = content,
        )
    }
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
    bodyLarge = TextStyle(fontSize = 24.sp, lineHeight = 32.sp),
    bodyMedium = TextStyle(fontSize = 22.sp, lineHeight = 30.sp),
    labelLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
    bodySmall = TextStyle(fontSize = 18.sp, lineHeight = 24.sp),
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
