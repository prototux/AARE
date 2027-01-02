package net.prototux.aare.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarTouchScale

/** What the dashboard shows in its area, worked out before it is drawn. */
internal class DashPlan(
    /** The layout editor, while it is open. */
    val editor: DashEditor?,
    /** The layout shelf is open and tries a layout on the dashboard. */
    val previewing: Boolean,
    /** The automatic layout, also when another one is shown. */
    val automatic: DashNode,
    /** The layout shown, for its corners and background (null: automatic). */
    val shownLayout: NamedDashLayout?,
    val themeRadius: Dp,
    val tree: DashNode,
    val geometry: DashGeometry,
    /** How much smaller the cards are drawn to make room for the shelf (1: not at all). */
    val k: Float,
    /** Where the cards start, dp from the area's left and top. */
    val ox: Float,
    val oy: Float,
    val pad: Float,
    /** The leaf of the map card that shows the navigation app. */
    val primaryMap: String?,
    val fit: Boolean,
    val strip: Boolean,
    /** The cards taking turns in the last place. */
    val turns: List<String>,
    /** The leaf of the largest card. */
    val big: String?,
)

/**
 * Keeps this car's card area for the phone's layout editor, which draws at that size: the screen
 * minus the rail and margins ([w] x [h], dp).
 */
@Composable
internal fun RememberContentSize(state: CarUiState, actions: CarActions, key: HeadUnitKey?, w: Float, h: Float) {
    // Remembered at the car's own density, so only measured there: the rail and margins don't
    // scale with the density, so this area can't be scaled back from it. A layout with its
    // own density is drawn at that size scaled (contentSizeAt). Nothing measured yet: scaled, for a start.
    val drawnAt = state.densityDpi
    val carDpi = state.carDensityDpi
    if (key != null && !state.preview) LaunchedEffect(key, w.roundToInt(), h.roundToInt(), drawnAt, carDpi) {
        val atCarDensity = drawnAt <= 0 || carDpi <= 0 || drawnAt == carDpi
        if (!atCarDensity && state.dashLayouts.forHeadUnit(key).contentWidthDp > 0) return@LaunchedEffect
        val k = if (atCarDensity) 1f else drawnAt.toFloat() / carDpi
        val next = state.dashLayouts.rememberContentSize(key, (w * k).roundToInt(), (h * k).roundToInt(), carDpi)
        if (next !== state.dashLayouts) actions.saveDashLayouts(next.toJson())
    }
}

/** Resolves the layout for an area of [w] x [h] dp inside a margin of [pad]. [key]: whose layouts ([layoutKey]). */
@Composable
internal fun rememberDashPlan(
    state: CarUiState,
    actions: CarActions,
    key: HeadUnitKey?,
    w: Float,
    h: Float,
    pad: Float,
    gutter: Dp,
    hasContent: (String) -> Boolean,
    known: (String) -> Boolean,
): DashPlan {
    // The layout editor (opened from the car's settings) lays its controls over the same cards.
    // Its spacing: the layout's own gap and margin (see dashSpacing), the cards' room inside that margin.
    val editSpacing = if (state.editingLayout && key != null) state.dashLayouts.forHeadUnit(key).activeLayout
        .let { dashSpacing(it?.gapDp, it?.marginDp, gutter.value) } else null
    val editor = if (editSpacing != null && key != null)
        rememberDashEditor(state, actions, key, editSpacing.width(w), editSpacing.height(h), editSpacing.gapDp, hasContent) else null
    // The layout made in the layout editor, for this car or for every car, if any and it still fits, every card in
    // its place (one with nothing to show says so: the user put it there); otherwise
    // the automatic one: the screen's shape decides, the user's cards in order (Settings >
    // Dashboard), as many as there is room for, the first getting the big space.
    // With the layout shelf open, the layout tried there (see DashLayoutShelf).
    val previewing = editor == null && key != null && state.layoutPickerOpen
    val custom = if (previewing) state.layoutPreviewId != null else state.shownDashLayout != null
    val store = if (previewing) state.dashLayouts.selectLayout(key!!, state.layoutPreviewId) else state.dashLayouts
    val automatic = defaultDashLayout(w, h, gutter.value, state.dashboardCards.map { it.id }, hasContent, mapBig = state.dashboardMapBig)
    // A layout only tried isn't drawn at its own density yet: whether its cards have room is asked at that one.
    val (fitW, fitH) = if (previewing) contentSizeAt(w, h, state.densityDpi, store.forHeadUnit(key!!).activeLayout.let { it?.densityDpi ?: state.carDensityDpi.takeIf { dpi -> dpi > 0 } })
        else w to h
    val saved = if (editor != null || key == null || !custom) null
        else store.resolveLayout(key, fitW, fitH, gutter.value, DISPLAY_MIN_SIZES, state.dashboardCards.map { it.id }, hasContent, known,
            emptyPolicy = EmptyCardPolicy.PER_CARD, mapBig = state.dashboardMapBig)
    val resolved = editor?.tree ?: saved?.root ?: automatic
    val spacing = editSpacing ?: saved?.layoutId?.let { id -> store.forHeadUnit(key!!).layouts.firstOrNull { it.id == id } }
        ?.let { dashSpacing(it.gapDp, it.marginDp, gutter.value) } ?: dashSpacing(null, null, gutter.value)
    val cw = spacing.width(w)
    val ch = spacing.height(h)
    // The corners and background of the layout shown (null: the theme's), which each card can override.
    val shownLayout = if (editor != null) editor.active
        else saved?.layoutId?.let { id -> store.forHeadUnit(key!!).layouts.firstOrNull { it.id == id } }
    val themeRadius = LocalCarDimens.current.cardRadius
    // A card set to hide when empty that always shows a little (the phone, between calls) shrinks to a strip
    // instead. Not in the editor, which shows every card at its size.
    val minimized = if (editor != null) emptySet() else resolved.leaves()
        .filter { it.hideWhenEmpty && it.shrinksWhenEmpty && state.call == null }.mapTo(HashSet()) { it.id }
    val tree = minimizeLeaves(resolved, minimized, cw, ch, spacing.gapDp)
    // The shelf open: the dashboard is laid out smaller, the screen's shape kept, to make room
    // for it under it or, on a very wide screen, beside it. Laid out, not drawn smaller: the
    // map is the navigation app's own surface, which a drawing transform doesn't move.
    val (shelfSide, shelfSize) = dashShelfSize(w, h, LocalCarTouchScale.current)
    val k = if (previewing) dashPreviewScale(shelfSide, shelfSize, w, h, pad, gutter.value) else 1f
    val gw = cw * k
    val gh = ch * k
    // The Border shrinks with the preview too, so it stays clear of the shelf.
    val ox = pad + spacing.inset * k + if (shelfSide) 0f else (cw - gw) / 2
    val oy = pad + spacing.inset * k + if (shelfSide) (ch - gh) / 2 else 0f
    val geometry = remember(tree, gw, gh, spacing) { layoutGeometry(tree, gw, gh, spacing.gapDp) }
    val primaryMap = tree.leaves().firstOrNull { it.cardId == DashCard.MAP.id }?.id
    // A saved layout's cards fit their text and controls to any size (see LocalDashFit). The
    // automatic layout draws them exactly as before the editor, a small screen's strip compact.
    val fit = editor != null || tree != automatic
    val strip = !fit && dashboardLayout(w, h, gutter.value) == DashLayout.NARROW && geometry.leaves.size > 1
    // The automatic dashboard only, with the setting on: the cards with no room take turns in its last place.
    val turns = if (editor != null || tree != automatic || !state.dashTakeTurns) emptyList()
        else dashboardTurns(state.dashboardCards.map { it.id }, tree.leaves().map { it.cardId }, hasContent)
    val big = geometry.leaves.maxByOrNull { it.rect.width * it.rect.height }?.leaf?.id
    return DashPlan(editor, previewing, automatic, shownLayout, themeRadius, tree, geometry, k, ox, oy, pad, primaryMap, fit, strip, turns, big)
}
