package net.prototux.aare.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import net.prototux.aare.R

/** The letters of a theme: a [face] from AARE's list. [face] null: what the theme's typography says. */
@Immutable
data class CarFont(val face: FontFace? = null, val italic: Boolean = false)

/**
 * The fonts a theme can name. The bundled ones (SIL Open Font License 1.1, with their licences in assets/licenses)
 * have Latin letters, Inter also Greek and Cyrillic; Android draws every other script in the system's font.
 */
enum class FontFace(override val id: String) : SkinChoice {
    SYSTEM("system"),
    /** Figtree. */
    ROUND("round"),
    /** Inter. */
    NEUTRAL("neutral"),
    CONDENSED("condensed"),
    MONO("mono");

    internal val family: FontFamily
        get() = when (this) {
            SYSTEM -> FontFamily.Default
            ROUND -> FIGTREE
            NEUTRAL -> INTER
            CONDENSED -> NARROW
            MONO -> FontFamily.Monospace
        }
}

private val FIGTREE = FontFamily(
    Font(R.font.figtree_regular), Font(R.font.figtree_medium, FontWeight.Medium), Font(R.font.figtree_bold, FontWeight.Bold),
)
private val INTER = FontFamily(
    Font(R.font.inter_regular), Font(R.font.inter_medium, FontWeight.Medium), Font(R.font.inter_bold, FontWeight.Bold),
)
private val NARROW = DeviceFontFamilyName("sans-serif-condensed").let {
    FontFamily(Font(it), Font(it, FontWeight.Medium), Font(it, FontWeight.Bold))
}

/** Every style in [font]; itself where that changes nothing. */
internal fun Typography.inFont(font: CarFont): Typography {
    if (font == CarFont()) return this
    return each { style ->
        val upright = if (font.italic) style.copy(fontStyle = FontStyle.Italic) else style
        // The letter spacing belongs to the font it was chosen for.
        font.face?.let { upright.copy(fontFamily = it.family, letterSpacing = TextUnit.Unspecified) } ?: upright
    }
}

/** The halo around the text of a theme that glows, in [color]. */
internal fun Typography.haloIn(color: Color): Typography =
    each { style -> style.shadow?.let { style.copy(shadow = it.copy(color = color.copy(alpha = it.color.alpha))) } ?: style }

/** Without the halo. */
internal fun Typography.unlit(): Typography = each { it.copy(shadow = null) }

private fun Typography.each(change: (TextStyle) -> TextStyle) = copy(
    displayLarge = change(displayLarge), displayMedium = change(displayMedium), displaySmall = change(displaySmall),
    headlineLarge = change(headlineLarge), headlineMedium = change(headlineMedium), headlineSmall = change(headlineSmall),
    titleLarge = change(titleLarge), titleMedium = change(titleMedium), titleSmall = change(titleSmall),
    bodyLarge = change(bodyLarge), bodyMedium = change(bodyMedium), bodySmall = change(bodySmall),
    labelLarge = change(labelLarge), labelMedium = change(labelMedium), labelSmall = change(labelSmall),
)

/** The app icons' shapes a theme can name. */
enum class IconShape(override val id: String, val shape: Shape) : SkinChoice {
    ROUND("round", CircleShape),
    ROUNDED("rounded", RoundedCornerShape(22)),
    SQUARE("square", RoundedCornerShape(4.dp)),
}

/** AARE's scale of corners ([CarShapes]) for cards with corners of [card] dp. */
internal fun cornersOf(card: Int): Shapes {
    fun part(of28: Int) = RoundedCornerShape((card * of28 / 28f).dp)
    return Shapes(extraSmall = part(4), small = part(16), medium = part(24), large = part(28), extraLarge = part(32))
}

/** As large as a theme's corners may be, in dp. */
internal const val MAX_CORNERS = 40
