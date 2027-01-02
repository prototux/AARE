package net.prototux.aare.ui.layout

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import net.prototux.aare.R
import net.prototux.aare.ui.car.DASH_CORNER_ROUND
import net.prototux.aare.ui.car.DashGeometry
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.LeafLayout
import net.prototux.aare.ui.car.cardInset
import net.prototux.aare.ui.car.cardTakesColor
import net.prototux.aare.ui.car.dashCardIcon
import net.prototux.aare.ui.car.padded
import net.prototux.aare.ui.car.readableOn
import net.prototux.aare.ui.car.rememberCardImage
import net.prototux.aare.ui.car.resolveCardCorner
import net.prototux.aare.ui.car.resolveCardImage
import net.prototux.aare.ui.car.resolveCardTint
import net.prototux.aare.ui.car.shrinksWhenEmpty
import net.prototux.aare.ui.car.validCardImageId

/** One card of the canvas: tapped to select it, long-pressed and dragged onto another to swap them. */
@Composable
internal fun CanvasCard(
    leafLayout: LeafLayout,
    /** Where the cards are while none is dragged, to find the one under the finger. */
    geometry: DashGeometry,
    scale: Float,
    layoutCornerDp: Int?,
    layoutColorArgb: Int?,
    layoutImageId: String?,
    isSelected: Boolean,
    underTrayCard: Boolean,
    drag: CardDrag,
    onTap: (String) -> Unit,
    onDragSwap: (fromId: String, toId: String) -> Unit,
) {
    val density = LocalDensity.current.density
    val leaf = leafLayout.leaf
    val rect = leafLayout.rect
    val isDragging = leaf.id == drag.leafId
    val isDropTarget = drag.hoverLeafId == leaf.id || underTrayCard
    val look = cardLook(leaf, layoutColorArgb, layoutImageId, scale, isSelected, isDragging, isDropTarget)

    val slotW = (rect.width * scale).dp
    val slotH = (rect.height * scale).dp
    val card = rect.padded(leaf.padDp)
    val corner = resolveCardCorner(leaf.cornerDp, layoutCornerDp)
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
                    translationX = drag.moved.x
                    translationY = drag.moved.y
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
                        drag.leafId = leaf.id
                        drag.hoverLeafId = null
                        drag.start = startOffset
                        drag.moved = Offset.Zero
                    },
                    onDragEnd = {
                        val target = drag.hoverLeafId
                        drag.leafId = null
                        drag.hoverLeafId = null
                        if (target != null && target != leaf.id) {
                            onDragSwap(leaf.id, target)
                        }
                    },
                    onDragCancel = {
                        drag.leafId = null
                        drag.hoverLeafId = null
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        // From the start point and the total movement: the card moves under the finger,
                        // so the pointer's position inside it stays put.
                        drag.moved += amount
                        val carX = rect.left + (drag.start.x + drag.moved.x) / density / scale
                        val carY = rect.top + (drag.start.y + drag.moved.y) / density / scale
                        drag.hoverLeafId = leafAtPoint(geometry, carX, carY)?.id?.takeIf { it != leaf.id }
                    },
                )
            }
            .clickable { onTap(leaf.id) },
    ) {
        Surface(
            shape = phoneCardShape(corner, LocalThemeCorner.current, scale),
            color = look.containerColor,
            border = look.border,
            modifier = Modifier
                .offset(x = ((card.left - rect.left) * scale).dp, y = ((card.top - rect.top) * scale).dp)
                .size((card.width * scale).dp, (card.height * scale).dp),
        ) {
            val inset = cardInset(corner, card.width, card.height) * scale
            CardTile(leaf, look, card.width * scale, card.height * scale, inset, isSelected, isDragging, isDropTarget)
        }
    }
}

/** A canvas card's colours, outline and picture. */
private class CardLook(
    val containerColor: Color,
    val border: BorderStroke,
    /** The card's own background, and the text colour that reads on it. */
    val ownColor: Color?,
    val ownText: Color?,
    val picture: ImageBitmap?,
)

@Composable
private fun cardLook(
    leaf: DashNode.Leaf,
    layoutColorArgb: Int?,
    layoutImageId: String?,
    scale: Float,
    isSelected: Boolean,
    isDragging: Boolean,
    isDropTarget: Boolean,
): CardLook {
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
    return CardLook(containerColor, border, ownColor, ownText, picture)
}

/** What's inside a canvas card: its icon, its name where there's room, and the "hidden when empty" mark. */
@Composable
private fun CardTile(
    leaf: DashNode.Leaf,
    look: CardLook,
    widthDp: Float,
    heightDp: Float,
    inset: Dp,
    isSelected: Boolean,
    isDragging: Boolean,
    isDropTarget: Boolean,
) {
    val ownColor = look.ownColor
    val ownText = look.ownText
    val picture = look.picture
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
        val pad = maxOf(4.dp, inset)
        Column(
            Modifier.fillMaxSize().padding(pad),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                dashCardIcon(leaf.cardId),
                contentDescription = slotLabel(leaf),
                tint = ownText ?: if (isSelected || isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(if (heightDp < 44f) 16.dp else 22.dp),
            )
            if (phoneCanvasTileShowsLabel(widthDp, heightDp, pad.value)) {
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

/** A card's shape on the phone's canvas, drawn [scale] times the car's size; null: the theme's corners ([themeDp]). */
private fun phoneCardShape(cornerDp: Int?, themeDp: Float, scale: Float) = when {
    cornerDp != null && cornerDp >= DASH_CORNER_ROUND -> RoundedCornerShape(50)
    else -> RoundedCornerShape(((cornerDp?.toFloat() ?: themeDp) * scale).dp)
}
