package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.host.templates.LocalMapRoom
import net.prototux.aare.host.templates.MapRoom
import net.prototux.aare.ui.theme.LayoutScreen
import net.prototux.aare.ui.theme.LocalCarDimens

/** What the bar takes of the screen on each side of the dashboard, in px. */
internal data class StageInsets(val start: Int = 0, val top: Int = 0, val end: Int = 0, val bottom: Int = 0) {
    companion object {
        /** The bar's place on a screen of [whole] that leaves [width] x [height]: beside it ([barAtEnd]: after it), or under it. */
        fun of(whole: IntSize, width: Int, height: Int, barAtEnd: Boolean): StageInsets {
            val beside = (whole.width - width).coerceAtLeast(0)
            return StageInsets(start = if (barAtEnd) 0 else beside, end = if (barAtEnd) beside else 0, bottom = (whole.height - height).coerceAtLeast(0))
        }
    }
}

/** A navigation app's map on the whole screen, and what the dashboard's cards have to know to lie over it (`MapLook.EDGES`). */
internal class DashStage(
    val nav: CarAppEntry,
    /** The app is open, rather than the dashboard: the same picture, but keys and Back go to the app. */
    val appOpen: Boolean,
    val insets: StageInsets,
    val screen: LayoutScreen,
    /** Where the app list lies over it, while it is open (dp in the area beside the bar): the cards make room for what is left of the map. */
    val drawer: DashRect?,
    val map: @Composable (Modifier) -> Unit,
)

/** Lays the content out on the whole screen from its own place beside the bar: that stays what it is, for the knob's way from one to the other. */
internal fun Modifier.overWhole(insets: StageInsets, left: Int = 0, top: Int = 0, area: IntSize? = null): Modifier = layout { measurable, constraints ->
    val width = (area?.width ?: constraints.maxWidth) + insets.start + insets.end
    val height = (area?.height ?: constraints.maxHeight) + insets.top + insets.bottom
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeRelative(-insets.start - left, -insets.top - top) }
}

/** Keeps a touch beside a card's own buttons, or the bar's, from reaching the map under it. */
internal fun Modifier.holdsTouches(): Modifier = pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }

/** [place] (dp, from the start of the area the bar leaves) in px on the whole screen [width] px wide. */
internal fun onWhole(place: DashRect, insets: StageInsets, density: Float, width: Int, rtl: Boolean): Rect {
    val (left, w) = snapSpan(place.left, place.width, density)
    val (top, h) = snapSpan(place.top, place.height, density)
    val x = if (rtl) width - insets.start - left - w else insets.start + left
    return Rect(x.toFloat(), (insets.top + top).toFloat(), (x + w).toFloat(), (insets.top + top + h).toFloat())
}

/**
 * The map under the cards of [plan]. Its own place is the part they leave free, where the knob finds it; it is drawn on
 * the whole screen from there, so neither another layout nor opening the app changes the size of its surface.
 * [area]: the dashboard's, in px.
 */
@Composable
internal fun StageMap(stage: DashStage, plan: DashPlan, area: IntSize, actions: CarActions) {
    val place = plan.mapPlace ?: return
    val seen = plan.mapSeen ?: return
    val density = LocalDensity.current.density
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val insets = stage.insets
    // Only a message can lie over the free part: the other cards are beside it.
    val over = plan.geometry.leaves.firstOrNull { it.leaf.cardId == MESSAGE_SLOT }?.rect
    val drawer = stage.drawer
    val room = remember(place, seen, over, drawer, insets, area, density, rtl) {
        val width = area.width + insets.start + insets.end
        fun px(r: DashRect) = onWhole(r, insets, density, width, rtl)
        MapRoom(px(place), px(seen), listOfNotNull(over?.let { px(DashRect(it.left + plan.ox, it.top + plan.oy, it.width, it.height)) }, drawer?.let(::px)))
    }
    // Using the map opens its app, which changes nothing to see: Back and the wheel's keys then go to it.
    val use by rememberUpdatedState { if (!stage.appOpen && !plan.previewing) actions.openApp(stage.nav) }
    Box(
        Modifier.snapTo(place).rotaryArea()
            .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyUp && (e.key == Key.DirectionCenter || e.key == Key.Enter)) use(); false }
            .overWhole(insets, snapSpan(place.left, place.width, density).first, snapSpan(place.top, place.height, density).first, area)
            .onTouched { use() },
    ) { CompositionLocalProvider(LocalMapRoom provides room) { stage.map(Modifier.fillMaxSize()) } }
}

/** Where the cards' edge is while it is being moved, until it is let go. */
internal class CardsEdgeMove { var share by mutableStateOf<Float?>(null) }

/** How far the cards reach over the map on this car's screen, as last left; null: as the layout says. */
internal fun CarUiState.savedCardsShare(): Float? =
    headUnitKey?.let { dashLayouts.forHeadUnit(it).cardsPercent }?.takeIf { it > 0 }?.let { it / 100f }

/** Saves how far the cards reach over the map: in the user's own layout, or else for this car's screen. */
internal fun CarUiState.keepCardsShare(actions: CarActions, share: Float) {
    val own = dashLayoutInUse()?.takeIf { !isThemeLayoutId(it.id) }
    val key = (if (own != null) layoutKey else headUnitKey) ?: return
    val next = if (own != null) dashLayouts.setLayoutRoot(key, own.id, withCardShare(own.root, share)) else dashLayouts.setCardsPercent(key, Math.round(share * 100))
    if (next != dashLayouts) actions.saveDashLayouts(next.toJson())
}

/**
 * A handle on the edge between the map and the cards: drag it, or press the knob on it and turn. Parked only. The map's
 * surface stays as it is, so the cards follow at once.
 */
@Composable
internal fun BoxScope.CardsHandle(plan: DashPlan, width: Float, move: CardsEdgeMove, onKeep: (Float) -> Unit) {
    val edge = plan.edge ?: return
    val now by rememberUpdatedState(edge)
    val keep by rememberUpdatedState(onKeep)
    val density = LocalDensity.current.density
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val touch = LocalCarDimens.current.touchTarget
    val label = stringResource(R.string.dash_cards_width)
    // A drag starts from where the edge was then: its own share moves under it.
    val drag = remember { EdgeDrag() }
    fun letGo() { move.share?.let { keep(it) }; move.share = null; drag.from = null }
    Box(
        Modifier.align(Alignment.CenterStart).offset(x = (edge.x - HANDLE_WIDTH_DP / 2).dp).size(HANDLE_WIDTH_DP.dp, touch * 1.5f)
            .semantics { contentDescription = label }
            .carAdjustable(RoundedCornerShape(12.dp), onAdjustingChange = { if (!it) letGo() }) { step ->
                move.share = now.movedBy(step * CARD_SHARE_STEP * width, width)
            }.pointerInput(rtl, density) {
                detectDragGestures(
                    onDragStart = { drag.from = now; drag.dx = 0f },
                    onDrag = { change, by ->
                        change.consume()
                        drag.dx += (if (rtl) -by.x else by.x) / density
                        drag.from?.let { move.share = it.movedBy(drag.dx, width) }
                    },
                    onDragEnd = { letGo() },
                    onDragCancel = { move.share = null; drag.from = null },
                )
            },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.width(5.dp).height(touch).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))) }
}

private class EdgeDrag { var from: CardsEdge? = null; var dx = 0f }

/** As wide as the gap between the cards and a little of what is on each side: wider, it would take the map's and the cards' own touches. */
private const val HANDLE_WIDTH_DP = 36
