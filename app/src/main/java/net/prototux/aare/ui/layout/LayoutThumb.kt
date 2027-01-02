package net.prototux.aare.ui.layout

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.SplitAxis

/** A layout in small: where its cards are, the map and the music in their own colors. [ratio]: the dashboard's width by its height. */
@Composable
internal fun LayoutThumb(root: DashNode, ratio: Float, inUse: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val cards = remember(root) { cardRects(root) }
    val shape = RoundedCornerShape(10.dp)
    Canvas(
        modifier.width(84.dp).aspectRatio(ratio.coerceIn(1.2f, 2.6f)).clip(shape).background(scheme.surfaceContainerLowest)
            .border(if (inUse) 2.dp else 1.dp, if (inUse) scheme.primary else scheme.outlineVariant, shape).padding(5.dp),
    ) {
        val gap = 1.5.dp.toPx()
        for ((card, r) in cards) drawRoundRect(
            color(card, scheme.primary, scheme.tertiary, scheme.onSurfaceVariant),
            Offset(r.left * size.width + gap, r.top * size.height + gap),
            Size((r.width * size.width - gap * 2).coerceAtLeast(1f), (r.height * size.height - gap * 2).coerceAtLeast(1f)),
            CornerRadius(3.dp.toPx()),
        )
    }
}

private fun color(card: String, map: Color, media: Color, other: Color): Color = when (card) {
    "map" -> map.copy(alpha = 0.75f)
    "media" -> media.copy(alpha = 0.6f)
    else -> other.copy(alpha = 0.3f)
}

/** Each card slot of [node] by the card it starts with, as fractions of the whole. */
internal fun cardRects(node: DashNode, within: Rect = Rect(0f, 0f, 1f, 1f)): List<Pair<String, Rect>> = when (node) {
    is DashNode.Leaf -> listOf(node.cardId to within)
    is DashNode.Split -> {
        val total = node.weights.sum()
        var from = 0f
        node.children.flatMapIndexed { i, child ->
            val to = from + node.weights[i] / total
            val part = if (node.axis == SplitAxis.HORIZONTAL) Rect(within.left + from * within.width, within.top, within.left + to * within.width, within.bottom)
            else Rect(within.left, within.top + from * within.height, within.right, within.top + to * within.height)
            from = to
            cardRects(child, part)
        }
    }
}
