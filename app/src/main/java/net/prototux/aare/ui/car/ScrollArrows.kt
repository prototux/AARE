package net.prototux.aare.ui.car

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.prototux.aare.R
import net.prototux.aare.ui.theme.LocalCarDimens

/** Where the thumb starts on the track and how long it is, both as parts of it, for [visibleRows] from [firstRow] of [totalRows]. */
internal fun scrollThumb(firstRow: Float, visibleRows: Float, totalRows: Int): Pair<Float, Float> {
    if (totalRows <= 0) return 0f to 1f
    val size = (visibleRows / totalRows).coerceIn(0.1f, 1f)
    return (firstRow / totalRows).coerceIn(0f, 1f - size) to size
}

/** Up and down with a track between them, scrolling by a screen; nothing when everything fits. */
@Composable
internal fun ScrollArrows(state: LazyGridState, columns: Int, dividerAfterFirst: Boolean, apps: Int) {
    val scrolls by remember(state) { derivedStateOf { state.canScrollForward || state.canScrollBackward } }
    if (!scrolls) return
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    fun page(direction: Int) {
        val info = state.layoutInfo
        scope.launch { state.animateScrollBy(direction * (info.viewportEndOffset - info.viewportStartOffset - info.beforeContentPadding - info.afterContentPadding).toFloat()) }
    }
    Column(Modifier.width(LocalCarDimens.current.touchTarget).fillMaxHeight().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Arrow(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.common_up)) { page(-1) }
        // Read while drawing: scrolling redraws the track without composing anything again.
        Canvas(Modifier.weight(1f).width(6.dp)) {
            val cell = state.layoutInfo.visibleItemsInfo.firstOrNull { !(dividerAfterFirst && it.index == columns) }
            val row = (cell?.size?.height ?: 0) + state.layoutInfo.mainAxisItemSpacing
            val first = state.firstVisibleItemIndex.let { if (dividerAfterFirst && it > columns) it - 1 else it } / columns
            val part = if (row > 0) state.firstVisibleItemScrollOffset.toFloat() / row else 0f
            val visible = if (row > 0) (state.layoutInfo.viewportSize.height.toFloat() / row) else 1f
            val (start, length) = scrollThumb(first + part, visible, (apps + columns - 1) / columns)
            val round = CornerRadius(size.width / 2)
            drawRoundRect(scheme.onSurface.copy(alpha = 0.18f), cornerRadius = round)
            drawRoundRect(scheme.onSurface.copy(alpha = 0.7f), Offset(0f, start * size.height), Size(size.width, length * size.height), round)
        }
        Arrow(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.common_down)) { page(1) }
    }
}

/** Stays focusable at the ends, so the knob isn't left nowhere. */
@Composable
private fun Arrow(icon: ImageVector, label: String, onClick: () -> Unit) {
    val d = LocalCarDimens.current
    Box(Modifier.size(d.touchTarget).clip(CircleShape).carClickable(CircleShape, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(d.iconSize))
    }
}
