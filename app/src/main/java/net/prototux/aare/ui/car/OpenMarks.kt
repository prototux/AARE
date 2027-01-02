package net.prototux.aare.ui.car

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.LayoutDirection
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.OpenMark

/** What fills a bar's button for the app on the screen, as the theme marks it; nothing for the others. */
@Composable
internal fun openFill(open: Boolean): Color = when {
    !open -> Color.Transparent
    LocalCarSkin.current.openApp == OpenMark.TINT -> MaterialTheme.colorScheme.primaryContainer
    LocalCarSkin.current.openApp == OpenMark.FILLED -> MaterialTheme.colorScheme.primary
    else -> Color.Transparent
}

/**
 * The mark beside or under a bar's button for the app on the screen, where the theme has one
 * ([OpenMark]; its frame is the icon's, [iconFrame]). A shape that isn't there, or is smaller, for
 * the others, never only another colour. [lamp]: an unlit light belongs here while it isn't open.
 */
@Composable
internal fun Modifier.openMark(open: Boolean, edge: BarEdge, shelf: Boolean = false, lamp: Boolean = true): Modifier {
    val mark = LocalCarSkin.current.openApp
    val scheme = MaterialTheme.colorScheme
    return when {
        mark == OpenMark.TICK && open -> scheme.onSurface.let { ink -> drawBehind { drawBar(ink, tickMark(size, edge, layoutDirection == LayoutDirection.Rtl)) } }
        mark == OpenMark.LINE && open -> scheme.onSurface.let { ink -> drawBehind { drawBar(ink, lineMark(size)) } }
        mark == OpenMark.LIGHT && shelf -> if (open) shelfLight(scheme.primary) else this
        mark == OpenMark.LIGHT && (open || lamp) -> {
            val color = if (open) scheme.primary else scheme.outlineVariant
            // By day a light has no halo.
            val glows = open && scheme.surface.luminance() < 0.5f
            drawBehind {
                val at = lightMark(size, lit = open)
                if (glows) for (i in 2 downTo 1) drawBar(color.copy(alpha = 0.22f / i), at.inflate(at.height * i * 0.6f))
                drawBar(color, at)
            }
        }
        else -> this
    }
}

/** A short upright mark at the side of the button next to the edge of the screen; lying under it in a bar along the bottom. */
internal fun tickMark(size: Size, edge: BarEdge, rtl: Boolean): Rect {
    val u = size.minDimension / UNITS
    if (edge == BarEdge.BOTTOM) return Rect(Offset((size.width - 24 * u) / 2, size.height - 5 * u), Size(24 * u, 5 * u))
    val left = (edge == BarEdge.START) != rtl
    return Rect(Offset(if (left) 0f else size.width - 5 * u, (size.height - 22 * u) / 2), Size(5 * u, 22 * u))
}

/** A line under the icon. */
internal fun lineMark(size: Size): Rect {
    val u = size.minDimension / UNITS
    return Rect(Offset((size.width - 28 * u) / 2, size.height - 7 * u), Size(28 * u, 5 * u))
}

/** A small light under the icon: shorter and thinner while it isn't [lit]. */
internal fun lightMark(size: Size, lit: Boolean): Rect {
    val u = size.minDimension / UNITS
    val w = if (lit) 40 * u else 20 * u
    val h = if (lit) 6 * u else 4 * u
    return Rect(Offset((size.width - w) / 2, size.height - 5 * u - h / 2), Size(w, h))
}

/** On a shelf the light stands at its front edge, pointing up at the icon. */
private fun Modifier.shelfLight(color: Color): Modifier = drawWithCache {
    val u = size.minDimension / UNITS
    val top = size.height - 11 * u
    val path = Path().apply {
        moveTo(size.width / 2, top)
        lineTo(size.width / 2 + 11 * u, size.height)
        lineTo(size.width / 2 - 11 * u, size.height)
        close()
    }
    // Over the mirror image, which reaches down to there.
    onDrawWithContent {
        drawContent()
        drawPath(path, color)
    }
}

private fun DrawScope.drawBar(color: Color, at: Rect) =
    drawRoundRect(color, at.topLeft, at.size, CornerRadius(at.minDimension / 2))

/** The marks' measures are for a button of 76 dp, and grow with it. */
private const val UNITS = 76f
