package net.prototux.aare.ui.car

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import net.prototux.aare.R
import net.prototux.aare.car.labelAgenda
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.CarThemeSpec
import net.prototux.aare.ui.theme.glassy

/*
 * Cards over the map fold away, each to a strip with what matters now, and the whole column to a
 * narrow one once every card in it is folded. A line at their edge does that with all of them at once.
 *
 * A line is always on the edge that moves: between two cards, or on top of one that has none beside it.
 */

/** The cards made for the glass over a map (RichCards): they leave room for the button to minimize them. */
internal val DETAILED_CARDS = setOf(DashCard.WEATHER.id, DashCard.CALENDAR.id, DashCard.MEDIA.id)

/** How a card shows that it can be minimized. A swipe over the card does it with each of them. */
enum class MinimizeButton(val id: String, @StringRes val label: Int) {
    /** An arrow in the card's upper corner. */
    CORNER("corner", R.string.minimize_button_corner),
    /** The card's name over it with the arrow at its end; all of that line is the button. */
    TITLE("title", R.string.minimize_button_title),
    /** A short line in the middle of the edge that moves, like the one that pulls up a phone's sheets: one between two cards ([LineBetween]). */
    HANDLE("handle", R.string.minimize_button_handle);

    /**
     * What a card of [theme] has if this is chosen. The lines are for the clear glass alone, where nothing else parts the
     * cards: between cards with an edge of their own, one more line in the gap looked like a mistake.
     */
    fun on(theme: CarThemeSpec): MinimizeButton = if (this == HANDLE && !theme.glassy) DEFAULT else this

    companion object {
        val DEFAULT = CORNER
        fun byId(id: String?): MinimizeButton = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/**
 * What the card here draws to be minimized with, and what that does. [row]: it stands above the bar,
 * not in a column. [makesRoom]: its content keeps clear of the
 * button; another card's is moved away from it.
 */
internal class CardControl(val button: MinimizeButton, val title: String, val row: Boolean, val makesRoom: Boolean, val minimize: () -> Unit)

/** Set around a card that can be minimized; null: it can't. */
internal val LocalCardControl = staticCompositionLocalOf<CardControl?> { null }

/** What the first line of a card leaves free at its end for the arrow in the corner. */
@Composable
internal fun cornerRoom(): Dp = if (LocalCardControl.current?.button == MinimizeButton.CORNER) 26.dp else 0.dp

/** How much there is to see of what the cards are minimized with, all of it at 1 ([minimizeButtonsSeen]). Null: it is always there. */
internal val LocalMinimizeButtonsSeen = staticCompositionLocalOf<State<Float>?> { null }

/** How long they stay after a card was minimized or opened: to do the same with the next one, or take it back. */
private const val BUTTONS_STAY_MS = 3000L

/**
 * For [LocalMinimizeButtonsSeen]: with the setting they are away until a card changes ([CarUiState.minimizedCards]), by
 * whatever means, and then for a moment. Only the drawing goes: their room, and what a finger does there, is as before, so
 * nothing moves. A car's knob needs to see where it is going: with it they stay.
 */
@Composable
internal fun minimizeButtonsSeen(state: CarUiState): State<Float>? {
    if (!state.hideMinimizeButton) return null
    val seen = remember { Animatable(0f) }
    LaunchedEffect(state) {
        var last = state.minimizedCards
        snapshotFlow { state.minimizedCards to CarFocusVisibility.keyInput }.collectLatest { (cards, knob) ->
            val changed = cards != last
            last = cards
            if (!changed && !knob && seen.value == 0f) return@collectLatest
            seen.animateTo(1f, tween(160))
            if (knob) return@collectLatest
            delay(BUTTONS_STAY_MS)
            seen.animateTo(0f, tween(700))
        }
    }
    return seen.asState()
}

/** What is drawn of such a button. */
@Composable
private fun Modifier.asSeen(): Modifier = LocalMinimizeButtonsSeen.current?.let { seen -> graphicsLayer { alpha = seen.value } } ?: this

/** Where [Arrow] points, as degrees from down. */
private const val DOWN = 0f
private const val LEFT = 90f
private const val UP = 180f
private const val RIGHT = 270f

@Composable
private fun Arrow(to: Float, modifier: Modifier = Modifier) =
    ButtonIcon(Icons.Rounded.ExpandMore, null, MaterialTheme.colorScheme.onSurfaceVariant, modifier.asSeen().size(26.dp).rotate(to))

/**
 * The button behind something much smaller, which is what gives under the finger ([springs] with the same
 * [presses]): a light on all of the button's room would be a box in the middle of the map.
 */
@Composable
private fun Modifier.wideButton(presses: MutableInteractionSource, label: String, onClick: () -> Unit) =
    carClickable(CircleShape, presses = presses, lights = false, onClick = onClick).semantics { contentDescription = label }

/** Of a card by itself, open or minimized, in the same place: on top. */
@Composable
private fun BoxScope.Handle(modifier: Modifier = Modifier) = Line(upright = false, Modifier.align(Alignment.TopCenter).padding(top = 7.dp).asSeen().then(modifier))

/** The line itself. [apart]: it lies in the gap between two cards, on the map, and has a dark edge there to be seen on a light one. */
@Composable
private fun Line(upright: Boolean, modifier: Modifier, apart: Boolean = false) =
    Box(modifier.then(if (apart) Modifier.background(backdropColor().copy(alpha = 0.55f), CircleShape).padding(2.dp) else Modifier)
        .size(if (upright) DpSize(4.dp, 44.dp) else DpSize(44.dp, 4.dp)).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), CircleShape))

/** Card [id] opens, or is minimized with [small]. */
internal data class Fold(val id: String, val small: Boolean)

/** An app's picture, or the map's, keeps its size. */
internal fun foldable(id: String) = id != APP_CARD && id != DashCard.MAP.id

/**
 * What it does to push the line after card [at] of [ids] to their end ([on]) or back to the first: the card it leaves behind
 * opens, or where that is open the one it goes to folds. Null: neither can.
 */
internal fun pushed(ids: List<String>, at: Int, small: Set<String>, on: Boolean): Fold? {
    val (grows, shrinks) = if (on) ids[at] to ids[at + 1] else ids[at + 1] to ids[at]
    return when {
        grows in small -> Fold(grows, small = false)
        shrinks !in small && foldable(shrinks) -> Fold(shrinks, small = true)
        else -> null
    }
}

/**
 * Which way a press moves the line after card [at] of [ids] to open one: 1 to their end, -1 to the first. That is to an open card, which gives the
 * room for the one the line leaves behind; between two minimized ones to the nearer open one. 0: nothing to open there.
 */
internal fun opensTo(ids: List<String>, at: Int, small: Set<String>): Int {
    val open = ids.indices.filter { ids[it] !in small }
    if (at in open && at + 1 in open || open.isEmpty()) return 0
    return if (open.minBy { if (it <= at) at - it else it - at - 1 } > at) 1 else -1
}

/**
 * The line between card [at] and the next one of [ids], in the gap between them, [gap] wide: put it at the start or on top of the second. A press
 * opens the minimized card beside it ([opensTo]); between two open ones it folds the first of them.
 * With a finger it can be pushed either way, if it [slides] ([pushed]).
 */
@Composable
internal fun BoxScope.LineBetween(row: Boolean, ids: List<String>, at: Int, small: Set<String>, gap: Dp, slides: Boolean, onFold: (Fold) -> Unit) {
    val way = opensTo(ids, at, small)
    val pressed = when {
        way != 0 -> pushed(ids, at, small, on = way > 0)
        // All minimized, there is no telling which one: a press on that card does it.
        ids[at] in small -> null
        else -> pushed(ids, at, small, on = false) ?: pushed(ids, at, small, on = true)
    }
    val presses = remember { MutableInteractionSource() }
    val room = if (row) DpSize(48.dp, 120.dp) else DpSize(120.dp, 48.dp)
    val place = if (row) Modifier.align(Alignment.CenterStart).offset(x = -(gap + room.width) / 2) else Modifier.align(Alignment.TopCenter).offset(y = -(gap + room.height) / 2)
    val label = pressed?.let { "${cardName(it.id)}: ${stringResource(if (it.small) R.string.card_minimize else R.string.card_expand)}" }
    val slid = place.size(room).then(if (slides) Modifier.passesOn(row, enabled = true) { back -> pushed(ids, at, small, on = back)?.let(onFold) } else Modifier)
    Box(if (label == null) slid else slid.wideButton(presses, label) { onFold(pressed) }, contentAlignment = Alignment.Center) {
        Line(upright = row, Modifier.asSeen().springs(presses), apart = gap > 0.dp)
    }
}

/** A card's [content] with its button to minimize it, if it has one ([LocalCardControl]). */
@Composable
internal fun CardWithControl(content: @Composable () -> Unit) {
    val control = LocalCardControl.current ?: return content()
    val to = if (control.row) DOWN else UP
    val label = stringResource(R.string.card_minimize)
    // What is drawn is small; the finger has more.
    fun Modifier.button() = carClickable(CircleShape, onClick = control.minimize).semantics { contentDescription = label }
    Box(Modifier.fillMaxSize()) {
        val away = if (control.makesRoom) 0.dp else when (control.button) {
            MinimizeButton.CORNER -> 16.dp
            MinimizeButton.TITLE -> 28.dp
            MinimizeButton.HANDLE -> 8.dp
        }
        Box(Modifier.fillMaxSize().padding(top = away), propagateMinConstraints = true) { content() }
        when (control.button) {
            MinimizeButton.CORNER -> Box(Modifier.align(Alignment.TopEnd).size(64.dp).button()) {
                Arrow(to, Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp))
            }
            MinimizeButton.TITLE -> Row(Modifier.fillMaxWidth().height(48.dp).button().padding(start = 16.dp, end = 10.dp, top = 8.dp)) {
                Text(control.title, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium.copy(fontSize = 16.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Arrow(to)
            }
            MinimizeButton.HANDLE -> {
                val presses = remember { MutableInteractionSource() }
                Box(Modifier.align(Alignment.TopCenter).size(120.dp, 48.dp).wideButton(presses, label, control.minimize)) {
                    Handle(Modifier.springs(presses))
                }
            }
        }
    }
}

/**
 * The line for all the cards together, on the edge of theirs that moves when they are all minimized: over a [row], at
 * the side of a column. It brings them back too, once [all] are minimized. The finger has some of the map beside it as well.
 */
@Composable
internal fun AllCardsLine(row: Boolean, all: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val label = stringResource(if (all) R.string.cards_expand_all else R.string.cards_minimize_all)
    val presses = remember { MutableInteractionSource() }
    val room = if (row) DpSize(120.dp, 48.dp) else DpSize(48.dp, 120.dp)
    Box(modifier.size(room).swipesAway(row, expand = all, onClick).wideButton(presses, label, onClick), contentAlignment = Alignment.Center) { Line(upright = !row, Modifier.asSeen().springs(presses)) }
}

/** The same on top of a panel that came up from the bar: a tap, or a swipe down, puts it away. */
@Composable
internal fun PanelLine(onClose: () -> Unit) {
    val label = stringResource(R.string.common_close)
    val presses = remember { MutableInteractionSource() }
    Box(Modifier.size(160.dp, 32.dp).swipesAway(row = true, expand = false, onClose).wideButton(presses, label, onClose), contentAlignment = Alignment.Center) { Line(upright = false, Modifier.springs(presses)) }
}

/** What stays minimized when all of [ids] are brought back from [small]: what was [before], or nothing if they all were then too. */
internal fun broughtBack(ids: List<String>, small: Set<String>, before: Set<String>): Set<String> =
    small - ids.toSet() + if (before.containsAll(ids)) emptySet() else before.intersect(ids.toSet())

/**
 * What is minimized after a swipe along [ids], which are all in sight: the next one that is minimized after an open one
 * opens, and the first open one folds; not if it was the only one and [two] have the room to be open side by side.
 * [back]: from the other end. Null: there is none to open that way.
 */
internal fun passedOn(ids: List<String>, small: Set<String>, back: Boolean, two: Boolean): Set<String>? {
    val ahead = (if (back) ids.reversed() else ids).dropWhile { it in small }
    val next = ahead.firstOrNull { it in small } ?: return null
    return if (two && ids.count { it !in small } == 1) small - next else small - next + ahead.first()
}

/** How far the title over a card moves its content down; the card's own padding leaves the rest of its room. */
@Composable
internal fun titleRoom(): Dp = if (LocalCardControl.current?.button == MinimizeButton.TITLE) 22.dp else 0.dp

/**
 * A swipe here towards the screen's edge minimizes what is here, or with [expand] one away from there
 * brings it back. The other way the cards scroll: a column's edge is at the side, a [row]'s at the bottom.
 */
@Composable
internal fun Modifier.swipesAway(row: Boolean, expand: Boolean, onSwipe: () -> Unit): Modifier {
    val mirrored = !row && LocalLayoutDirection.current == LayoutDirection.Rtl
    val sign = if (expand != mirrored) -1f else 1f
    val least = with(LocalDensity.current) { 36.dp.toPx() }
    var moved by remember { mutableFloatStateOf(0f) }
    return draggable(rememberDraggableState { moved += it }, if (row) Orientation.Vertical else Orientation.Horizontal, onDragStarted = { moved = 0f }, onDragStopped = { if (moved * sign > least) onSwipe() })
}

/**
 * A swipe along the [row] or the column of cards while there is nothing to scroll to ([enabled]). They give a
 * little under the finger and spring back, so that it's felt also where nothing comes of it.
 */
@Composable
internal fun Modifier.passesOn(row: Boolean, enabled: Boolean, onSwipe: (back: Boolean) -> Unit): Modifier {
    val mirrored = row && LocalLayoutDirection.current == LayoutDirection.Rtl
    val (least, give) = with(LocalDensity.current) { 36.dp.toPx() to 20.dp.toPx() }
    val scope = rememberCoroutineScope()
    val pulled = remember { Animatable(0f) }
    var moved by remember { mutableFloatStateOf(0f) }
    val state = rememberDraggableState { moved += it; scope.launch { pulled.snapTo((moved * 0.3f).coerceIn(-give, give)) } }
    return draggable(state, if (row) Orientation.Horizontal else Orientation.Vertical, enabled, onDragStarted = { moved = 0f }, onDragStopped = {
        if (abs(moved) > least) onSwipe((moved > 0f) != mirrored)
        scope.launch { pulled.animateTo(0f, gliding()) }
    }).graphicsLayer { if (row) translationX = pulled.value else translationY = pulled.value }
}

/**
 * Card [id] minimized: a strip across, or a narrow card where it's higher than wide. A press
 * anywhere but on the music's own buttons brings the card back. [button]: what it shows for that; null: nothing, the lines
 * between the cards do ([LineBetween]).
 */
@Composable
internal fun MinimizedCard(id: String, state: CarUiState, actions: CarActions, row: Boolean, button: MinimizeButton?, modifier: Modifier, onExpand: () -> Unit) {
    val expand = stringResource(R.string.card_expand)
    Card(modifier.semantics { contentDescription = expand }, onClick = onExpand) {
        if (id == DashCard.MEDIA.id) MediaBackground(state.nowPlaying)
        val glow = when (id) {
            DashCard.WEATHER.id -> state.weather?.let { Sky.of(it.code).glow(it.day) }
            else -> null
        }
        // One without a small form of its own says the most important thing it has to.
        val brief = brief(id, state)
        BoxWithConstraints(Modifier.fillMaxSize().glow(glow)) {
            val handle = button == MinimizeButton.HANDLE
            val arrow = button != null && !handle
            if (handle) Handle()
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize().padding(start = 14.dp, top = if (handle) 4.dp else 0.dp, end = if (arrow) 8.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    when (id) {
                        DashCard.WEATHER.id -> WeatherStrip(state, Modifier.weight(1f))
                        DashCard.CALENDAR.id -> CalendarStrip(state, Modifier.weight(1f))
                        DashCard.MEDIA.id -> MediaStrip(state, actions, Modifier.weight(1f))
                        else -> if (brief != null) BriefStrip(brief, Modifier.weight(1f)) else Picture(id, state, Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp))
                    }
                    if (arrow) Arrow(if (row) UP else DOWN)
                }
            } else {
                if (arrow) Arrow(if (row) RIGHT else LEFT, Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
                val under = if (arrow) 32.dp else if (handle) 14.dp else 0.dp
                val height = maxHeight - under
                Box(Modifier.fillMaxSize().padding(top = under)) {
                    when (id) {
                        DashCard.WEATHER.id -> WeatherTile(state, height)
                        DashCard.CALENDAR.id -> CalendarTile(state, height)
                        DashCard.MEDIA.id -> MediaTile(state, actions, height)
                        else -> if (brief != null) BriefTile(brief, height) else Picture(id, state, Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp, bottom = 10.dp))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- what the other cards say

/** A card in short: one [value] and what it is ([label]), with a picture. [number]: large, and the label beside it. */
private class Brief(val value: String, val label: String?, val number: Boolean, /** On a narrow card. */ val short: String = value, /** Instead of the label, those that fit. */ val parts: List<String> = listOfNotNull(label), val icon: @Composable (Dp) -> Unit)

private fun iconBrief(icon: ImageVector, value: String, label: String?, number: Boolean = false, short: String = value) =
    Brief(value, label, number, short) { size -> Icon(icon, null, Modifier.size(size * 0.72f), tint = MaterialTheme.colorScheme.primary) }

/** Card [id] in short; null for the detailed ones, and for those that are a picture at any size ([Picture]). */
@Composable
private fun brief(id: String, state: CarUiState): Brief? {
    val name = cardName(id)
    return when (DashCard.byId(id)) {
        DashCard.CLOCK -> if (state.clockFace != null) null else {
            val now = minuteNow()
            Brief(DateFormat.format(if (DateFormat.is24HourFormat(LocalContext.current)) "H:mm" else "h:mm", now).toString(), DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEMMMd"), now).toString(), number = true) {}
        }
        DashCard.PHONE -> rememberPhoneStatus().let { status ->
            Brief(status?.let { "${it.battery}%" } ?: "–", null, number = true) { size ->
                Column(Modifier.width(size), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                    if (status != null) {
                        BatteryGauge(status.battery, status.charging, number = false)
                        NetworkStatusIcons(status)
                    }
                }
            }
        }
        DashCard.SPEED -> {
            val miles = usesMiles()
            iconBrief(Icons.Rounded.Speed, shownSpeed(miles) ?: "–", stringResource(if (miles) R.string.dash_speed_mph else R.string.dash_speed_kmh), number = true)
        }
        DashCard.CAR -> iconBrief(Icons.Rounded.DirectionsCar, net.prototux.aare.obdapp.ObdApp.snapshot.collectAsState().value.readings?.speed?.let { "%.0f".format(it) } ?: "–",
            stringResource(R.string.unit_kmh), number = true)
        DashCard.VEHICLE -> carReadings(state.carInfo).let { all ->
            val first = all.firstOrNull() ?: return@let iconBrief(Icons.Rounded.DirectionsCar, name, null)
            // The first is large, and tells by its icon what it is; the next two are beside it.
            val more = all.drop(1).filter { it.value.length <= 8 }.take(2).map { it.full }
            Brief(first.full, first.label, number = first.value.length <= 5, short = first.full, parts = more.ifEmpty { listOf(first.label) }) { size ->
                Icon(iconOf(first), first.label, Modifier.size(size * 0.72f), tint = toneColor(first.tone) ?: MaterialTheme.colorScheme.primary)
            }
        }
        DashCard.TRIP -> currentTurn(state).let { turn ->
            Brief(turn?.distance ?: turn?.road ?: stringResource(R.string.dash_trip_none), turn?.road?.takeIf { turn.distance != null }, number = false) { size -> TurnArrow(state, size.value.toInt()) }
        }
        DashCard.NOTIFICATION -> state.history.firstOrNull().let { latest ->
            iconBrief(Icons.Rounded.Notifications, latest?.title ?: name, latest?.let { if (state.drivingRestricted) stringResource(R.string.notif_new_message_placeholder) else it.text })
        }
        DashCard.HOME -> state.home.tiles.firstOrNull().let { tile ->
            iconBrief(Icons.Rounded.Home, tile?.let { listOfNotNull(it.value ?: "—", it.unit.ifBlank { null }).joinToString(" ") } ?: name, tile?.label)
        }
        DashCard.QUEUE -> {
            val next = state.mediaQueue.let { queue -> queue.getOrNull(queue.indexOfFirst { it.current } + 1) }
            iconBrief(Icons.AutoMirrored.Rounded.QueueMusic, next?.title ?: name, next?.let { stringResource(R.string.dash_queue_title) })
        }
        else -> null
    }
}

/** A card that is a picture and stays one when it's small: the music's bars, the user's own cards and clock. */
@Composable
private fun Picture(id: String, state: CarUiState, modifier: Modifier) {
    val face = if (id == DashCard.CLOCK.id) state.clockFace else FaceCard.of(id)?.let { state.faces[it.faceId] }
    if (face != null) FaceView(face, state, modifier, background = false)
    else if (id == DashCard.VISUALIZER.id) LocalDashCardHooks.current.visualizer(modifier, LocalCardChannel.current, LocalCardBars.current)
}

@Composable
private fun BriefStrip(brief: Brief, modifier: Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.widthIn(min = 4.dp), contentAlignment = Alignment.Center) { brief.icon(44.dp) }
    if (brief.number) {
        Text(brief.value, Modifier.padding(horizontal = 12.dp), style = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Light), color = scheme.onSurface, maxLines = 1)
        if (brief.parts.isNotEmpty()) WholeParts(brief.parts, MaterialTheme.typography.labelLarge, Modifier.weight(1f), color = scheme.onSurfaceVariant, minSize = 13.sp)
    } else Column(Modifier.weight(1f).padding(start = 12.dp)) {
        Text(brief.value, style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, lineHeight = 24.sp), color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (brief.parts.isNotEmpty()) WholeParts(brief.parts, MaterialTheme.typography.labelMedium.copy(fontSize = 15.sp), color = scheme.onSurfaceVariant)
    }
}

@Composable
private fun BriefTile(brief: Brief, height: Dp) = Tile(height, picture = { brief.icon(52.dp) }) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (brief.number) FitText(brief.short, TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Light), color = scheme.onSurface, minSize = 18.sp, textAlign = TextAlign.Center)
        else Text(brief.short, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 20.sp), color = scheme.onSurface,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (brief.parts.isNotEmpty()) WholeParts(brief.parts, MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), color = scheme.onSurfaceVariant,
            maxLines = if (height >= TALL_TILE) 2 else 1, textAlign = TextAlign.Center)
    }
}

// ---------------------------------------------------------------- strips

/** The picture a strip begins with: as wide in each, so that their words begin on one line, one strip under another. */
@Composable
private fun StripPicture(content: @Composable () -> Unit) = Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) { content() }

@Composable
private fun WeatherStrip(state: CarUiState, modifier: Modifier) {
    val weather = state.weather ?: return
    val sky = Sky.of(weather.code)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        StripPicture { SkyArt(sky, weather.day, Modifier.size(48.dp)) }
        Text("${weather.temperature}°", Modifier.padding(horizontal = 12.dp), style = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Light), color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        FitText(stringResource(sky.label), MaterialTheme.typography.labelLarge, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, minSize = 14.sp)
    }
}

@Composable
private fun CalendarStrip(state: CarUiState, modifier: Modifier) {
    val now = minuteNow()
    val next = nextOnAgenda(state, now)
    val scheme = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        StripPicture { DateLeaf(now, 54.dp) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            if (next != null) FitText(listOfNotNull(eventWhen(next, LocalContext.current, short = true), startsIn(next.event, now)).joinToString(" · "),
                MaterialTheme.typography.labelMedium.copy(fontSize = 16.sp), color = scheme.primary, minSize = 13.sp)
            Text(next?.event?.title ?: stringResource(R.string.dash_no_events), style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, lineHeight = 24.sp),
                color = if (next == null) scheme.onSurfaceVariant else scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MediaStrip(state: CarUiState, actions: CarActions, modifier: Modifier) {
    val np = state.nowPlaying
    val scheme = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        StripPicture { Art(np, 48) }
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp)) {
            Text(np?.title ?: state.app(state.activeMediaAppId)?.label ?: stringResource(R.string.media_fallback_label),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 22.sp), color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(np?.subtitle ?: stringResource(R.string.media_nothing_playing), style = MaterialTheme.typography.labelMedium.copy(fontSize = 15.sp, lineHeight = 18.sp),
                color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlayPause(state, actions)
    }
}

/** As wide as the strip allows, and as high as it is. */
@Composable
private fun PlayPause(state: CarUiState, actions: CarActions) =
    RoundIcon(if (state.nowPlaying?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(R.string.media_action_play_pause), filled = false, size = 64.dp) { actions.mediaPlayPause() }

// ---------------------------------------------------------------- narrow cards

/** One as high as this has room for more than its picture and what goes with it. */
private val TALL_TILE = 190.dp

/**
 * A narrow card in the [height] under its button: a [picture], what goes [with] it, and in a tall one [more]. Each
 * has the same place in all of them, whatever its own size: side by side they are on one line.
 */
@Composable
private fun Tile(height: Dp, picture: @Composable () -> Unit, more: (@Composable () -> Unit)? = null, with: @Composable () -> Unit) {
    val tall = height >= TALL_TILE
    Column(Modifier.fillMaxSize().padding(top = if (tall) 14.dp else ((height - TILE_PICTURE - TILE_WITH) / 2).coerceAtLeast(0.dp)), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(TILE_PICTURE), contentAlignment = Alignment.Center) { picture() }
        Box(Modifier.heightIn(min = TILE_WITH), contentAlignment = Alignment.Center) { with() }
        if (tall && more != null) more()
    }
}

private val TILE_PICTURE = 72.dp
private val TILE_WITH = 64.dp

@Composable
private fun WeatherTile(state: CarUiState, height: Dp) {
    val weather = state.weather ?: return
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    Tile(height, picture = { SkyArt(Sky.of(weather.code), weather.day, Modifier.size(64.dp)) }, more = {
        forecastShown(weather.hours, ((height - 156.dp) / 26.dp).toInt().coerceIn(0, 4)).forEach { hour ->
            Row(Modifier.width(74.dp).height(26.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(hourLabel(hour.startMs, context), style = MaterialTheme.typography.labelMedium.copy(fontSize = 15.sp), color = scheme.onSurfaceVariant, maxLines = 1)
                Text("${hour.temperature}°", style = MaterialTheme.typography.labelMedium.copy(fontSize = 17.sp), color = scheme.onSurface, maxLines = 1)
            }
        }
    }) {
        Text("${weather.temperature}°", style = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Light), color = scheme.onSurface, maxLines = 1)
    }
}

@Composable
private fun CalendarTile(state: CarUiState, height: Dp) {
    val now = minuteNow()
    val next = nextOnAgenda(state, now)
    val scheme = MaterialTheme.colorScheme
    Tile(height, picture = { DateLeaf(now, 68.dp) }, more = {
        if (next != null) Text(next.event.title, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium.copy(fontSize = 16.sp, lineHeight = 19.sp), color = scheme.onSurface,
            textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }) {
        if (next != null) FitText(eventWhen(next, LocalContext.current, short = true), MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp), Modifier.padding(horizontal = 8.dp),
            color = scheme.primary, minSize = 13.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun MediaTile(state: CarUiState, actions: CarActions, height: Dp) = Tile(height, picture = { Art(state.nowPlaying, 64) }, more = {
    if (height >= 220.dp) RoundIcon(Icons.Rounded.SkipNext, stringResource(R.string.media_action_next), filled = false, size = 64.dp) { actions.mediaNext() }
}) { PlayPause(state, actions) }

/** The event the small calendar shows: the first one still ahead today, else the first there is. */
private fun nextOnAgenda(state: CarUiState, now: Long) =
    labelAgenda(state.nextEvents.ifEmpty { state.laterEvents }, now, TimeZone.getDefault()).firstOrNull()
