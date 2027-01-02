package net.prototux.aare.ui.layout

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import net.prototux.aare.R
import net.prototux.aare.ui.car.DASH_CORNER_ROUND
import net.prototux.aare.ui.car.DEFAULT_MIN_SIZES
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.DividerBounds
import net.prototux.aare.ui.car.DividerId
import net.prototux.aare.ui.car.DividerLayout
import net.prototux.aare.ui.car.DividerOrientation
import net.prototux.aare.ui.car.SplitAxis
import net.prototux.aare.ui.car.cardInset
import net.prototux.aare.ui.car.cardTakesColor
import net.prototux.aare.ui.car.dashCardIcon
import net.prototux.aare.ui.car.dividerBounds
import net.prototux.aare.ui.car.layoutGeometry
import net.prototux.aare.ui.car.leaves
import net.prototux.aare.ui.car.moveDivider
import net.prototux.aare.ui.car.padded
import net.prototux.aare.ui.car.readableOn
import net.prototux.aare.ui.car.rememberCardImage
import net.prototux.aare.ui.car.resolveCardCorner
import net.prototux.aare.ui.car.resolveCardImage
import net.prototux.aare.ui.car.resolveCardTint
import net.prototux.aare.ui.car.shrinksWhenEmpty
import net.prototux.aare.ui.car.validCardImageId

/** The space between the preview's frame and its cards. */
private const val CANVAS_MARGIN_DP = 6f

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
    val density = LocalDensity.current.density
    val onTapLatest by rememberUpdatedState(onTapLeaf)
    val onDragSwapLatest by rememberUpdatedState(onDragSwap)
    val onCommitDividerLatest by rememberUpdatedState(onCommitDivider)

    var draggingDivider by remember { mutableStateOf<DividerLayout?>(null) }
    var draggingDividerDeltaCarDp by remember { mutableFloatStateOf(0f) }

    var draggingLeafId by remember { mutableStateOf<String?>(null) }
    var hoverLeafId by remember { mutableStateOf<String?>(null) }
    // The dragged card follows the finger: where the long-press started in it, and how far it moved since (px).
    var dragStart by remember { mutableStateOf(Offset.Zero) }
    var dragMoved by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val fit = remember(contentWidthDp, contentHeightDp, marginDp, maxWidth) {
            // The frame's margin comes off the room the cards get.
            fitCanvasScale(contentWidthDp + 2 * marginDp, contentHeightDp + 2 * marginDp, maxWidth.value - 2 * CANVAS_MARGIN_DP, maxCanvasHeightDp = 360f)
        }
        val geometry = remember(tree, contentWidthDp, contentHeightDp, gapDp) {
            layoutGeometry(tree, contentWidthDp, contentHeightDp, gapDp)
        }
        // While a divider is dragged the cards resize with it (the tree itself changes on release).
        val shownGeometry = draggingDivider?.let { div ->
            layoutGeometry(
                moveDivider(tree, div.id, draggingDividerDeltaCarDp, contentWidthDp, contentHeightDp, gapDp, DEFAULT_MIN_SIZES, snap = false),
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
                val leaf = leafLayout.leaf
                val rect = leafLayout.rect
                val isSelected = leaf.id == selectedLeafId
                val isDragging = leaf.id == draggingLeafId

                val isDropTarget = hoverLeafId == leaf.id || dropHint?.first == leaf.id
                val takesColor = cardTakesColor(leaf.cardId)
                val ownImage = rememberCardImage(resolveCardImage(leaf.imageId, layoutImageId)?.takeIf { takesColor })
                // As the car: see resolveCardTint.
                val ownColor = if (!takesColor) null else
                    resolveCardTint(leaf.colorArgb, layoutColorArgb, ownImage = leaf.imageId?.let(::validCardImageId) == true, hasImage = ownImage != null)
                val ownText = if (!isDragging && !isDropTarget) ownColor?.let(::readableOn) else null
                val picture = ownImage?.takeIf { !isDragging && !isDropTarget }
                val containerColor = when {
                    isDragging -> MaterialTheme.colorScheme.tertiaryContainer
                    isDropTarget -> MaterialTheme.colorScheme.primaryContainer
                    picture != null -> Color.Transparent
                    ownColor != null -> ownColor
                    isSelected -> MaterialTheme.colorScheme.secondaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                }
                // Every card outlined, so the grid (and where each split runs) is easy to see.
                val border = when {
                    isDragging -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                    isDropTarget -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    isSelected && ownColor != null -> BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
                    isSelected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    // The card's own line, as on the car (selected, the editor's outline shows instead).
                    leaf.borderArgb != null && leaf.borderDp > 0 -> BorderStroke(maxOf(1.dp, (leaf.borderDp * scale).dp), Color(leaf.borderArgb))
                    else -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                }

                val slotW = (rect.width * scale).dp
                val slotH = (rect.height * scale).dp
                val card = rect.padded(leaf.padDp)
                val tileW = (card.width * scale).dp
                val tileH = (card.height * scale).dp
                val corner = resolveCardCorner(leaf.cornerDp, layoutCornerDp)
                val inset = cardInset(corner, card.width, card.height) * scale
                val pad = maxOf(4.dp, inset)
                val showLabel = phoneCanvasTileShowsLabel(tileW.value, tileH.value, pad.value)
                val slotBorder = when {
                    leaf.padDp <= 0 -> null
                    isDragging -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                    isDropTarget || isSelected -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                    else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                }

                // Slot container keeps tap/drag hit area and (when padded) shows the slot/selection outline.
                Box(
                    modifier = Modifier
                        .offset(x = (rect.left * scale).dp, y = (rect.top * scale).dp)
                        .size(slotW, slotH)
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            if (isDragging) {
                                translationX = dragMoved.x
                                translationY = dragMoved.y
                                scaleX = 1.04f
                                scaleY = 1.04f
                                alpha = 0.85f
                                shadowElevation = 12f
                            }
                        }
                        .let { if (slotBorder != null) it.border(slotBorder, RoundedCornerShape(4.dp)) else it }
                        .pointerInput(leaf.id, scale, geometry) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { startOffset ->
                                    draggingLeafId = leaf.id
                                    hoverLeafId = null
                                    dragStart = startOffset
                                    dragMoved = Offset.Zero
                                },
                                onDragEnd = {
                                    val target = hoverLeafId
                                    draggingLeafId = null
                                    hoverLeafId = null
                                    if (target != null && target != leaf.id) {
                                        onDragSwapLatest(leaf.id, target)
                                    }
                                },
                                onDragCancel = {
                                    draggingLeafId = null
                                    hoverLeafId = null
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    // From the start point and the total movement: the card moves under the finger,
                                    // so the pointer's position inside it stays put.
                                    dragMoved += amount
                                    val carX = rect.left + (dragStart.x + dragMoved.x) / density / scale
                                    val carY = rect.top + (dragStart.y + dragMoved.y) / density / scale
                                    hoverLeafId = leafAtPoint(geometry, carX, carY)?.id?.takeIf { it != leaf.id }
                                },
                            )
                        }
                        .clickable { onTapLatest(leaf.id) },
                ) {
                Surface(
                    shape = phoneCardShape(corner, LocalThemeCorner.current, scale),
                    color = containerColor,
                    border = border,
                    modifier = Modifier
                        .offset(x = ((card.left - rect.left) * scale).dp, y = ((card.top - rect.top) * scale).dp)
                        .size(tileW, tileH),
                ) {
                    val selectedVeil = if (isSelected && !isDragging && !isDropTarget && ownColor != null) {
                        Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                    } else Modifier
                    Box(
                        Modifier
                            .fillMaxSize()
                            .let { if (picture != null) it.paint(BitmapPainter(picture), contentScale = ContentScale.Crop) else it }
                            .let { if (picture != null && ownColor != null) it.background(ownColor) else it }
                            .then(selectedVeil),
                    ) {
                        // Clear of round corners, as on the car (whose themes' corners need nothing more).
                        Column(
                            Modifier.fillMaxSize().padding(pad),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                dashCardIcon(leaf.cardId),
                                contentDescription = slotLabel(leaf),
                                tint = ownText ?: if (isSelected || isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(if (tileH < 44.dp) 16.dp else 22.dp),
                            )
                            if (showLabel) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    // A shared slot: its first card and how many more, as a tile is narrow.
                                    if (leaf.more.isEmpty()) cardLabel(leaf.cardId) else "${cardLabel(leaf.cardId)} +${leaf.more.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ownText ?: Color.Unspecified,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (leaf.hideWhenEmpty) {
                            Icon(
                                Icons.Rounded.VisibilityOff,
                                contentDescription = stringResource(if (leaf.shrinksWhenEmpty) R.string.dash_layout_shrinks_empty else R.string.dash_layout_hides_empty),
                                tint = ownText ?: MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = maxOf(3.dp, inset * 0.6f), end = maxOf(3.dp, inset))
                                    .size(14.dp),
                            )
                        }
                    }
                }
                }
              }
            }

            // 1b. Where a tray card would go: a bar along that side of the card under it.
            dropHint?.let { (leafId, side) ->
                shownGeometry.rectOf(leafId)?.let { r ->
                    val bar = 6f
                    val x = (if (side == AddSide.RIGHT) r.right * scale - bar else r.left * scale)
                    val y = (if (side == AddSide.BELOW) r.bottom * scale - bar else r.top * scale)
                    val w = if (side == AddSide.LEFT || side == AddSide.RIGHT) bar else r.width * scale
                    val h = if (side == AddSide.ABOVE || side == AddSide.BELOW) bar else r.height * scale
                    Box(Modifier.offset(x = x.dp, y = y.dp).size(w.dp, h.dp).zIndex(1f).clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.primary))
                }
            }

            // 2. Draggable divider handles (expanded touch strip so scaled gutters stay easy to grab)
            val minHitDp = 24f
            geometry.dividers.forEach { div ->
                val verticalBar = div.orientation == DividerOrientation.VERTICAL
                val scaledLeft = div.rect.left * scale
                val scaledTop = div.rect.top * scale
                val scaledW = div.rect.width * scale
                val scaledH = div.rect.height * scale

                val hitW = if (verticalBar) maxOf(scaledW, minHitDp) else scaledW
                val hitH = if (verticalBar) scaledH else maxOf(scaledH, minHitDp)
                val hitLeft = if (verticalBar) {
                    (scaledLeft + scaledW / 2f - hitW / 2f).coerceIn(0f, (contentWidthDp * fit.scale - hitW).coerceAtLeast(0f))
                } else {
                    scaledLeft
                }
                val hitTop = if (verticalBar) {
                    scaledTop
                } else {
                    (scaledTop + scaledH / 2f - hitH / 2f).coerceIn(0f, (contentHeightDp * fit.scale - hitH).coerceAtLeast(0f))
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(x = hitLeft.dp, y = hitTop.dp)
                        .size(hitW.dp, hitH.dp)
                        .pointerInput(div.id, scale, tree, contentWidthDp, contentHeightDp, gapDp) {
                            var bounds: DividerBounds? = null
                            var rawDeltaCarDp = 0f
                            detectDragGestures(
                                onDragStart = {
                                    bounds = dividerBounds(
                                        tree, div.id, contentWidthDp, contentHeightDp, gapDp, DEFAULT_MIN_SIZES,
                                    )
                                    rawDeltaCarDp = 0f
                                    draggingDivider = div
                                    draggingDividerDeltaCarDp = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val deltaPx = if (div.splitAxis == SplitAxis.HORIZONTAL) dragAmount.x else dragAmount.y
                                    rawDeltaCarDp += deltaPx / density / scale
                                    draggingDividerDeltaCarDp = bounds?.clampDelta(rawDeltaCarDp) ?: 0f
                                },
                                onDragEnd = {
                                    val finalRaw = rawDeltaCarDp
                                    draggingDivider = null
                                    draggingDividerDeltaCarDp = 0f
                                    if (bounds != null) onCommitDividerLatest(div.id, finalRaw)
                                },
                                onDragCancel = {
                                    draggingDivider = null
                                    draggingDividerDeltaCarDp = 0f
                                },
                            )
                        },
                ) {
                    val active = draggingDivider?.id == div.id
                    val pillW = if (verticalBar) 4.dp else minOf(28.dp, (hitW * 0.5f).dp)
                    val pillH = if (verticalBar) minOf(28.dp, (hitH * 0.5f).dp) else 4.dp
                    Box(
                        Modifier
                            .size(pillW, pillH)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                            ),
                    )
                }
            }

            // 3. Live clamped overlay bar while dragging a divider (tree commits on release only)
            draggingDivider?.let { div ->
                val verticalBar = div.orientation == DividerOrientation.VERTICAL
                val shift = draggingDividerDeltaCarDp * scale
                val barX = if (verticalBar) div.rect.left * scale + shift else div.rect.left * scale
                val barY = if (verticalBar) div.rect.top * scale else div.rect.top * scale + shift
                val barW = if (verticalBar) maxOf(div.rect.width * scale, 4f) else div.rect.width * scale
                val barH = if (verticalBar) div.rect.height * scale else maxOf(div.rect.height * scale, 4f)
                Box(
                    Modifier
                        .offset(x = barX.dp, y = barY.dp)
                        .size(barW.dp, barH.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                )
            }
        }
        }
    }
}

/** A card's shape on the phone's canvas, drawn [scale] times the car's size; null: the theme's corners ([themeDp]). */
private fun phoneCardShape(cornerDp: Int?, themeDp: Float, scale: Float) = when {
    cornerDp != null && cornerDp >= DASH_CORNER_ROUND -> RoundedCornerShape(50)
    else -> RoundedCornerShape(((cornerDp?.toFloat() ?: themeDp) * scale).dp)
}
