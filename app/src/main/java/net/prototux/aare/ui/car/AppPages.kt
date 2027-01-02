package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin

/** How many apps a page [heightDp] high has in a column: cells [cellDp] high with [gapDp] between them; at least one. */
internal fun pageRows(heightDp: Float, cellDp: Float, gapDp: Float): Int = ((heightDp + gapDp) / (cellDp + gapDp)).toInt().coerceAtLeast(1)

/** The pages [count] apps need, [perPage] on each; one even without apps. */
internal fun pageCount(count: Int, perPage: Int): Int = if (count <= 0 || perPage <= 0) 1 else (count + perPage - 1) / perPage

/**
 * The apps in pages ([AppsForm.PAGES][net.prototux.aare.ui.theme.AppsForm]): swipe, tap a dot, or turn the knob on
 * through the apps, which takes the page with it. Columns, tiles, the line under the first row and capitals are the
 * theme's. [icon] draws an app's picture at a size in dp, for a shell with icons of its own (the dock's home).
 */
@Composable
internal fun AppPages(
    apps: List<CarAppEntry>,
    onOpen: (CarAppEntry) -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (CarAppEntry, Int) -> Unit = { app, size -> AppIcon(app, size) },
) {
    val look = LocalCarSkin.current.apps
    val touch = LocalCarDimens.current.touchTarget
    val fontScale = LocalDensity.current.fontScale
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier) {
        val grid = appGrid(look.columns, maxWidth.value, maxHeight.value, touch.value, fontScale)
        val dots = touch.value
        val rows = pageRows(maxHeight.value - dots - GRID_PADDING, appCellHeightDp(grid.iconDp, fontScale), GRID_GAP)
        val perPage = grid.columns * rows
        val pages = pageCount(apps.size, perPage)
        val pager = rememberPagerState { pages }
        Column(Modifier.fillMaxSize()) {
            if (apps.isEmpty()) NoApps(Modifier.weight(1f).fillMaxWidth())
            // All pages composed, so the knob's next app is there to go to: few enough of them.
            else HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = pages - 1) { page ->
                Column(
                    Modifier.fillMaxSize().padding(start = GRID_PADDING.dp, end = GRID_PADDING.dp, top = GRID_PADDING.dp),
                    verticalArrangement = Arrangement.spacedBy(GRID_GAP.dp),
                ) {
                    apps.drop(page * perPage).take(perPage).chunked(grid.columns).forEachIndexed { i, row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GRID_GAP.dp)) {
                            row.forEach { app -> AppCell(app, grid.iconDp, look.tiles, icon, Modifier.weight(1f)) { onOpen(app) } }
                            repeat(grid.columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                        if (look.firstRow && page == 0 && i == 0) FirstRowLine()
                    }
                }
            }
            if (pages > 1) {
                Row(Modifier.fillMaxWidth().height(touch), horizontalArrangement = Arrangement.Center) {
                    repeat(pages) { i ->
                        Box(
                            Modifier.size(touch).clip(CircleShape).carClickable(CircleShape) { scope.launch { pager.animateScrollToPage(i) } },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(12.dp).clip(CircleShape)
                                .background(if (i == pager.currentPage) scheme.onSurface else scheme.onSurface.copy(alpha = 0.35f)))
                        }
                    }
                }
            }
        }
    }
}
