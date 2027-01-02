package net.prototux.aare.ui.layout

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import net.prototux.aare.R
import net.prototux.aare.ui.car.DEFAULT_GUTTER_DP
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.SplitAxis
import net.prototux.aare.ui.car.layoutGeometry

/** Where an added card goes beside the selected one: the split's axis, and whether it comes after it. */
internal enum class AddSide(val axis: SplitAxis, val after: Boolean, val label: Int, val icon: ImageVector) {
    LEFT(SplitAxis.HORIZONTAL, after = false, R.string.dash_layout_add_left, Icons.AutoMirrored.Rounded.ArrowBack),
    RIGHT(SplitAxis.HORIZONTAL, after = true, R.string.dash_layout_add_right, Icons.AutoMirrored.Rounded.ArrowForward),
    ABOVE(SplitAxis.VERTICAL, after = false, R.string.dash_layout_add_above, Icons.Rounded.ArrowUpward),
    BELOW(SplitAxis.VERTICAL, after = true, R.string.dash_layout_add_below, Icons.Rounded.ArrowDownward),
}

/** The canvas's top-left in the root (px) and its scale (canvas dp per car dp). */
internal data class CanvasPlace(val origin: Offset, val scale: Float)

/** The card under [position] (px in the root) and its nearest side, or null off the canvas. */
@Composable
internal fun dropTarget(tree: DashNode, contentW: Float, contentH: Float, gap: Float, place: CanvasPlace, position: Offset): Pair<String, AddSide>? {
    val density = LocalDensity.current.density
    return dropTargetAt(tree, contentW, contentH, place, position, density, gap)
}

internal fun dropTargetAt(tree: DashNode, contentW: Float, contentH: Float, place: CanvasPlace, position: Offset, density: Float, gap: Float = DEFAULT_GUTTER_DP): Pair<String, AddSide>? {
    if (place.scale <= 0f) return null
    val x = (position.x - place.origin.x) / density / place.scale
    val y = (position.y - place.origin.y) / density / place.scale
    val geometry = layoutGeometry(tree, contentW, contentH, gap)
    val leaf = leafAtPoint(geometry, x, y) ?: return null
    val r = geometry.rectOf(leaf.id) ?: return null
    return leaf.id to nearestSide(r.width, r.height, x - r.left, y - r.top)
}

/** The side of a [w] x [h] card closest to the point ([x], [y]) inside it, relative to its size. */
internal fun nearestSide(w: Float, h: Float, x: Float, y: Float): AddSide {
    val fx = if (w > 0f) x / w else 0.5f
    val fy = if (h > 0f) y / h else 0.5f
    return listOf(AddSide.LEFT to fx, AddSide.RIGHT to 1f - fx, AddSide.ABOVE to fy, AddSide.BELOW to 1f - fy).minBy { it.second }.first
}

internal data class TrayDrag(val cardId: String, val position: Offset)

/** A tray card dropped on [targetLeafId] (or tapped, with the selected card): [side] if the drop said, else ask. */
internal data class PendingDrop(val cardId: String, val targetLeafId: String, val side: AddSide?)
