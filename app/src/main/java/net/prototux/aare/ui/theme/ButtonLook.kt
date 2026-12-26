package net.prototux.aare.ui.theme

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.toUpperCase
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import net.prototux.aare.R

/**
 * A theme's own buttons, of two kinds. The solid ones are [fill] with [ink] on it: a disc under an icon,
 * softly rounded under words. The others are bare: an icon or words alone, on what is behind them. Both
 * are lettered in small monospaced capitals ([ButtonFont]) and drawn in thin lines ([thin]).
 *
 * Solid is what stands by itself or is chosen: play, a page's one action, the picked one of several. On the bar
 * it is only what is on: the app that is open, the microphone while it listens. In other themes
 * ([CarThemeSpec.buttons] null) every button keeps the colors it asks for.
 */
data class ButtonLook(val fill: Color, val ink: Color)

/** Roboto Mono, its regular weight (SIL Open Font License 1.1, bundled with its license in assets/licenses). */
val ButtonFont = FontFamily(Font(R.font.roboto_mono_regular))

/** A button's background and what is on it: the theme's own if it has them, else [fill] and [ink]. */
@Composable
@ReadOnlyComposable
internal fun buttonColors(solid: Boolean, fill: Color, ink: Color): Pair<Color, Color> {
    val look = LocalCarTheme.current.buttons ?: return fill to ink
    return if (solid) look.fill to look.ink else Color.Transparent to MaterialTheme.colorScheme.onSurface
}

/** The shape of a button with words on it, [otherwise] in a theme without its own buttons. */
@Composable
@ReadOnlyComposable
internal fun buttonShape(otherwise: Shape): Shape = if (LocalCarTheme.current.buttons != null) MaterialTheme.shapes.large else otherwise

/** [style] as the words on a button have it. Capitals of one width run wide: they are a size smaller. */
@Composable
@ReadOnlyComposable
internal fun buttonStyle(style: TextStyle): TextStyle = if (LocalCarTheme.current.buttons == null) style else style.copy(
    fontFamily = ButtonFont, fontWeight = FontWeight.Normal, letterSpacing = 0.sp,
    fontSize = if (style.fontSize.isSpecified) style.fontSize * CAPITALS else style.fontSize,
)

private const val CAPITALS = 0.86f

/** The words on a button. */
@Composable
internal fun ButtonText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, maxLines: Int = 1, textAlign: TextAlign? = null) {
    val own = LocalCarTheme.current.buttons != null
    Text(if (own) text.toUpperCase(Locale.current) else text, modifier, color = color, style = buttonStyle(style), maxLines = maxLines,
        overflow = TextOverflow.Ellipsis, textAlign = textAlign)
}

/** The icon of a button. */
@Composable
internal fun ButtonIcon(icon: ImageVector, label: String?, tint: Color, modifier: Modifier = Modifier) {
    Icon(if (LocalCarTheme.current.buttons != null) icon.thin() else icon, label, modifier, tint)
}
