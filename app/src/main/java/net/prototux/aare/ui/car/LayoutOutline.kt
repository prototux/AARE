package net.prototux.aare.ui.car

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import net.prototux.aare.ui.theme.LayoutIconColors
import net.prototux.aare.ui.theme.LocalCarColors

/** One card of a layout's outline: the [map], or another one. [solid]: too small to have a hole. */
internal data class OutlineBox(val rect: Rect, val map: Boolean, val solid: Boolean = false) {
    /** What fills the box, in [colors]. */
    fun fill(colors: LayoutIconColors): Color = when {
        map -> colors.map
        solid -> colors.line
        else -> colors.card
    }
}

/**
 * [root] as an icon in a square of [size]: a box for each card, where the layout puts it, on a
 * dashboard [ratio] times as wide as it's high. The boxes are the middle of lines [line] thick.
 */
internal fun layoutOutline(root: DashNode, ratio: Float, size: Float, line: Float): List<OutlineBox> {
    // Flatter or narrower than this, cards above or beside each other would have no room for a hole.
    val shape = ratio.coerceIn(0.67f, 1.5f)
    val width = if (shape >= 1f) size else size * shape
    val height = if (shape >= 1f) size / shape else size
    val left = (size - width) / 2
    val top = (size - height) / 2
    // Neighbours share the gap between them: half a line each, so one line's width stays clear.
    val inset = line
    return layoutGeometry(root, width, height, 0f).leaves.map { l ->
        val r = Rect(
            left + l.rect.left + inset, top + l.rect.top + inset,
            left + maxOf(l.rect.left + l.rect.width - inset, l.rect.left + inset + 1f),
            top + maxOf(l.rect.top + l.rect.height - inset, l.rect.top + inset + 1f),
        )
        OutlineBox(r, map = l.leaf.cardId == DashCard.MAP.id, solid = minOf(r.width, r.height) < line * 2)
    }
}

/**
 * The layout the dashboard shows (or tries, with the shelf open) as an outline, drawn from the layout
 * itself so each has its own; the general icon before the dashboard was ever drawn. [ratio]: the
 * dashboard's width by its height. [colors]: by default the theme's own, or [tint].
 */
@Composable
internal fun DashLayoutIcon(
    state: CarUiState,
    ratio: Float,
    size: Dp,
    tint: Color,
    label: String?,
    colors: LayoutIconColors = LocalCarColors.current.layoutIcon ?: LayoutIconColors.of(tint),
) {
    val root = state.dashLayoutOnScreen()
    if (root == null) {
        Icon(Icons.Rounded.Dashboard, label, Modifier.size(size), tint)
        return
    }
    val described = if (label == null) Modifier else Modifier.semantics { contentDescription = label; role = Role.Image }
    Canvas(Modifier.size(size).then(described)) {
        val line = this.size.width * LINE
        layoutOutline(root, ratio, this.size.width, line).forEach { box ->
            val r = box.rect
            // Small boxes with the corners of large ones would be dots.
            val corner = CornerRadius(minOf(line, minOf(r.width, r.height) * 0.25f))
            drawRoundRect(box.fill(colors), r.topLeft, r.size, corner)
            drawRoundRect(colors.line, r.topLeft, r.size, corner, style = Stroke(line))
        }
    }
}

/** The outline's line, by the icon's size: as heavy as the other icons' strokes. */
private const val LINE = 0.07f
