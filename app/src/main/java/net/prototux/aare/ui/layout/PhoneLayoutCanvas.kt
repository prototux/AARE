package net.prototux.aare.ui.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.car.DEFAULT_MIN_SIZES
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.DividerId
import net.prototux.aare.ui.car.DividerLayout
import net.prototux.aare.ui.car.layoutGeometry
import net.prototux.aare.ui.car.leaves
import net.prototux.aare.ui.car.moveDivider

/** The space between the preview's frame and its cards. */
private const val CANVAS_MARGIN_DP = 6f

/** The card being dragged across the canvas. */
internal class CardDrag {
    var leafId by mutableStateOf<String?>(null)
    var hoverLeafId by mutableStateOf<String?>(null)
    // The dragged card follows the finger: where the long-press started in it, and how far it moved since (px).
    var start by mutableStateOf(Offset.Zero)
    var moved by mutableStateOf(Offset.Zero)
}

/** The divider being dragged, and how far so far (car dp). */
internal class DividerDrag {
    var divider by mutableStateOf<DividerLayout?>(null)
    var deltaCarDp by mutableFloatStateOf(0f)
}

@Composable
internal fun PhoneLayoutCanvas(
    tree: DashNode,
    /** The layout's corners ([NamedDashLayout.cornerDp]): each card is drawn with its shape. */
    layoutCornerDp: Int?,
    /** The layout's default card background ([NamedDashLayout.cardColorArgb]); null keeps the theme's. */
    layoutColorArgb: Int?,
    /** The layout's default card picture ([NamedDashLayout.cardImageId]); null means none. */
    layoutImageId: String?,
    /** The layout's gap between cards, and its margin, drawn around the cards inside the frame (car dp). */
    gapDp: Float,
    marginDp: Float,
    contentWidthDp: Float,
    contentHeightDp: Float,
    selectedLeafId: String?,
    /** A tray card dragged over a card: that card, and the side the new one would go. */
    dropHint: Pair<String, AddSide>?,
    onPlaced: (CanvasPlace) -> Unit,
    onTapLeaf: (String) -> Unit,
    onDragSwap: (fromId: String, toId: String) -> Unit,
    onCommitDivider: (DividerId, Float) -> Unit,
) {
    val onTapLatest by rememberUpdatedState(onTapLeaf)
    val onDragSwapLatest by rememberUpdatedState(onDragSwap)
    val onCommitDividerLatest by rememberUpdatedState(onCommitDivider)

    val dividerDrag = remember { DividerDrag() }
    val cardDrag = remember { CardDrag() }

    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val fit = remember(contentWidthDp, contentHeightDp, marginDp, maxWidth) {
            // The frame's margin comes off the room the cards get.
            fitCanvasScale(contentWidthDp + 2 * marginDp, contentHeightDp + 2 * marginDp, maxWidth.value - 2 * CANVAS_MARGIN_DP, maxCanvasHeightDp = 360f)
        }
        val geometry = remember(tree, contentWidthDp, contentHeightDp, gapDp) {
            layoutGeometry(tree, contentWidthDp, contentHeightDp, gapDp)
        }
        // While a divider is dragged the cards resize with it (the tree itself changes on release).
        val shownGeometry = dividerDrag.divider?.let { div ->
            layoutGeometry(
                moveDivider(tree, div.id, dividerDrag.deltaCarDp, contentWidthDp, contentHeightDp, gapDp, DEFAULT_MIN_SIZES, snap = false),
                contentWidthDp, contentHeightDp, gapDp,
            )
        } ?: geometry
        val scale = fit.scale

        // The frame, with a margin inside it so its rounded corners don't cut off the outer cards' outlines.
        Box(
            Modifier
                .size((fit.canvasWidthDp + 2 * CANVAS_MARGIN_DP).dp, (fit.canvasHeightDp + 2 * CANVAS_MARGIN_DP).dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                .padding(CANVAS_MARGIN_DP.dp)
                // The layout's margin, at the preview's scale.
                .padding((marginDp * fit.scale).dp),
        ) {
        Box(
            Modifier
                .size((contentWidthDp * fit.scale).dp, (contentHeightDp * fit.scale).dp)
                .onGloballyPositioned { onPlaced(CanvasPlace(it.positionInRoot(), scale)) },
        ) {
            // 1. Card tiles
            shownGeometry.leaves.forEach { leafLayout ->
                key(leafLayout.leaf.id) {
                    CanvasCard(
                        leafLayout = leafLayout,
                        geometry = geometry,
                        scale = scale,
                        layoutCornerDp = layoutCornerDp,
                        layoutColorArgb = layoutColorArgb,
                        layoutImageId = layoutImageId,
                        isSelected = leafLayout.leaf.id == selectedLeafId,
                        underTrayCard = dropHint?.first == leafLayout.leaf.id,
                        drag = cardDrag,
                        onTap = { onTapLatest(it) },
                        onDragSwap = { from, to -> onDragSwapLatest(from, to) },
                    )
                }
            }

            // 1b. Where a tray card would go: a bar along that side of the card under it.
            dropHint?.let { (leafId, side) -> shownGeometry.rectOf(leafId)?.let { DropBar(it, side, scale) } }

            // 2. Draggable divider handles (expanded touch strip so scaled gutters stay easy to grab)
            geometry.dividers.forEach { div ->
                DividerHandle(
                    div = div,
                    tree = tree,
                    contentWidthDp = contentWidthDp,
                    contentHeightDp = contentHeightDp,
                    gapDp = gapDp,
                    scale = scale,
                    drag = dividerDrag,
                    onCommit = { id, delta -> onCommitDividerLatest(id, delta) },
                )
            }

            // 3. Live clamped overlay bar while dragging a divider (tree commits on release only)
            DraggedDividerBar(dividerDrag, scale)
        }
        }
    }
}
