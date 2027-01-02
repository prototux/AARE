package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import net.prototux.aare.R
import net.prototux.aare.ui.theme.LocalCarDimens

/** An app needs this much to be used beside cards; with less it has the whole width. */
private const val APP_MIN_WIDTH_DP = 400f
private const val APP_MIN_HEIGHT_DP = 200f

/** Where the open app goes, and each card beside it. */
internal data class AppPlaces(val app: DashRect, val cards: List<LeafLayout>)

/**
 * The places [layout] gives the open app (its map's) and the cards beside it, in an area of [widthDp] x [heightDp]: the
 * app up to the edges, the cards [gapDp] from them and from each other. The app alone without a [layout], without a
 * place for it there, or without room for both.
 */
internal fun appPlaces(layout: DashNode?, widthDp: Float, heightDp: Float, gapDp: Float, known: (String) -> Boolean): AppPlaces {
    val alone = AppPlaces(DashRect(0f, 0f, widthDp, heightDp), emptyList())
    val leaves = layoutGeometry(layout ?: return alone, widthDp, heightDp, gapDp).leaves
    val app = leaves.firstOrNull { it.leaf.cardId == DashCard.MAP.id }?.rect ?: return alone
    val cards = leaves.filter { it.leaf.cardId != DashCard.MAP.id && known(it.leaf.cardId) }.map { (leaf, r) ->
        val left = if (r.left < 1f) gapDp else r.left
        val top = if (r.top < 1f) gapDp else r.top
        val right = if (r.right > widthDp - 1f) widthDp - gapDp else r.right
        val bottom = if (r.bottom > heightDp - 1f) heightDp - gapDp else r.bottom
        LeafLayout(leaf, DashRect(left, top, right - left, bottom - top))
    }
    val room = app.width >= APP_MIN_WIDTH_DP && app.height >= APP_MIN_HEIGHT_DP && cards.all { (leaf, r) ->
        DEFAULT_MIN_SIZES.of(leaf.cardId).let { r.width >= it.minWidth && r.height >= it.minHeight }
    }
    return if (room) AppPlaces(app, cards) else alone
}

/**
 * The open app in the classic layout, with the cards of the theme's layout in use beside it. One call whether or not
 * there are any: switching from one layout to the other resizes the app, it doesn't start it again.
 */
@Composable
internal fun AppWithCards(
    app: CarAppEntry,
    state: CarUiState,
    actions: CarActions,
    appContent: @Composable (CarAppEntry, Modifier) -> Unit,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    modifier: Modifier,
) {
    val hasContent = rememberDashContent(state)
    val gap = LocalCarDimens.current.gutter.value
    BoxWithConstraints(modifier) {
        val layout = state.themeLayoutInUse()?.root
        val (w, h) = maxWidth.value to maxHeight.value
        val places = remember(layout, w, h, gap, state.faces) { appPlaces(layout, w, h, gap, state::knowsCard) }
        appContent(app, Modifier.snapTo(places.app))
        for ((leaf, rect) in places.cards) key(leaf.id) {
            CompositionLocalProvider(LocalDashFit provides true) {
                val place = Modifier.snapTo(rect)
                if (!hasContent(leaf.cardId)) EmptyCard(leaf.cardId, place)
                // Never the map itself: the navigation app may be the one that is open, and it has one surface.
                else DashSlot(leaf.cardId, primaryMap = false, state, actions, navMap, place, compact = rect.height < 140f)
            }
        }
    }
}

/**
 * The layout switch for a bar that has a place for it: the outline of the layout on the screen. Nothing while there is no
 * other one to switch to. [ratio]: the width of what the layouts share by its height.
 */
@Composable
internal fun LayoutSwitchButton(state: CarUiState, actions: CarActions, ratio: Float, size: Dp = LocalCarDimens.current.touchTarget) {
    if (!state.canPickDashLayout()) return
    val label = stringResource(R.string.rail_button_layouts)
    Box(Modifier.size(size).clip(CircleShape).carClickable(CircleShape) { state.layoutSwitchPressed(actions) }, contentAlignment = Alignment.Center) {
        DashLayoutIcon(state, ratio, LocalCarDimens.current.iconSize, MaterialTheme.colorScheme.onSurface, label)
    }
}
