package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.host.templates.titleText
import net.prototux.aare.ui.car.obd.themed
import net.prototux.aare.ui.theme.AppsLook
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin

internal const val GRID_PADDING = 24f
internal const val GRID_GAP = 16f
private const val ADAPTIVE_CELL = 150f
private const val NARROWEST_CELL = 120f
private const val SMALL_ICON = 80f
private const val BIG_ICON = 128f

internal data class AppGridSpec(val columns: Int, val iconDp: Int)

/** Whether the app list is more than the plain grid. */
internal fun customGrid(look: AppsLook): Boolean = look.columns > 0 || look.arrows || look.firstRow || look.tiles

/**
 * Columns and icon size on a list [widthDp] by [heightDp]. [wanted] 0: as many as the plain grid has, with its icons.
 * Else that many, fewer where an icon and its label wouldn't fit, and larger icons the more room each has.
 */
internal fun appGrid(wanted: Int, widthDp: Float, heightDp: Float, touchDp: Float, fontScale: Float): AppGridSpec {
    val inside = widthDp - 2 * GRID_PADDING
    fun cells(cell: Float) = ((inside + GRID_GAP) / (cell + GRID_GAP)).toInt().coerceAtLeast(1)
    if (wanted <= 0) return AppGridSpec(cells(ADAPTIVE_CELL), SMALL_ICON.toInt())
    val narrowest = maxOf(touchDp, NARROWEST_CELL * fontScale.coerceAtLeast(1f))
    val columns = wanted.coerceAtMost(AppsLook.MAX_COLUMNS).coerceAtMost(cells(narrowest))
    val cell = (inside - (columns - 1) * GRID_GAP) / columns
    val icon = minOf(cell * 0.6f, heightDp * 0.22f).coerceIn(SMALL_ICON, BIG_ICON)
    return AppGridSpec(columns, icon.toInt())
}

/** About how high an app's cell is: padding, icon, gap and one line of label. */
internal fun appCellHeightDp(iconDp: Int, fontScale: Float): Float = 24f + iconDp + 10f + 30f * fontScale

/** One app: its picture over its name. */
@Composable
internal fun AppCell(
    app: CarAppEntry,
    iconDp: Int,
    tile: Boolean,
    icon: @Composable (CarAppEntry, Int) -> Unit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    val surface = if (tile) Modifier.themed(shape, MaterialTheme.colorScheme.surfaceContainer) else Modifier.clip(shape)
    Column(
        modifier.then(surface).carClickable(shape, onClick = onClick).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon(app, iconDp)
        Spacer(Modifier.height(10.dp))
        Text(titleText(app.label, LocalCarSkin.current.capitals), style = MaterialTheme.typography.labelLarge, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

/** The line under the first row of apps. */
@Composable
internal fun FirstRowLine() {
    Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

@Composable
internal fun NoApps(modifier: Modifier = Modifier) {
    Box(modifier.padding(GRID_PADDING.dp)) {
        Text(stringResource(R.string.common_no_items), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The grid as a theme changes it: its columns, tiles, the line under the first row and arrows at the driver's side. */
@Composable
internal fun ThemedAppGrid(apps: List<CarAppEntry>, driverOnRight: Boolean, onOpen: (CarAppEntry) -> Unit, modifier: Modifier = Modifier) {
    val look = LocalCarSkin.current.apps
    val touch = LocalCarDimens.current.touchTarget
    val fontScale = LocalDensity.current.fontScale
    val state = rememberLazyGridState()
    BoxWithConstraints(modifier) {
        // With arrows their room is always counted, so the columns don't change as they come and go.
        val room = if (look.arrows) maxWidth - touch else maxWidth
        val grid = appGrid(look.columns, room.value, maxHeight.value, touch.value, fontScale)
        val line = look.firstRow && apps.size > grid.columns
        Row(Modifier.fillMaxSize()) {
            if (look.arrows && !driverOnRight) ScrollArrows(state, grid.columns, line, apps.size)
            if (apps.isEmpty()) NoApps(Modifier.weight(1f))
            else LazyVerticalGrid(
                columns = GridCells.Fixed(grid.columns),
                modifier = Modifier.weight(1f),
                state = state,
                contentPadding = PaddingValues(GRID_PADDING.dp),
                verticalArrangement = Arrangement.spacedBy(GRID_GAP.dp),
                horizontalArrangement = Arrangement.spacedBy(GRID_GAP.dp),
            ) {
                val first = if (line) apps.take(grid.columns) else apps
                items(first, key = { it.id }) { app -> AppCell(app, grid.iconDp, look.tiles, { a, s -> AppIcon(a, s) }) { onOpen(app) } }
                if (line) {
                    item(key = "first_row_line", span = { GridItemSpan(maxLineSpan) }) { FirstRowLine() }
                    items(apps.drop(grid.columns), key = { it.id }) { app ->
                        AppCell(app, grid.iconDp, look.tiles, { a, s -> AppIcon(a, s) }) { onOpen(app) }
                    }
                }
            }
            if (look.arrows && driverOnRight) ScrollArrows(state, grid.columns, line, apps.size)
        }
    }
}
