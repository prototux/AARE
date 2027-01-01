package net.prototux.aare.ui.car

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.constrain
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.ui.theme.carBackdrop
import net.prototux.aare.ui.theme.glassy
import net.prototux.aare.ui.theme.onePane

/**
 * The room things floating over a map take from it: a column of cards on the [right], and the bar,
 * maybe with a row of cards, at the [bottom]. A hosted navigation app keeps its controls out of it,
 * while its map goes on under them.
 */
internal data class MapRoom(val right: Dp, val bottom: Dp)

/** Set where a map lies under floating cards or the floating bar: how much of its own place that takes; null: none of it. */
internal val LocalMapRoom = staticCompositionLocalOf<MapRoom?> { null }

/**
 * The cards over the map, each with its place, in dp from the screen's corner; and the [room] they and
 * the bar take. [scrolls]: they don't all fit, so they go on past the end of that room. [block]: they
 * lie in lines, one above the other, not in one row or column. [forAll]: a swipe, or a line of their own, minimizes them
 * all together.
 */
internal data class FloatingPlan(val cards: List<Pair<String, DashRect>>, val room: MapRoom, val scrolls: Boolean = false, val block: Boolean = false, val forAll: Boolean = false)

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
/** What the line for all cards has above a row of them, in a theme with such lines. At the side of a column there is room for it. */
internal const val FOR_ALL = 16f
/** A card lower than this has no room for its name over it. */
private const val TITLED_MIN_HEIGHT = 200f
/** The least of the map the cards leave free, across and down: a phone app's screen fits it (see launchedMapFits). */
private const val MAP_MIN = 340f
/** The width of a video to its height. */
private const val FILM = 16f / 9
/** A row's height at most, under an app that leaves it more than the cards need. */
private const val ROW_MOST = 300f
/** The least of an open card in a block, where they share the width by two. */
private const val BLOCK_CARD_WIDTH = 240f
private const val BLOCK_CARD_HEIGHT = 140f
/** The app on a card over the map ([CarUiState.sharingApp]): not one of the dashboard's cards, it comes and goes. */
internal const val APP_CARD = "app"

/** The card with an app's picture, or with the map while an app is big: first of them all, as wide as [ratio] times its height, with [inset] around it. */
internal data class PictureCard(val id: String, val ratio: Float, val inset: Float) {
    fun height(width: Float) = (width - 2 * inset) / ratio + 2 * inset
    fun width(height: Float) = (height - 2 * inset) * ratio + 2 * inset
}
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
 *
 * One with a [picture] comes before them, in a column a little wider for it. It keeps its shape and
 * can't be minimized. [rowHeight]: of the cards in a row. [forAll]: they can be minimized all together, with a line for it that
 * takes [line] above a row.
 */
internal fun floatingPlan(cards: List<String>, w: Float, h: Float, bar: Float, gap: Float, row: Boolean, small: Set<String> = emptySet(), touch: Float = 76f,
    picture: PictureCard? = null, rowHeight: Float = ROW_HEIGHT, forAll: Boolean = false, line: Float = FOR_ALL): FloatingPlan {
    val bare = FloatingPlan(emptyList(), MapRoom(0.dp, bar.dp))
    val ids = if (picture == null) cards else listOf(picture.id) + cards
    if (ids.isEmpty()) return bare
    val folded = small.containsAll(ids)
    val width = (w * if (picture == null) 0.29f else 0.36f).coerceIn(260f, 380f)
    if (!row && w > h - bar && w - width - 2 * gap >= MAP_MIN) {
        val height = h - bar - gap
        if (height < CARD_MIN_HEIGHT) return bare
        val across = if (folded) touch + NARROW_MARGINS else width
        fun strip(id: String) = !folded && id in small
        // Two or three cards don't stretch to the screen's end, but do take what a minimized one left. On
        // one pane (no gap) they do stretch: it goes down to the bar, and would end in an empty part.
        val (heights, scrolls) = lengths(ids, height, gap, SCROLLED_HEIGHT, if (gap == 0f || ids.any(::strip)) height else CARD_MAX_HEIGHT,
            least = { if (it == picture?.id) picture.height(across) else if (strip(it)) touch else CARD_MIN_HEIGHT },
            // The music has a row of buttons on top of its text: a little taller than the others.
            weight = { if (strip(it) || it == picture?.id) 0f else if (it == DashCard.MEDIA.id) 1.2f else 1f })
        var top = gap
        val cards = ids.zip(heights) { id, length -> (id to DashRect(w - gap - across, top, across, length)).also { top += length + gap } }
        return FloatingPlan(cards, bare.room.copy(right = (across + gap).dp), scrolls, forAll = forAll)
    }
    if (h - bar - rowHeight - gap < MAP_MIN || w - 2 * gap < STRIP_MIN_WIDTH) return bare
    // Rather no line than no cards.
    val together = forAll && h - bar - rowHeight - gap - line >= MAP_MIN
    val above = if (together) line else 0f
    fun tile(id: String) = !folded && id in small
    val height = if (folded) touch else rowHeight
    val (widths, scrolls) = lengths(ids, w - 2 * gap, gap, if (folded) SCROLLED_STRIP_WIDTH else ROW_CARD_MIN_WIDTH, w,
        least = { if (it == picture?.id) picture.width(height) else if (tile(it)) touch + NARROW_MARGINS else if (folded) STRIP_MIN_WIDTH else ROW_CARD_MIN_WIDTH },
        weight = { if (tile(it) || it == picture?.id) 0f else 1f })
    var left = gap
    val cards = ids.zip(widths) { id, length -> (id to DashRect(left, h - bar - height, length, height)).also { left += length + gap } }
    return FloatingPlan(cards, bare.room.copy(bottom = (bar + height + gap + above).dp), scrolls, forAll = together)
}

/**
 * [cards] in a [height] above the bar that has room for more than one line of them: after the [picture], as
 * high as all of it, the open ones in one line or two, and the minimized ones under them, as wide strips.
 * Null if they don't all fit so.
 */
internal fun blockPlan(cards: List<String>, w: Float, h: Float, bar: Float, gap: Float, height: Float, small: Set<String>, touch: Float, picture: PictureCard?): FloatingPlan? {
    val top = h - bar - height
    val first = picture?.let { it.id to DashRect(gap, top, it.width(height), height) }
    val left = (first?.second?.right ?: 0f) + gap
    val across = w - gap - left
    val most = ((across + gap) / (BLOCK_CARD_WIDTH + gap)).toInt()
    if (cards.isEmpty() || most < 1) return null
    val (strips, open) = cards.partition { it in small }
    val folded = strips.chunked(most)
    val lines = open.chunked(most)
    val forStrips = if (lines.isEmpty()) (height + gap) / folded.size - gap else touch
    val forOpen = if (lines.isEmpty()) 0f else (height + gap - folded.size * (touch + gap)) / lines.size - gap
    if (forStrips < touch || lines.isNotEmpty() && forOpen < BLOCK_CARD_HEIGHT) return null
    var y = top
    val placed = (lines.map { it to forOpen } + folded.map { it to forStrips }).flatMap { (line, high) ->
        val wide = (across + gap) / line.size - gap
        line.mapIndexed { i, id -> id to DashRect(left + i * (wide + gap), y, wide, high) }.also { y += high + gap }
    }
    return FloatingPlan(listOfNotNull(first) + placed, MapRoom(0.dp, (bar + height + gap).dp), block = true)
}

/**
 * The same around a big app: in a column or a row, whichever leaves a film in it more room. Under it,
 * they get what a film as wide as the screen leaves, a [blockPlan] of them if they fit one. [melt] is
 * what the app keeps clear of them.
 */
internal fun planAround(cards: List<String>, w: Float, h: Float, bar: Float, gap: Float, melt: Float, small: Set<String>, touch: Float, picture: PictureCard?): FloatingPlan {
    fun film(plan: FloatingPlan) = minOf(w - plan.room.right.value, (h - plan.room.bottom.value - melt) * FILM)
    val under = (h - bar - gap - melt - w / FILM).coerceIn(ROW_HEIGHT, ROW_MOST)
    val row = floatingPlan(cards, w, h, bar, gap, true, small, touch, picture, under)
    val plans = listOf(if (row.cards.isEmpty()) row else blockPlan(cards, w, h, bar, gap, under, small, touch, picture) ?: row, floatingPlan(cards, w, h, bar, gap, false, small, touch, picture))
    return plans.filter { it.cards.isNotEmpty() }.maxByOrNull(::film) ?: plans.first()
}

/** The cards over the map: the dashboard's but the map, which is behind them. */
internal fun floatingCards(cards: List<DashItem>): List<DashItem> = cards - DashCard.MAP

/** How many [ButtonsAtTheEnd] there are on the car's screen. */
private val LocalButtonsAtTheEnd = staticCompositionLocalOf<MutableIntState?> { null }

/** This page ends with buttons, or a keyboard: the bar's glass doesn't run out softly over them, as it does over a list. */
@Composable
internal fun ButtonsAtTheEnd() {
    val buttons = LocalButtonsAtTheEnd.current ?: return
    DisposableEffect(buttons) {
        buttons.intValue++
        onDispose { buttons.intValue-- }
    }
}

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
    /** A launched app's picture on a card, only to look at. */
    appOnCard: @Composable (CarAppEntry, Modifier) -> Unit,
    overlay: @Composable (Modifier) -> Unit,
    /** Insets the UI into the head unit's visible area (the codec frame minus its margins). */
    modifier: Modifier = Modifier,
) {
    val glass = rememberGlass()
    val buttons = remember { mutableIntStateOf(0) }
    val dimens = LocalCarDimens.current
    val gap = dimens.gutter
    val bar = railSize(dimens, state.compactRail, low = LocalCarTheme.current.onePane) + gap * 2
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize().carBackdrop()) {
        BoxWithConstraints(Modifier.fillMaxSize().then(modifier).rotaryWrap()) {
            val area = DpSize(maxWidth, maxHeight)
            CompositionLocalProvider(LocalButtonsAtTheEnd provides buttons) { ContentArea(state, actions,
                appContent = { app, m ->
                    if (app.kind != CarAppKind.STANDALONE || state.secondaryAppId != null) appContent(app, m.padding(bottom = bar))
                    else if (app.isNavigation) BehindGlass(glass, MapRoom(0.dp, bar), cards = false, bar, app, m) { appContent(app, Modifier.fillMaxSize()) }
                    else FloatingApp(app, state, actions, appContent, navMap, appOnCard, glass, bar, m)
                },
                navMap, Modifier.fillMaxSize(), pageBottom = bar,
                home = { m -> FloatingHome(state, actions, navMap, appOnCard, glass, bar, m) }) }
            CompositionLocalProvider(LocalGlass provides glass) {
                // Over cards it would only dull what lies on them: their own pane has done it ([CardsOnGlass]). And so with buttons.
                val hard = buttons.intValue > 0 || glass.shown && (glass.room.right > 0.dp || glass.room.bottom > bar)
                val out = gliding(if (hard) 0f else MELT_OUT.value).value.dp
                val melt = if (glass.shown || state.isPage(state.screen)) Melt(side = false, out = out) else null
                val bottom = Modifier.align(Alignment.BottomCenter).padding(gap).fillMaxWidth().blocksTouch()
                @Composable
                fun Bar(rail: @Composable () -> Unit) =
                    Box(bottom.pane(bar = true, melt).glass(RoundedCornerShape(dimens.cardRadius), bar = true).drawnOnce()) { rail() }
                // A dark bar's own card is dark too. Glass has what is under all of it, in the day's colors.
                if (LocalCarTheme.current.glassy) Bar { Rail(state, actions, horizontal = true, area) }
                else RailColors(state) { Bar { RailContent(state, actions, horizontal = true, area) } }
            }
            overlay(Modifier.align(Alignment.BottomCenter).padding(bottom = bar))
            OverMap { NoticeOverlay(state, actions, Modifier.align(Alignment.TopCenter)) }
            CallOverlay(state, actions, Modifier.align(Alignment.TopCenter))
        }
    }
}

/**
 * [content], the map of [app] or none, under what floats over it, which takes [room] from it: [cards], or the [bar]
 * alone. A hosted app's map goes on under them, and Google Maps' Android Auto screen ([CarAppEntry.projected]).
 *
 * A launched app's can't: told of the room as a phone tells of its bars, Waze keeps some things out of there and others not.
 * On a screen wider than high its search box stays at the very bottom, under the bar; on an upright one the box is as high
 * above the bar as that is itself, and at the side nothing is kept clear. So its screen ends where the cards and the bar
 * begin, but for the part of its own margin that fits under their edge ([CONTROLS_GAP]). Under glass ([glassy]) it only
 * seems to run on ([glassSource]). Cards of their own lie on the map, which is seen between and around them: made of its
 * last pixels there ([goesOn]). Nothing is seen past a plain pane.
 */
@Composable
private fun BehindGlass(glass: Glass, room: MapRoom, cards: Boolean, bar: Dp, app: CarAppEntry?, modifier: Modifier, content: @Composable () -> Unit) {
    val owner = Glass.Owner()
    val launched = app?.kind == CarAppKind.STANDALONE && !app.projected
    // A hosted app's map alone can't be read back.
    val readable = app == null || app.kind == CarAppKind.STANDALONE
    val theme = LocalCarTheme.current
    val lieOnIt = launched && !theme.glassy && !theme.onePane
    val gap = LocalCarDimens.current.gutter
    // With no map there are the directions, on glass as well.
    val anywhere = app == null
    DisposableEffect(glass, owner, readable, room, anywhere) { glass.show(owner, readable, room, anywhere); onDispose { glass.hide(owner) } }
    val beside = if (launched) room.right else 0.dp
    // The picture ends along the upper edge of what floats there, not at the gap over it. Across the
    // whole screen part of its own margin goes on under that: Waze draws a blank bar there on a route.
    val under = if (lieOnIt || beside == 0.dp) EDGE_MARGIN - CONTROLS_GAP else 0.dp
    val below = if (launched) room.bottom - gap - under else 0.dp
    // The app gets its new size at once; what is seen of it goes along with the cards' edge.
    val (besideNow, belowNow) = key(launched, lieOnIt) { gliding(beside.value) to gliding(below.value) }
    val reach = gliding(room.bottom.value)
    // Of a launched app there is only its edge under them.
    val over = MapRoom(room.right - beside, room.bottom - below)
    CompositionLocalProvider(LocalMapRoom provides over, LocalPictureReach provides rememberReach(beside, below, besideNow, belowNow)) {
        val behind = when {
            theme.glassy -> Modifier.glassSource(glass, owner, { besideNow.value.dp }, { belowNow.value.dp }, { reach.value.dp }, cards = cards)
            lieOnIt -> Modifier.goesOn({ besideNow.value.dp }, { belowNow.value.dp }, gap, bar)
            else -> Modifier.endsAt({ besideNow.value.dp }) { belowNow.value.dp }
        }
        Box(modifier.then(behind).padding(end = beside, bottom = below)) { content() }
    }
}

/** Nothing of it in the last [beside] on the right and [below] at the bottom, where a pane covers it. */
private fun Modifier.endsAt(beside: () -> Dp, below: () -> Dp): Modifier = drawWithContent {
    val (right, bottom) = beside().toPx() to below().toPx()
    if (right == 0f && bottom == 0f) drawContent() else clipRect(right = size.width - right, bottom = size.height - bottom) { this@drawWithContent.drawContent() }
}

/**
 * The picture ends [beside] before the right edge and [below] above the bottom. What of the map would be seen past that, as sharp as it is:
 * - next to its edge, and so between two cards, its outermost [EDGE_GOES_ON], mirrored and drawn out: a road there goes straight on;
 * - in the [gap] above and below the [bar] and at the right end of the screen, away from the picture, its [LAST_PIXELS] nearly as
 *   they are. Drawn out like that, the text and buttons of a list that ends there were a row of thin lines.
 *
 * In a layer of its own, or each new picture would redraw what lies on it.
 */
@Composable
private fun Modifier.goesOn(beside: () -> Dp, below: () -> Dp, gap: Dp, bar: Dp): Modifier {
    val picture = rememberGraphicsLayer()
    return graphicsLayer { }.drawWithContent {
        val (far, down) = beside().toPx() to below().toPx()
        if (far <= 0f && down <= 0f) { drawContent(); return@drawWithContent }
        // Over the picture's last row, which may be half a pixel.
        val right = if (far > 0f) floor(size.width - far) - 1f else size.width
        val bottom = if (down > 0f) floor(size.height - down) - 1f else size.height
        val source = EDGE_GOES_ON.toPx()
        val (last, wide) = LAST_PIXELS.toPx() to gap.toPx()
        picture.record { this@drawWithContent.drawContent() }
        fun DrawScope.sideways() {
            clipRect(right = right, bottom = bottom) { drawLayer(picture) }
            if (right == size.width) return
            clipRect(left = right, bottom = bottom) { scale((right - size.width) / source, 1f, Offset(right, 0f)) { drawLayer(picture) } }
            clipRect(left = maxOf(right, size.width - wide), bottom = bottom) { translate(left = size.width - right) { scale(wide / last, 1f, Offset(right, 0f)) { drawLayer(picture) } } }
        }
        sideways()
        if (bottom == size.height) return@drawWithContent
        clipRect(top = bottom) { scale(1f, (bottom - size.height) / source, Offset(0f, bottom)) { sideways() } }
        for (top in floatArrayOf(size.height - bar.toPx(), size.height - wide)) {
            if (top >= bottom) clipRect(top = top, bottom = top + wide) { translate(top = top + wide - bottom) { scale(1f, wide / last, Offset(0f, bottom)) { sideways() } } }
        }
    }
}

private val EDGE_GOES_ON = 4.dp
/** No more: from there on inwards an app has its buttons ([EDGE_MARGIN]), and their ends were seen beside the bar. */
private val LAST_PIXELS = 8.dp

/** For [LocalPictureReach]: how far [beside] and [below] are from where they are now. Always the same state, so that what is in it isn't composed again. */
@Composable
private fun rememberReach(beside: Dp, below: Dp, besideNow: State<Float>, belowNow: State<Float>): State<DpSize> {
    val to = rememberUpdatedState(DpSize(beside, below))
    val now = rememberUpdatedState(besideNow to belowNow)
    return remember { derivedStateOf { DpSize(to.value.width - now.value.first.value.dp, to.value.height - now.value.second.value.dp) } }
}

/**
 * Any other launched phone app: with the screen to itself, or with the map and the cards around it
 * ([CarUiState.sharesScreen]). One picture in both, so that a film goes on while that changes.
 *
 * Unlike a map it ends before the glass melts into it: a player has its buttons along that edge.
 */
@Composable
private fun FloatingApp(
    app: CarAppEntry,
    state: CarUiState,
    actions: CarActions,
    appContent: @Composable (CarAppEntry, Modifier) -> Unit,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    appOnCard: @Composable (CarAppEntry, Modifier) -> Unit,
    glass: Glass,
    bar: Dp,
    modifier: Modifier,
) = BoxWithConstraints(modifier) {
    val theme = LocalCarTheme.current
    val melt = if (theme.onePane) MELT_OUT else 0.dp
    val nav = state.app(state.activeNavAppId)
    val ids = dashboardCards(state)
    val plan = if (!state.sharesScreen) FloatingPlan(emptyList(), MapRoom(0.dp, bar))
        else planAround(ids, maxWidth.value, maxHeight.value, bar.value, LocalCarDimens.current.gutter.value, melt.value, state.minimizedCards, LocalCarDimens.current.touchTarget.value,
            nav?.let { PictureCard(DashCard.MAP.id, MAP_RATIO, pictureInset()) })
    val shares = plan.cards.isNotEmpty()
    // Glass goes on beside the cards; a plain background there needs the gap that they have everywhere else.
    val beside = if (plan.room.right > 0.dp) plan.room.right + melt + (if (theme.glassy) 0.dp else LocalCarDimens.current.gutter) else 0.dp
    val below = if (shares) plan.room.bottom + melt else bar
    val owner = if (shares) Glass.Owner() else null
    if (owner != null) {
        DisposableEffect(glass, owner, plan.room) { glass.show(owner, readable = true, plan.room); onDispose { glass.hide(owner) } }
    }
    val (besideNow, belowNow) = key(shares) { gliding(beside.value) to gliding(below.value) }
    val reach = gliding(plan.room.bottom.value)
    CompositionLocalProvider(LocalPictureReach provides rememberReach(beside, below, besideNow, belowNow)) {
        Box(Modifier.fillMaxSize().then(if (owner != null && theme.glassy) Modifier.glassSource(glass, owner, { besideNow.value.dp }, { belowNow.value.dp }, { reach.value.dp }, other = true) else Modifier).padding(end = beside, bottom = below)) {
            appContent(app, Modifier.fillMaxSize())
        }
    }
    if (shares) CompositionLocalProvider(LocalGlass provides glass, LocalDashFit provides true) {
        CardsOnGlass(state, actions, navMap, plan, bar) { m ->
            if (nav == null) return@CardsOnGlass
            // A hosted navigation app draws a small map of its own; a phone app is shown as it is.
            val launched = nav.kind == CarAppKind.STANDALONE
            PictureOnCard(nav.label, m, onOpen = actions::goHome) { inner ->
                if (launched && state.launchedMapOnDashboard) appOnCard(nav, inner) else NavCard(state, actions, navMap, inner)
            }
        }
    }
}

/** The map on a card is nearly square: a road ahead needs the height. */
private const val MAP_RATIO = 1.2f

/** On the one pane a picture has some of the glass around it; elsewhere it fills its card. */
@Composable
private fun pictureInset(): Float = if (LocalCarTheme.current.onePane) 10f else 0f

/** The ids of the dashboard's cards with something to show now, but the map. */
@Composable
private fun dashboardCards(state: CarUiState): List<String> {
    val hasContent = rememberDashContent(state)
    // The calendar shows the date on a free day too.
    return floatingCards(state.dashboardCards).map { it.id }.filter { it == DashCard.CALENDAR.id || hasContent(it) }
}

/**
 * The card with an app's picture ([content]). A press anywhere on it makes it big ([onOpen]); one with
 * [onClose] has a button to end the app and an icon for "make big"; a map has buttons of its own in the corners.
 */
@Composable
private fun PictureOnCard(label: String, modifier: Modifier, onOpen: () -> Unit, onClose: (() -> Unit)? = null, content: @Composable (Modifier) -> Unit) {
    val inset = pictureInset().dp
    val shape = RoundedCornerShape(if (inset > 0.dp) 8.dp else LocalCarDimens.current.cardRadius)
    val open = stringResource(R.string.app_make_big, label)
    Box(modifier.padding(inset).clip(shape)) {
        content(Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().carClickable(shape, card = true, onClick = onOpen).semantics { contentDescription = open })
        if (onClose != null) {
            PictureButton(Icons.Rounded.Fullscreen, null, Modifier.align(Alignment.BottomEnd))
            PictureButton(Icons.Rounded.Close, stringResource(R.string.app_close, label),
                Modifier.align(Alignment.TopEnd).size(LocalCarDimens.current.touchTarget).carClickable(CircleShape, onClick = onClose), Alignment.TopEnd)
        }
    }
}

/** An icon on a dark disc, to be seen on any picture. */
@Composable
private fun PictureButton(icon: ImageVector, label: String?, modifier: Modifier, alignment: Alignment = Alignment.Center) = Box(modifier, contentAlignment = alignment) {
    Box(Modifier.padding(8.dp).size(36.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape), contentAlignment = Alignment.Center) {
        ButtonIcon(icon, label, Color.White, Modifier.size(22.dp))
    }
}

/** A finger here is not for the map under it, also where there is no button. */
internal fun Modifier.blocksTouch(): Modifier = pointerInput(Unit) { }

@Composable
private fun FloatingHome(
    state: CarUiState,
    actions: CarActions,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    appOnCard: @Composable (CarAppEntry, Modifier) -> Unit,
    glass: Glass,
    bar: Dp,
    modifier: Modifier,
) = BoxWithConstraints(modifier) {
    val gap = LocalCarDimens.current.gutter
    val app = state.sharingApp
    val ids = dashboardCards(state)
    val theme = LocalCarTheme.current
    // One card alone has its own button, but where that is a line, this is it.
    val plan = floatingPlan(ids, maxWidth.value, maxHeight.value, bar.value, gap.value, state.layout == CarLayout.FLOATING_ROW,
        state.minimizedCards, LocalCarDimens.current.touchTarget.value, app?.let { PictureCard(APP_CARD, FILM, pictureInset()) }, forAll = ids.size > 1 || state.minimizeButton.on(theme) == MinimizeButton.HANDLE,
        line = if (theme.glassy) FOR_ALL else 0f)
    val nav = state.app(state.activeNavAppId)
    val map = nav?.takeIf { navShowsMap(state, it, maxWidth, maxHeight) }
    BehindGlass(glass, plan.room, cards = plan.cards.isNotEmpty(), bar, map, Modifier.fillMaxSize()) {
        if (map != null) navMap(map, Modifier.fillMaxSize()) else {
            Box(Modifier.fillMaxSize().carBackdrop())
            Wallpaper(state, Modifier.fillMaxSize())
        }
    }
    // Text on the glass fits its card, whatever size the screen gives it.
    CompositionLocalProvider(LocalGlass provides glass, LocalDashFit provides true) {
        // No map to show: the directions, or where to pick a navigation app, on a card in the free part.
        // Then the one pane is one for all of the screen: one for each of the two met in a line.
        val whole = map == null && theme.onePane
        if (map == null) Box(if (whole) Modifier.fillMaxSize().pane(under = bar) else Modifier) {
            NavCard(state, actions, navMap, Modifier.fillMaxSize().padding(start = gap, top = gap, end = plan.room.right + gap, bottom = plan.room.bottom))
        }
        CardsOnGlass(state, actions, navMap, plan, bar, pane = !whole) { m ->
            if (app != null) PictureOnCard(app.label, m, onOpen = { actions.openApp(app) }, onClose = actions::closeSharingApp) { appOnCard(app, it) }
        }
    }
}

/** The pane under a column of cards: what is sharp of the map is gone where their text and pictures begin. */
private val COLUMN_MELT = Melt(side = true, into = 20.dp, slowly = 150.dp)
/** Under a row, whose cards begin further from its edge. */
private val ROW_MELT = Melt(side = false, into = 36.dp, slowly = 130.dp)
/** Under another app, which has turned dark by there ([glassSource]). */
private val APP_MELT = Melt(side = false, slowly = 80.dp)

/** The cards of [plan], and, with a [pane], the glass under them where that is one. [picture] draws the one with a [PictureCard]. */
@Composable
private fun BoxScope.CardsOnGlass(state: CarUiState, actions: CarActions, navMap: @Composable (CarAppEntry, Modifier) -> Unit, plan: FloatingPlan, bar: Dp, pane: Boolean = true, picture: @Composable (Modifier) -> Unit) {
    // In a column on the right or above the bar: which way a card folds.
    val row = plan.room.right == 0.dp
    // A line for all of them. Other themes have none, as between their cards ([MinimizeButton.on]); the swipe is there in each.
    val line = plan.forAll && LocalCarTheme.current.glassy
    // The cards' whole part of the screen, and on under the bar: it stays while they scroll over it.
    if (pane && plan.cards.isNotEmpty()) {
        if (row) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().sized(height = gliding(plan.room.bottom.value)).pane(melt = if (line) ROW_MELT else APP_MELT, under = bar))
        else {
            Box(Modifier.align(Alignment.TopEnd).sized(width = gliding(plan.room.right.value)).fillMaxHeight().pane(melt = COLUMN_MELT, under = bar))
            // The bar's, all the way, but under the cards: at its end they have the same colors.
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bar).pane(bar = true, melt = Melt(side = false)))
        }
    }
    CompositionLocalProvider(LocalMinimizeButtonsSeen provides minimizeButtonsSeen(state)) {
        if (plan.block) BlockOfCards(state, actions, navMap, plan, picture)
        else {
            val ids = plan.foldable
            val all = state.minimizedCards.containsAll(ids)
            fun foldAll() = actions.setMinimizedCards(if (all) broughtBack(ids, state.minimizedCards, state.minimizedBefore) else state.minimizedCards + ids)
            val cards = Modifier.align(if (row) Alignment.BottomStart else Alignment.TopEnd).padding(bottom = bar)
            // Down over a row or sideways over a column they all go: a card by itself doesn't get smaller that way.
            FloatingCards(state, actions, navMap, plan, row, picture, if (plan.forAll) cards.swipesAway(row, expand = all, ::foldAll) else cards)
            if (line) {
                val gap = LocalCarDimens.current.gutter
                // Its middle: above the row, or a little within the pane's edge, where cards are apart in the gap before them.
                val off = gliding(if (row) plan.room.bottom.value - gap.value - FOR_ALL / 2 - 24f else plan.room.right.value - (if (gap > 0.dp) gap.value / 2 else 7f) - 24f)
                if (row) AllCardsLine(true, all, Modifier.align(Alignment.BottomCenter).offset { IntOffset(0, -off.value.dp.roundToPx()) }, ::foldAll)
                else Box(Modifier.align(Alignment.TopEnd).fillMaxHeight().offset { IntOffset(-off.value.dp.roundToPx(), 0) }.padding(bottom = bar), contentAlignment = Alignment.Center) {
                    AllCardsLine(false, all, Modifier, ::foldAll)
                }
            }
        }
    }
}

/** The cards of this plan that can be minimized: all but an app's picture, or the map's. */
private val FloatingPlan.foldable: List<String> get() = cards.map { it.first }.filter { foldable(it) }

/** The only open card and a minimized one have the room between them for both to be open. */
internal fun FloatingPlan.fitsTwo(row: Boolean, small: Set<String>): Boolean {
    val lengths = cards.filter { foldable(it.first) }.groupBy({ it.first in small }) { (_, rect) -> if (row) rect.width else rect.height }
    return (lengths[false]?.maxOrNull() ?: 0f) + (lengths[true]?.maxOrNull() ?: 0f) >= 2 * if (row) ROW_CARD_MIN_WIDTH else CARD_MIN_HEIGHT
}

/** The cards of a [FloatingPlan.block], each in its place, which it glides to when others fold or open. */
@Composable
private fun BlockOfCards(state: CarUiState, actions: CarActions, navMap: @Composable (CarAppEntry, Modifier) -> Unit, plan: FloatingPlan, picture: @Composable (Modifier) -> Unit) {
    for ((id, rect) in plan.cards) key(id) {
        val (left, top) = gliding(rect.left) to gliding(rect.top)
        FloatingCard(id, rect, state, actions, navMap, row = true, state.minimizeButton.on(LocalCarTheme.current), picture, Modifier.offset { IntOffset(left.value.dp.roundToPx(), top.value.dp.roundToPx()) }.sized(gliding(rect.width), gliding(rect.height)))
    }
}

/** How a card is laid out: open or [folded], and for which size. */
private data class CardForm(val folded: Boolean, val width: Dp, val height: Dp) {
    /** Another size of the same: most of it stays in its place. Minimized, a card is a strip or a narrow one, with nothing in the same place in both. */
    fun isLike(other: CardForm) = folded == other.folded && (!folded || width > height == other.width > other.height)
}

/**
 * Card [id], open or minimized, or the one with a [picture]. [row]: it stands above the bar, not in a column.
 * [button]: what it is minimized with; null: the lines between the cards ([LineBetween]). [swipes]: a swipe towards the screen's edge folds it by itself. [onOpened]: a minimized one was opened.
 *
 * Its glass glides to a new size. What is on it is laid out for that size at once, and fades in over how it was, both
 * cut off by the glass: laid out again for every size in between, the text wrapped and shrank and the parts jumped on the way.
 */
@Composable
private fun FloatingCard(id: String, rect: DashRect, state: CarUiState, actions: CarActions, navMap: @Composable (CarAppEntry, Modifier) -> Unit, row: Boolean, button: MinimizeButton?,
    picture: @Composable (Modifier) -> Unit, modifier: Modifier, swipes: Boolean = true, onOpened: () -> Unit = {}) {
    if (!foldable(id)) { Box(modifier.blocksTouch()) { picture(Modifier.fillMaxSize()) }; return }
    val small = id in state.minimizedCards
    fun fold() { actions.setCardMinimized(id, !small); if (small) onOpened() }
    Box(modifier.blocksTouch().then(if (swipes) Modifier.swipesAway(row, expand = small, ::fold) else Modifier).glass(RoundedCornerShape(LocalCarDimens.current.cardRadius))) {
        AnimatedContent(CardForm(small, rect.width.dp, rect.height.dp), Modifier.fillMaxSize(),
            transitionSpec = { if (targetState.isLike(initialState)) reshaped() else fadeThrough() }, label = "fold") { form ->
            val size = Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).size(form.width, form.height)
            CompositionLocalProvider(LocalOnCardGlass provides true) {
                if (form.folded) MinimizedCard(id, state, actions, row, button, size, ::fold)
                else CompositionLocalProvider(LocalCardControl provides button?.let { cardControl(id, it, row, form.height.value, ::fold) }) {
                    DashSlot(id, primaryMap = false, state, actions, navMap, size, compact = false)
                }
            }
        }
    }
}

/** The cards of [plan] in their [row] or column, which scrolls when there are more than fit. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingCards(state: CarUiState, actions: CarActions, navMap: @Composable (CarAppEntry, Modifier) -> Unit, plan: FloatingPlan, row: Boolean, picture: @Composable (Modifier) -> Unit, modifier: Modifier) {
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
    // To scroll to more of them, or with all in sight to pass on which one is open.
    val swiped = modifier.passesOn(row, enabled = !plan.scrolls) { back -> passedOn(plan.foldable, state.minimizedCards, back, plan.fitsTwo(row, state.minimizedCards))?.let(actions::setMinimizedCards) }
    val cards = if (LocalCarTheme.current.onePane && plan.scrolls) swiped.fadesOut(list, row) else swiped.drawnOnce()
    // It comes to rest with a whole card first, not one cut off.
    val rests = rememberSnapFlingBehavior(list, SnapPosition.Start)
    val ids = plan.cards.map { it.first }
    // A card by itself, with no line for all, has its own.
    val button = state.minimizeButton.on(LocalCarTheme.current)
    val lines = button == MinimizeButton.HANDLE && (ids.size > 1 || plan.forAll)
    val card: @Composable (Int, DashRect, Modifier) -> Unit = { i, rect, modifier ->
        val length = gliding(if (row) rect.width else rect.height)
        Box(modifier.sized(if (row) length else across, if (row) across else length)) {
            FloatingCard(ids[i], rect, state, actions, navMap, row, button.takeIf { !lines }, picture, Modifier.fillMaxSize(), swipes = !plan.forAll) { opened = ids[i] }
            if (lines && i > 0) LineBetween(row, ids, i - 1, state.minimizedCards, gap, slides = !plan.scrolls) { fold ->
                actions.setCardMinimized(fold.id, fold.small)
                if (!fold.small) opened = fold.id
            }
        }
    }
    // A knob brings some of the next card into sight too: only what is there can take its focus.
    CompositionLocalProvider(LocalBringIntoViewSpec provides PeekingAhead) {
        val apart = Arrangement.spacedBy(gap)
        if (row) LazyRow(cards, list, PaddingValues(horizontal = gap), horizontalArrangement = apart, flingBehavior = rests, userScrollEnabled = plan.scrolls, overscrollEffect = null) {
            itemsIndexed(plan.cards, { _, it -> it.first }) { i, (_, rect) -> card(i, rect, Modifier.animateItem(COMES, null, null)) }
        } else LazyColumn(cards, list, PaddingValues(start = gap, top = gap, end = gap), verticalArrangement = apart, flingBehavior = rests, userScrollEnabled = plan.scrolls, overscrollEffect = null) {
            itemsIndexed(plan.cards, { _, it -> it.first }) { i, (_, rect) -> card(i, rect, Modifier.animateItem(COMES, null, null)) }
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

/**
 * What is on the glass, as a picture of its own: that is drawn again with each frame of the map, and the text and icons,
 * which are most of the work, only when something about them changes. Nothing of it is seen outside of its bounds.
 */
private fun Modifier.drawnOnce(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }

/** [length] in dp, getting there in a moment when it changes: a card folding and the others taking its room. Better not read while composing: all of it would be, with every step. */
@Composable
private fun gliding(length: Float): State<Float> = animateFloatAsState(length, gliding(), label = "fold")

/** As [width] and [height] are now, in dp; as it comes without one. */
private fun Modifier.sized(width: State<Float>? = null, height: State<Float>? = null): Modifier = layout { measurable, constraints ->
    val (w, h) = width?.value?.dp?.roundToPx() to height?.value?.dp?.roundToPx()
    val it = measurable.measure(constraints.constrain(Constraints(w ?: 0, w ?: Constraints.Infinity, h ?: 0, h ?: Constraints.Infinity)))
    layout(it.width, it.height) { it.place(0, 0) }
}
