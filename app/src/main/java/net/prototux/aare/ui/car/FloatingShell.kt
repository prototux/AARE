package net.prototux.aare.ui.car

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.ui.theme.carBackdrop
import net.prototux.aare.ui.theme.onePane

/**
 * The room things floating over a map take from it: a column of cards on the [right], and the bar,
 * maybe with a row of cards, at the [bottom]. A hosted navigation app keeps its controls out of it,
 * while its map goes on under them.
 */
internal data class MapRoom(val right: Dp, val bottom: Dp)

/** Set where a map lies under floating cards or the floating bar; null: the map has its place to itself. */
internal val LocalMapRoom = staticCompositionLocalOf<MapRoom?> { null }

/**
 * The cards over the map, each with its place, in dp from the screen's corner; and the [room] they and
 * the bar take. [scrolls]: they don't all fit, so they go on past the end of that room.
 */
internal data class FloatingPlan(val cards: List<Pair<String, DashRect>>, val room: MapRoom, val scrolls: Boolean = false)

private const val CARD_MIN_HEIGHT = 150f
private const val CARD_MAX_HEIGHT = 330f
/** How high cards are, at least, that don't all fit: not down to the minimum, as scrolling makes the room. */
private const val SCROLLED_HEIGHT = 176f
private const val ROW_HEIGHT = 172f
private const val ROW_CARD_MIN_WIDTH = 260f
private const val STRIP_MIN_WIDTH = 200f
private const val SCROLLED_STRIP_WIDTH = 250f
/** What a narrow card has on both sides of a button together. */
private const val NARROW_MARGINS = 20f
/** A card lower than this has no room for its name over it. */
private const val TITLED_MIN_HEIGHT = 200f
/** The least of the map the cards leave free, across and down: a phone app's screen fits it (see launchedMapFits). */
private const val MAP_MIN = 340f
/** What a launched map's own buttons keep between them and the glass below, out of their [EDGE_MARGIN]. */
private val CONTROLS_GAP = 8.dp

/**
 * How long each card is, one after the other with [gap] between them, on [room]; and whether they go on
 * past it. Each needs [least] at least; those with no [weight] keep that, the others share what is left,
 * up to [most] for a weight of 1. If they don't fit, the others are [scrolled] long, or a little
 * more: the room should end within a card, which shows that there is more of them.
 */
private fun lengths(ids: List<String>, room: Float, gap: Float, scrolled: Float, most: Float, least: (String) -> Float, weight: (String) -> Float): Pair<List<Float>, Boolean> {
    val gaps = gap * (ids.size - 1)
    if (ids.sumOf { least(it).toDouble() } + gaps <= room) {
        val unit = (room - gaps - ids.filter { weight(it) == 0f }.sumOf { least(it).toDouble() }.toFloat()) / ids.sumOf { weight(it).toDouble() }.toFloat()
        return ids.map { if (weight(it) == 0f) least(it) else (unit * weight(it)).coerceAtMost(most) } to false
    }
    fun all(unit: Float) = ids.map { if (weight(it) == 0f) least(it) else unit * weight(it) }
    /** How much of the card at the end of the room is in sight. */
    fun inSight(lengths: List<Float>): Float {
        var at = 0f
        for (length in lengths) { if (at + length + gap > room) return (room - at) / length; at += length + gap }
        return 1f
    }
    val sizes = generateSequence(scrolled) { it + 4f }.takeWhile { it <= scrolled * 1.3f }.map(::all)
    return (sizes.firstOrNull { inSight(it) in 0.25f..0.7f } ?: all(scrolled)) to true
}

/**
 * Places [ids] on a [w] x [h] screen over a [bar] (its height with the gaps around it): in a column
 * on the right, or in a [row] above the bar. More than fit go on past its end, to scroll to. A tall
 * screen gets the row: a column would leave the map a strip.
 *
 * Those in [small] are minimized, to the size of a button ([touch]) one way: in a column they are
 * strips and the others get their height, in a row they are narrow and the others get their width.
 * With all of them minimized the map gets it: the column is a narrow one, the row a low one.
 */
internal fun floatingPlan(ids: List<String>, w: Float, h: Float, bar: Float, gap: Float, row: Boolean, small: Set<String> = emptySet(), touch: Float = 76f): FloatingPlan {
    val bare = FloatingPlan(emptyList(), MapRoom(0.dp, bar.dp))
    if (ids.isEmpty()) return bare
    val folded = small.containsAll(ids)
    val width = (w * 0.29f).coerceIn(260f, 380f)
    if (!row && w > h - bar && w - width - 2 * gap >= MAP_MIN) {
        val height = h - bar - gap
        if (height < CARD_MIN_HEIGHT) return bare
        val across = if (folded) touch + NARROW_MARGINS else width
        fun strip(id: String) = !folded && id in small
        // Two or three cards don't stretch to the screen's end, but do take what a minimized one left. On
        // one pane (no gap) they do stretch: it goes down to the bar, and would end in an empty part.
        val (heights, scrolls) = lengths(ids, height, gap, SCROLLED_HEIGHT, if (gap == 0f || ids.any(::strip)) height else CARD_MAX_HEIGHT,
            least = { if (strip(it)) touch else CARD_MIN_HEIGHT },
            // The music has a row of buttons on top of its text: a little taller than the others.
            weight = { if (strip(it)) 0f else if (it == DashCard.MEDIA.id) 1.2f else 1f })
        var top = gap
        val cards = ids.zip(heights) { id, length -> (id to DashRect(w - gap - across, top, across, length)).also { top += length + gap } }
        return FloatingPlan(cards, bare.room.copy(right = (across + gap).dp), scrolls)
    }
    if (h - bar - ROW_HEIGHT - gap < MAP_MIN || w - 2 * gap < STRIP_MIN_WIDTH) return bare
    fun tile(id: String) = !folded && id in small
    val height = if (folded) touch else ROW_HEIGHT
    val (widths, scrolls) = lengths(ids, w - 2 * gap, gap, if (folded) SCROLLED_STRIP_WIDTH else ROW_CARD_MIN_WIDTH, w,
        least = { if (tile(it)) touch + NARROW_MARGINS else if (folded) STRIP_MIN_WIDTH else ROW_CARD_MIN_WIDTH },
        weight = { if (tile(it)) 0f else 1f })
    var left = gap
    val cards = ids.zip(widths) { id, length -> (id to DashRect(left, h - bar - height, length, height)).also { left += length + gap } }
    return FloatingPlan(cards, bare.room.copy(bottom = (bar + height + gap).dp), scrolls)
}

/** The cards over the map: the dashboard's but the map, which is behind them. */
internal fun floatingCards(cards: List<DashItem>): List<DashItem> = cards - DashCard.MAP

/**
 * The map across the whole screen with the bar and the cards floating over it as glass, as the
 * redesigned Android Auto has it. Everything but the home screen keeps clear of the bar; a launched
 * navigation app, full screen, runs on under it too.
 */
@Composable
internal fun FloatingShell(
    state: CarUiState,
    actions: CarActions,
    appContent: @Composable (CarAppEntry, Modifier) -> Unit,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    overlay: @Composable (Modifier) -> Unit,
    /** Insets the UI into the head unit's visible area (the codec frame minus its margins). */
    modifier: Modifier = Modifier,
) {
    val glass = rememberGlass()
    val dimens = LocalCarDimens.current
    val gap = dimens.gutter
    val bar = railSize(dimens, state.compactRail) + gap * 2
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize().carBackdrop()) {
        BoxWithConstraints(Modifier.fillMaxSize().then(modifier).rotaryWrap()) {
            val area = DpSize(maxWidth, maxHeight)
            ContentArea(state, actions,
                appContent = { app, m ->
                    if (app.kind == CarAppKind.STANDALONE && app.isNavigation && state.secondaryAppId == null) {
                        BehindGlass(glass, MapRoom(0.dp, bar), app, m) { appContent(app, Modifier.fillMaxSize()) }
                    } else appContent(app, m.padding(bottom = bar))
                },
                navMap, Modifier.fillMaxSize(), pageBottom = bar,
                home = { m -> FloatingHome(state, actions, navMap, glass, bar, m) })
            CompositionLocalProvider(LocalGlass provides glass) {
                val covered = if (!glass.shown) 0.dp else if (glass.room.right > 0.dp) glass.room.right else if (glass.room.bottom > bar) maxWidth else 0.dp
                Box(Modifier.align(Alignment.BottomCenter).padding(gap).fillMaxWidth().blocksTouch()
                    .pane(bar = true, melts = if (glass.shown || state.isPage(state.screen)) Melts.TOP else null, covered = gliding(covered.value)).glass(RoundedCornerShape(dimens.cardRadius), bar = true)) {
                    Rail(state, actions, horizontal = true, area)
                }
            }
            overlay(Modifier.align(Alignment.BottomCenter).padding(bottom = bar))
            OverMap { NoticeOverlay(state, actions, Modifier.align(Alignment.TopCenter)) }
            CallOverlay(state, actions, Modifier.align(Alignment.TopCenter))
        }
    }
}

/**
 * [content], the map of [app] or none, under the glass: what floats over it shows it blurred, and
 * takes [room] from it. A launched app's screen ends where the cards and the bar begin, and only
 * seems to run on under them ([glassSource]). Told of the room instead, as a phone tells of its
 * bars, Waze moves its buttons, but leaves its search box at the bottom and, on a route, the car's own
 * place in the middle of the whole screen: under a card.
 */
@Composable
private fun BehindGlass(glass: Glass, room: MapRoom, app: CarAppEntry?, modifier: Modifier, content: @Composable () -> Unit) {
    val owner = Glass.Owner()
    val launched = app?.kind == CarAppKind.STANDALONE
    DisposableEffect(glass, owner, launched, app == null, room) { glass.show(owner, readable = launched || app == null, room); onDispose { glass.hide(owner) } }
    val beside = if (launched) room.right else 0.dp
    // The picture ends along the upper edge of what floats there, not at the gap over it. Across the
    // whole screen part of its own margin goes on under that: Waze draws a blank bar there on a route.
    val below = if (launched) room.bottom - LocalCarDimens.current.gutter - (if (beside == 0.dp) EDGE_MARGIN - CONTROLS_GAP else 0.dp) else 0.dp
    CompositionLocalProvider(LocalMapRoom provides room) {
        Box(modifier.glassSource(glass, beside, below).padding(end = beside, bottom = below)) { content() }
    }
}

/** A finger here is not for the map under it, also where there is no button. */
private fun Modifier.blocksTouch(): Modifier = pointerInput(Unit) { }

@Composable
private fun FloatingHome(
    state: CarUiState,
    actions: CarActions,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    glass: Glass,
    bar: Dp,
    modifier: Modifier,
) = BoxWithConstraints(modifier) {
    val gap = LocalCarDimens.current.gutter
    val hasContent = rememberDashContent(state)
    // The calendar shows the date on a free day too.
    val ids = floatingCards(state.dashboardCards).map { it.id }.filter { it == DashCard.CALENDAR.id || hasContent(it) }
    // In a column on the right or above the bar: which way a card folds.
    val plan = floatingPlan(ids, maxWidth.value, maxHeight.value, bar.value, gap.value, state.layout == CarLayout.FLOATING_ROW,
        state.minimizedCards, LocalCarDimens.current.touchTarget.value)
    val row = plan.room.right == 0.dp
    val nav = state.app(state.activeNavAppId)
    val map = nav?.takeIf { navShowsMap(state, it, maxWidth, maxHeight) }
    BehindGlass(glass, plan.room, map, Modifier.fillMaxSize()) {
        if (map != null) navMap(map, Modifier.fillMaxSize()) else {
            Box(Modifier.fillMaxSize().carBackdrop())
            Wallpaper(state, Modifier.fillMaxSize())
        }
    }
    // Text on the glass fits its card, whatever size the screen gives it.
    CompositionLocalProvider(LocalGlass provides glass, LocalDashFit provides true) {
        // No map to show: the directions, or where to pick a navigation app, on a card in the free part.
        if (map == null) Box(Modifier.fillMaxSize().padding(start = gap, top = gap, end = plan.room.right + gap, bottom = plan.room.bottom).pane()) { NavCard(state, actions, navMap, Modifier.fillMaxSize()) }
        // The cards' whole part of the screen, and on under the bar: it stays while they scroll over it.
        if (plan.cards.isNotEmpty()) Box(if (row) Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(gliding(plan.room.bottom.value)).pane(melts = Melts.TOP, under = bar)
            else Modifier.align(Alignment.TopEnd).width(gliding(plan.room.right.value)).fillMaxHeight().pane(melts = Melts.SIDE, under = bar))
        FloatingCards(state, actions, navMap, plan, row, Modifier.align(if (row) Alignment.BottomStart else Alignment.TopEnd).padding(bottom = bar))
    }
}

/** The cards of [plan] in their [row] or column, which scrolls when there are more than fit. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingCards(state: CarUiState, actions: CarActions, navMap: @Composable (CarAppEntry, Modifier) -> Unit, plan: FloatingPlan, row: Boolean, modifier: Modifier) {
    val gap = LocalCarDimens.current.gutter
    val list = rememberLazyListState()
    val across = plan.cards.firstOrNull()?.second?.let { gliding(if (row) it.height else it.width) } ?: return
    // Some cards have something to show only a moment later. The list would keep its place by the card that
    // is first in sight, and one that comes in before that would be out of it from the start.
    remember(plan.cards.first().first) { Snapshot.withoutReadObservation { if (list.firstVisibleItemIndex == 0) list.requestScrollToItem(0, list.firstVisibleItemScrollOffset) } }
    // One that opens at the end of the room comes into sight as a whole.
    var opened by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(opened) {
        val id = opened ?: return@LaunchedEffect
        delay(GLIDE_MS)
        list.bringIntoSight(id)
        opened = null
    }
    // So does the phone's with a call: it has the buttons for it, and no other place shows them then (PhoneCard).
    LaunchedEffect(state.call?.ringing) {
        val phone = plan.cards.indexOfFirst { it.first == DashCard.PHONE.id }
        if (state.call == null || phone < 0 || DashCard.PHONE.id in state.minimizedCards) return@LaunchedEffect
        if (list.layoutInfo.visibleItemsInfo.none { it.index == phone }) list.animateScrollToItem(phone) else list.bringIntoSight(DashCard.PHONE.id)
    }
    val cards = if (LocalCarTheme.current.onePane && plan.scrolls) modifier.fadesOut(list, row) else modifier
    val card: @Composable (String, DashRect, Modifier) -> Unit = { id, rect, modifier ->
        val small = id in state.minimizedCards
        val length = gliding(if (row) rect.width else rect.height)
        fun fold() { actions.setCardMinimized(id, !small); opened = id.takeIf { small } }
        Box(modifier.size(if (row) length else across, if (row) across else length).blocksTouch().swipesAway(row, expand = small, ::fold)) {
            AnimatedContent(small, Modifier.fillMaxSize(), transitionSpec = { fadeThrough() }, label = "fold") { folded ->
                if (folded) MinimizedCard(id, state, actions, row, Modifier.fillMaxSize(), ::fold)
                else CompositionLocalProvider(LocalCardControl provides cardControl(id, state.minimizeButton, row, rect.height, ::fold)) {
                    DashSlot(id, primaryMap = false, state, actions, navMap, Modifier.fillMaxSize(), compact = false)
                }
            }
        }
    }
    // A knob brings some of the next card into sight too: only what is there can take its focus.
    CompositionLocalProvider(LocalBringIntoViewSpec provides PeekingAhead) {
        val apart = Arrangement.spacedBy(gap)
        if (row) LazyRow(cards, list, PaddingValues(horizontal = gap), horizontalArrangement = apart, userScrollEnabled = plan.scrolls, overscrollEffect = null) {
            items(plan.cards, { it.first }) { (id, rect) -> card(id, rect, Modifier.animateItem(COMES, null, null)) }
        } else LazyColumn(cards, list, PaddingValues(start = gap, top = gap, end = gap), verticalArrangement = apart, userScrollEnabled = plan.scrolls, overscrollEffect = null) {
            items(plan.cards, { it.first }) { (id, rect) -> card(id, rect, Modifier.animateItem(COMES, null, null)) }
        }
    }
}

/** A card that has something to show at last. The others make the room for it by themselves. */
private val COMES = tween<Float>(260, delayMillis = 60)

/** Scrolls so far that all of the item with [key] is in sight, if some of it is. */
private suspend fun LazyListState.bringIntoSight(key: Any) {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
    val over = item.offset + item.size - (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding)
    if (item.offset < 0) animateScrollBy(item.offset.toFloat()) else if (over > 0) animateScrollBy(over.toFloat())
}

/** Scrolls what gets the focus to a little within the room's edge, not just up to it. */
@OptIn(ExperimentalFoundationApi::class)
private object PeekingAhead : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val margin = minOf(containerSize * 0.12f, (containerSize - size) / 2)
        return when {
            // Larger than the room: its start.
            margin < 0f -> offset
            offset < margin -> offset - margin
            offset + size > containerSize - margin -> offset + size - containerSize + margin
            else -> 0f
        }
    }
}

/** What card [id] is minimized with. */
@Composable
private fun cardControl(id: String, button: MinimizeButton, row: Boolean, height: Float, minimize: () -> Unit): CardControl =
    CardControl(if (button == MinimizeButton.TITLE && height < TITLED_MIN_HEIGHT) MinimizeButton.CORNER else button, cardName(id), row, makesRoom = id in DETAILED_CARDS, minimize)

/** [length], getting there in a moment when it changes: a card folding and the others taking its room. */
@Composable
private fun gliding(length: Float): Dp = animateFloatAsState(length, gliding(), label = "fold").value.dp
