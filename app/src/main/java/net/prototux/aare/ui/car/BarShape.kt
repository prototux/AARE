package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.BarForm
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.MapLook
import net.prototux.aare.ui.theme.Surface

/** The edge of the screen a bar is at. */
internal enum class BarEdge { START, END, BOTTOM }

/** What a bar keeps free, in the size it has as a plain strip. */
@Immutable
internal data class BarInsets(
    /** Between the bar and the edge of the screen; under a shelf its front. */
    val edge: Dp = 0.dp,
    /** At either end: beyond a pill, or where a shelf runs back. */
    val ends: Dp = 0.dp,
    /** Inside it, before the clock and the status at their end. */
    val status: Dp,
    /** Inside it, before the buttons at theirs. */
    val buttons: Dp,
) {
    /** All of it along the bar. */
    val length: Dp get() = ends * 2 + status + buttons
}

/**
 * How a bar is drawn where it is: its [form], the plain strip where another has no room, at [edge],
 * and what it keeps free. [shorter]: how much less room that leaves for what's in it than a strip.
 */
@Immutable
internal data class BarShape(val form: BarForm, val edge: BarEdge, val insets: BarInsets, val shorter: Dp)

/** A pill's distance from the edges of the screen. */
private val PILL_GAP = 12.dp
/** Kept between a pill's round end and the clock, which is wide for it; more would cost a 600 dp screen its Settings button. */
private val PILL_CLOCK = 8.dp
private val SHELF_FRONT = 8.dp
/** Less room than this beside a button leaves none for a margin or a shelf's front (the compact bar has 4 dp). */
private val LEAST_SPARE = 3.5.dp

/**
 * The form a theme [wanted] for a bar at [edge], [length] long and [thickness] across, whose buttons
 * are [touch] large. A shelf only runs along the bottom; neither it nor a pill shrinks a button, so
 * a bar with no room to spare around them stays a strip. [strip]: a strip's own padding at each end,
 * and [counted]: what the rules for what fits take off for both.
 */
internal fun barShape(wanted: BarForm, edge: BarEdge, length: Dp, thickness: Dp, touch: Dp, strip: Dp, counted: Dp = strip * 2): BarShape {
    val spare = thickness - touch
    val form = when {
        spare < LEAST_SPARE -> BarForm.STRIP
        wanted == BarForm.SHELF && edge != BarEdge.BOTTOM -> BarForm.STRIP
        else -> wanted
    }
    val insets = when (form) {
        BarForm.STRIP -> BarInsets(status = strip, buttons = strip)
        BarForm.PILL -> {
            val gap = minOf(PILL_GAP, spare)
            // As far from the end as from the sides: the round button there follows the round end.
            val around = (spare - gap) / 2
            BarInsets(edge = gap, ends = PILL_GAP, status = if (edge == BarEdge.BOTTOM) 6.dp else PILL_CLOCK, buttons = around)
        }
        BarForm.SHELF -> BarInsets(edge = minOf(SHELF_FRONT, spare), ends = minOf(54.dp, length * 0.042f), status = 10.dp, buttons = 10.dp)
    }
    return BarShape(form, edge, insets, shorter = if (form == BarForm.STRIP) 0.dp else maxOf(0.dp, insets.length - counted))
}

/**
 * The bar itself, [thickness] across from edge to edge of the screen, as its [shape] draws it, and the
 * padding for what goes in: around a pill and above a shelf everything stays transparent. [strip]: how a
 * plain one is painted. [statusFirst]: the clock's end is the top or the start. [overContent]: the
 * screen's content, a map even, goes on under it.
 */
@Composable
internal fun Modifier.bar(shape: BarShape, thickness: Dp, statusFirst: Boolean, overContent: Boolean, strip: Modifier): Modifier {
    val insets = shape.insets
    val bottom = shape.edge == BarEdge.BOTTOM
    val across = if (bottom) fillMaxWidth().height(thickness) else fillMaxHeight().width(thickness)
    val painted = when (shape.form) {
        BarForm.STRIP -> across.then(strip).then(innerLine(shape.edge))
        BarForm.PILL -> across.padding(
            start = when (shape.edge) { BarEdge.START -> insets.edge; BarEdge.END -> 0.dp; BarEdge.BOTTOM -> insets.ends },
            end = when (shape.edge) { BarEdge.START -> 0.dp; BarEdge.END -> insets.edge; BarEdge.BOTTOM -> insets.ends },
            top = if (bottom) 0.dp else insets.ends,
            bottom = if (bottom) insets.edge else insets.ends,
        ).then(pillSurface(overContent))
        BarForm.SHELF -> across.then(shelfSurface(back = insets.ends, front = insets.edge)).padding(start = insets.ends, end = insets.ends, bottom = insets.edge)
    }
    val first = if (statusFirst) insets.status else insets.buttons
    val last = if (statusFirst) insets.buttons else insets.status
    // Taps between its buttons are not for a map under it.
    return painted.pointerInput(Unit) {}.then(if (bottom) Modifier.padding(start = first, end = last) else Modifier.padding(top = first, bottom = last))
}

/** The theme's line between a plain bar and the content. */
@Composable
private fun innerLine(edge: BarEdge): Modifier {
    val line = LocalCarSkin.current.bar.line
    if (line <= 0.dp) return Modifier
    val color = MaterialTheme.colorScheme.outline
    return Modifier.drawBehind {
        val w = line.toPx()
        if (edge == BarEdge.BOTTOM) drawRect(color, size = Size(size.width, w))
        // The content is towards the end of a bar at the start.
        else drawRect(color, Offset(if ((edge == BarEdge.START) == (layoutDirection == LayoutDirection.Ltr)) size.width - w else 0f, 0f), Size(w, size.height))
    }
}

/** Whether the theme's content goes on under the bar, or the bar was brought back over it. */
@Composable
internal fun barOverContent(state: CarUiState): Boolean = state.barHideable || LocalCarSkin.current.map == MapLook.EDGES

@Composable
private fun pillSurface(overContent: Boolean): Modifier {
    val scheme = MaterialTheme.colorScheme
    val theme = LocalCarTheme.current
    val card = LocalCarSkin.current.card
    val shape = RoundedCornerShape(percent = 50)
    val glass = card.surface == Surface.GLASS
    val night = scheme == theme.night
    val behind = (if (night) theme.nightBackdrop else theme.dayBackdrop).firstOrNull() ?: scheme.background
    val painted = Modifier.background(floatingBarColor(scheme.surfaceContainerLowest, scheme.surfaceContainer, behind, glass, overContent), shape)
    return when {
        card.line > 0.dp && !glass -> painted.border(card.line, SolidColor(scheme.outline), shape)
        glass -> painted.border(1.5.dp, glassEdge(scheme.surface.luminance() < 0.5f), shape)
        // By day a light bar would end nowhere on a light map.
        !night -> painted.border(1.dp, SolidColor(scheme.onSurface.copy(alpha = 0.12f)), shape)
        else -> painted
    }
}

/** The light along the edge of a pane of glass. */
private fun glassEdge(dark: Boolean): Brush = Brush.linearGradient(
    0f to Color.White.copy(alpha = if (dark) 0.48f else 1f),
    0.5f to Color.White.copy(alpha = if (dark) 0.08f else 0.5f),
    1f to Color.White.copy(alpha = if (dark) 0.24f else 0.9f),
)

/**
 * The colour of a bar that floats: the theme's for its bar ([own]), or for its cards ([card]) where a
 * strip lets the background through. Solid, as it can lie over a light map at night and a dark one
 * by day; of glass a little of what's [behind] shows, no more than keeps the text readable.
 */
internal fun floatingBarColor(own: Color, card: Color, behind: Color, glass: Boolean, overContent: Boolean): Color {
    val color = if (own.alpha > 0.1f) own else card
    val solid = color.compositeOver(behind.copy(alpha = 1f))
    return when {
        !glass -> solid
        overContent -> solid.copy(alpha = GLASS_ALPHA)
        else -> color.copy(alpha = minOf(color.alpha, GLASS_ALPHA))
    }
}

private const val GLASS_ALPHA = 0.8f
