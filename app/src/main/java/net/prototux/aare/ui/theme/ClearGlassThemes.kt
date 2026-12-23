package net.prototux.aare.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import net.prototux.aare.R

/** One color of the clear glass: [scheme] and [backdrop] for what is on it and behind it, [look] for the glass. */
private class Base(val scheme: ColorScheme, val backdrop: List<Color>, val look: GlassLook, val colors: CarColors)

/** What all the themes here have in common, in the colors of [night] and [day]. */
private fun clearSpec(id: String, name: String, nameRes: Int, night: Base, day: Base = night) = FrostedGlassTheme.copy(
    id = id, name = name, nameRes = nameRes,
    nightBackdrop = night.backdrop, dayBackdrop = day.backdrop,
    night = night.scheme, day = day.scheme,
    nightColors = night.colors, dayColors = day.colors,
    nightGlass = night.look, dayGlass = day.look,
    cardBorder = 0.dp,
    richCards = true,
    shapes = Shapes(
        extraSmall = RoundedCornerShape(3.dp),
        small = RoundedCornerShape(4.dp),
        medium = RoundedCornerShape(6.dp),
        large = RoundedCornerShape(8.dp),
        extraLarge = RoundedCornerShape(6.dp),
    ),
    dimens = CarDimens(cardRadius = 0.dp, gutter = 0.dp),
    appIcon = RoundedCornerShape(8.dp),
    controlShape = RoundedCornerShape(8.dp),
    quietControls = true,
)

private fun clearTheme(id: String, name: String, nameRes: Int, gradients: Boolean): CarThemeSpec {
    fun spec(night: Base, day: Base) = clearSpec(id, name, nameRes, night, day).let { if (gradients) it else it.copy(
        nightGlass = it.nightGlass?.copy(gradient = null), dayGlass = it.dayGlass?.copy(gradient = null)) }
    val blue = spec(BLUE, BLUE)
    return blue.copy(bases = mapOf(CarAccents.BLUE.id to blue, CarAccents.PURPLE.id to spec(PURPLE, PURPLE), CarAccents.WHITE.id to spec(GRAY, WHITE)))
}

/** The scheme of a dark glass: white text, and [ice], the light of its own color, for every surface. */
private fun darkGlass(ice: Color, primary: Color, onPrimary: Color, container: Color, soft: Color, solid: Color): ColorScheme {
    fun ice(alpha: Float) = ice.copy(alpha = alpha)
    return FrostedGlassTheme.night.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = container,
        onPrimaryContainer = Color.White,
        secondary = soft,
        onSecondary = onPrimary,
        secondaryContainer = ice(0.16f),
        onSecondaryContainer = Color.White,
        tertiary = Color(0xFFFFC978),
        onTertiary = Color(0xFF3A2200),
        onSurfaceVariant = soft,
        surface = ice(0.07f),
        surfaceVariant = ice(0.12f),
        surfaceContainerLow = ice(0.06f),
        surfaceContainer = ice(0.10f),
        surfaceContainerHigh = ice(0.15f),
        surfaceContainerHighest = solid, // opaque: alerts and calls over a live map
        outline = ice(0.26f),
        outlineVariant = ice(0.14f),
    )
}

private val BLUE = Base(
    scheme = darkGlass(ice = Color(0xFFA9CBFF), primary = Color(0xFFA8D1FF), onPrimary = Color(0xFF001A3D), container = Color(0xFF14418A), soft = Color(0xFFC9D8F0), solid = Color(0xFF1B3767)),
    backdrop = listOf(Color(0xFF0B2350), Color(0xFF071634), Color(0xFF030B1C)),
    look = GlassLook(
        tint = Color(0xFF061C4A).copy(alpha = 0.83f),
        clear = ClearGlass(color = Triple(0.62f, 0.82f, 1.28f), tint = Color(0xFF051233).copy(alpha = 0.18f)),
        gradient = CardGradient(base = Color(0xFF2F62E0), own = 0.6f),
    ),
    colors = FrostedGlassTheme.nightColors,
)

private val PURPLE = Base(
    scheme = darkGlass(ice = Color(0xFFCDB4FF), primary = Color(0xFFE4D4FF), onPrimary = Color(0xFF25094F), container = Color(0xFF55289A), soft = Color(0xFFDDD3F0), solid = Color(0xFF38225F)),
    backdrop = listOf(Color(0xFF2A1152), Color(0xFF1A0A36), Color(0xFF0C041C)),
    look = GlassLook(
        tint = Color(0xFF220E48).copy(alpha = 0.83f),
        clear = ClearGlass(color = Triple(0.90f, 0.64f, 1.26f), tint = Color(0xFF16072E).copy(alpha = 0.18f)),
        gradient = CardGradient(base = Color(0xFF8A45E0), own = 0.45f),
    ),
    colors = FrostedGlassTheme.nightColors,
)

/** White at night. */
private val GRAY = Base(
    scheme = darkGlass(ice = Color.White, primary = Color(0xFFF1F2F4), onPrimary = Color(0xFF1A1B1E), container = Color(0xFF4C4F56), soft = Color(0xFFD6D8DC), solid = Color(0xFF393B40)),
    backdrop = listOf(Color(0xFF2B2D31), Color(0xFF1B1C1F), Color(0xFF0F1012)),
    look = GlassLook(
        tint = Color(0xFF1C1D20).copy(alpha = 0.83f),
        clear = ClearGlass(color = Triple(0.98f, 0.99f, 1.02f), tint = Color(0xFF0A0B0C).copy(alpha = 0.34f), saturation = 0.5f),
        gradient = CardGradient(base = Color.White, own = 0f, strength = 0.07f, lightest = 1f),
    ),
    colors = FrostedGlassTheme.nightColors,
)

/** White by day. */
private val WHITE = run {
    val ink = Color(0xFF10151E)
    fun ink(alpha: Float) = ink.copy(alpha = alpha)
    fun white(alpha: Float) = Color.White.copy(alpha = alpha)
    Base(
        scheme = FrostedGlassTheme.day.copy(
            primary = Color(0xFF232C3B),
            onPrimary = Color.White,
            primaryContainer = Color(0xFF3C4657),
            onPrimaryContainer = Color.White,
            secondary = Color(0xFF3A4352),
            onSecondary = Color.White,
            secondaryContainer = ink(0.09f),
            onSecondaryContainer = ink,
            tertiary = Color(0xFFB45309),
            onBackground = ink,
            onSurface = ink,
            onSurfaceVariant = Color(0xFF2E3644),
            surface = white(0.55f),
            surfaceVariant = white(0.65f),
            surfaceContainerLow = white(0.50f),
            surfaceContainer = white(0.60f),
            surfaceContainerHigh = white(0.75f),
            surfaceContainerHighest = Color(0xFFF4F6F9), // opaque, as in the others
            outline = ink(0.22f),
            outlineVariant = ink(0.12f),
        ),
        backdrop = listOf(Color(0xFFF7F8FA), Color(0xFFE9ECF1), Color(0xFFDBE0E8)),
        look = GlassLook(
            tint = white(0.84f),
            // Nothing dimmed: the map as it is, through a white haze.
            clear = ClearGlass(color = Triple(1f, 1f, 1f), tint = white(0.70f), saturation = 1.3f, curve = Triple(1f, 0f, 0f)),
            gradient = CardGradient(base = Color.White, own = 0f, strength = 0.55f, lightest = 1f, shade = 0.07f),
        ),
        colors = FrostedGlassTheme.dayColors,
    )
}

/**
 * Black glass with [flow] running through it; [container] is its solid color, for the calendar's leaf and
 * the turn, and [letter] is what is written on white.
 */
private fun flowBase(ink: Color, flow: ColorFlow, container: Color, mark: Color, letter: Color) = Base(
    scheme = darkGlass(ice = Color.White, primary = Color.White, onPrimary = letter, container = container, soft = Color(0xFFF1EDF2), solid = lerp(ink, container, 0.22f))
        .copy(tertiary = mark, onTertiary = ink),
    backdrop = listOf(lerp(ink, container, 0.10f), ink),
    look = GlassLook(
        tint = ink.copy(alpha = 0.88f),
        // Hardly a color of its own: only the flow's.
        clear = ClearGlass(color = Triple(0.86f, 0.88f, 0.98f), tint = ink.copy(alpha = 0.42f), saturation = 0.8f),
        flow = flow,
    ),
    colors = FrostedGlassTheme.nightColors,
)

// Last: they are made of what is above, in this order.

/**
 * Clear frost and Clear gradient: colored glass over the live map ([ClearGlass]), in the manner of
 * the dark screens new Ford cars ship with. No corners, no outlines, few filled shapes, and nothing
 * between one card and the next: they and the bar are one pane ([onePane]). Made for the floating layouts
 * (`CarLayout.FLOATING`); on the others they are glass over their own backdrop.
 *
 * The accent is their base, the color of the glass itself: blue, purple, or white, which is no color.
 * The colored ones are dark by day too, like Android Auto. White is milky glass with dark text by day
 * and gray at night, when a white screen would dazzle. The tones are chosen by eye; every one is
 * checked for contrast, on the theme's own backdrop and, for the glass, over any map (`GlassThemeTest`).
 */
val ClearFrostTheme: CarThemeSpec = clearTheme("clear_frost", "Clear frost", R.string.theme_clear_frost, gradients = false)

/** [ClearFrostTheme] with light in the pane, of the base's color, and of a card's own behind some: the sky's, the cover's. */
val ClearGradientTheme: CarThemeSpec = clearTheme("clear_gradient", "Clear gradient", R.string.theme_clear_gradient, gradients = true)

/**
 * Black glass with strong colors running through it like light over silk, slowly on the move ([ColorFlow]).
 * White is the only other color, for the text and the buttons ([ButtonLook]): solid white with letters and
 * thin icons in a deep tone of the mix, indigo by itself, or bare on the colors. Dark by day too. By itself
 * it is red, violet and blue; an accent is a mix of its own, around that color.
 */
val ColorFlowTheme: CarThemeSpec = run {
    fun spec(ink: Long, one: Long, two: Long, rim: Long, container: Long, mark: Long, letter: Long = container) = clearSpec("color_flow", "Color flow", R.string.theme_color_flow,
        flowBase(Color(ink), ColorFlow(Color(one), Color(two), Color(rim)), Color(container), Color(mark), Color(letter))).copy(
        quietControls = false,
        buttons = ButtonLook(fill = Color.White, ink = Color(letter)),
        controlShape = CircleShape,
        appIcon = CircleShape,
        // The cards have no corners; what lies on them has soft ones.
        shapes = Shapes(
            extraSmall = RoundedCornerShape(6.dp),
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(18.dp),
            extraLarge = RoundedCornerShape(18.dp),
        ),
    )
    spec(0xFF06040A, 0xFFCE1E2A, 0xFF7C1FE6, 0xFF2145FF, container = 0xFF8E1230, mark = 0xFFB9A6FF, letter = 0xFF2F2B96).copy(bases = mapOf(
        CarAccents.RED.id to spec(0xFF080304, 0xFFD0201E, 0xFFA80F3E, 0xFF0F6E66, container = 0xFF8C1016, mark = 0xFFFFB3A8),
        CarAccents.BLUE.id to spec(0xFF03050E, 0xFF1F49FF, 0xFF096EB4, 0xFF6A25E6, container = 0xFF16349E, mark = 0xFF8FD8FF),
        CarAccents.PURPLE.id to spec(0xFF070311, 0xFF8420F0, 0xFFC2127C, 0xFF2B3EFF, container = 0xFF5A1AA0, mark = 0xFFFFA8DA),
        CarAccents.AMBER.id to spec(0xFF0A0503, 0xFFB64705, 0xFFCE2318, 0xFF8A6200, container = 0xFF8A3404, mark = 0xFFFFD08A),
        CarAccents.CYAN.id to spec(0xFF02080B, 0xFF097583, 0xFF1557E0, 0xFF0A7956, container = 0xFF0B5A68, mark = 0xFF8CF0E4),
        CarAccents.GREEN.id to spec(0xFF030805, 0xFF0D7A45, 0xFF0A7775, 0xFF567408, container = 0xFF0D5A36, mark = 0xFFC8F08C),
        CarAccents.WHITE.id to spec(0xFF08090A, 0xFF656B73, 0xFF525862, 0xFF676B71, container = 0xFF3E434B, mark = 0xFFD6D8DC),
    ))
}
