package net.prototux.aare.ui.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import net.prototux.aare.ui.car.DEFAULT_MIN_SIZES
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.DashRect
import net.prototux.aare.ui.car.DividerBounds
import net.prototux.aare.ui.car.DividerId
import net.prototux.aare.ui.car.DividerLayout
import net.prototux.aare.ui.car.DividerOrientation
import net.prototux.aare.ui.car.SplitAxis
import net.prototux.aare.ui.car.dividerBounds

/** A bar along [side] of the card at [r]: where a card dragged from the tray would go. */
@Composable
internal fun DropBar(r: DashRect, side: AddSide, scale: Float) {
    val bar = 6f
    val x = (if (side == AddSide.RIGHT) r.right * scale - bar else r.left * scale)
    val y = (if (side == AddSide.BELOW) r.bottom * scale - bar else r.top * scale)
    val w = if (side == AddSide.LEFT || side == AddSide.RIGHT) bar else r.width * scale
    val h = if (side == AddSide.ABOVE || side == AddSide.BELOW) bar else r.height * scale
    Box(Modifier.offset(x = x.dp, y = y.dp).size(w.dp, h.dp).zIndex(1f).clip(RoundedCornerShape(3.dp))
        .background(MaterialTheme.colorScheme.primary))
}

/** The handle that resizes the cards on both sides of [div]; [onCommit] on release, in car dp. */
@Composable
internal fun DividerHandle(
    div: DividerLayout,
    tree: DashNode,
    contentWidthDp: Float,
    contentHeightDp: Float,
    gapDp: Float,
    scale: Float,
    drag: DividerDrag,
    onCommit: (DividerId, Float) -> Unit,
) {
    val density = LocalDensity.current.density
    val minHitDp = 24f
    val verticalBar = div.orientation == DividerOrientation.VERTICAL
    val scaledLeft = div.rect.left * scale
    val scaledTop = div.rect.top * scale
    val scaledW = div.rect.width * scale
    val scaledH = div.rect.height * scale

    val hitW = if (verticalBar) maxOf(scaledW, minHitDp) else scaledW
    val hitH = if (verticalBar) scaledH else maxOf(scaledH, minHitDp)
    val hitLeft = if (verticalBar) {
        (scaledLeft + scaledW / 2f - hitW / 2f).coerceIn(0f, (contentWidthDp * scale - hitW).coerceAtLeast(0f))
    } else {
        scaledLeft
    }
    val hitTop = if (verticalBar) {
        scaledTop
    } else {
        (scaledTop + scaledH / 2f - hitH / 2f).coerceIn(0f, (contentHeightDp * scale - hitH).coerceAtLeast(0f))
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
                        drag.divider = div
                        drag.deltaCarDp = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val deltaPx = if (div.splitAxis == SplitAxis.HORIZONTAL) dragAmount.x else dragAmount.y
                        rawDeltaCarDp += deltaPx / density / scale
                        drag.deltaCarDp = bounds?.clampDelta(rawDeltaCarDp) ?: 0f
                    },
                    onDragEnd = {
                        val finalRaw = rawDeltaCarDp
                        drag.divider = null
                        drag.deltaCarDp = 0f
                        if (bounds != null) onCommit(div.id, finalRaw)
                    },
                    onDragCancel = {
                        drag.divider = null
                        drag.deltaCarDp = 0f
                    },
                )
            },
    ) {
        val active = drag.divider?.id == div.id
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

/** The dragged divider where it would be let go, within its limits. */
@Composable
internal fun DraggedDividerBar(drag: DividerDrag, scale: Float) {
    drag.divider?.let { div ->
        val verticalBar = div.orientation == DividerOrientation.VERTICAL
        val shift = drag.deltaCarDp * scale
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
