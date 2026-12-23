package net.prototux.aare.ui.car

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import java.util.TimeZone
import net.prototux.aare.R
import net.prototux.aare.car.CarData
import net.prototux.aare.car.labelAgenda
import net.prototux.aare.ui.theme.ButtonIcon

/*
 * Cards over the map fold away, each to a strip with what matters now, and the whole column to a
 * narrow one once every card in it is folded.
 */

/** The cards made for the glass over a map (RichCards): they leave room for the button to minimize them. */
internal val DETAILED_CARDS = setOf(DashCard.WEATHER.id, DashCard.CALENDAR.id, DashCard.MEDIA.id)

/** How a card shows that it can be minimized. A swipe over the card does it with each of them. */
enum class MinimizeButton(val id: String, @StringRes val label: Int) {
    /** An arrow in the card's upper corner. */
    CORNER("corner", R.string.minimize_button_corner),
    /** The card's name over it with the arrow at its end; all of that line is the button. */
    TITLE("title", R.string.minimize_button_title),
    /** A short line in the middle of the upper edge, like the one that pulls up a phone's sheets. */
    HANDLE("handle", R.string.minimize_button_handle);

    companion object {
        val DEFAULT = CORNER
        fun byId(id: String?): MinimizeButton = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/**
 * What the card here draws to be minimized with, and what that does. [row]: it stands above the bar,
 * not in a column. [makesRoom]: its content keeps clear of the button; another card's is moved down.
 */
internal class CardControl(val button: MinimizeButton, val title: String, val row: Boolean, val makesRoom: Boolean, val minimize: () -> Unit)

/** Set around a card that can be minimized; null: it can't. */
internal val LocalCardControl = staticCompositionLocalOf<CardControl?> { null }

/** What the first line of a card leaves free at its end for the arrow in the corner. */
@Composable
internal fun cornerRoom(): Dp = if (LocalCardControl.current?.button == MinimizeButton.CORNER) 26.dp else 0.dp

/** Where [Arrow] points, as degrees from down. */
private const val DOWN = 0f
private const val LEFT = 90f
private const val UP = 180f
private const val RIGHT = 270f

@Composable
private fun Arrow(to: Float, modifier: Modifier = Modifier) =
    ButtonIcon(Icons.Rounded.ExpandMore, null, MaterialTheme.colorScheme.onSurfaceVariant, modifier.size(26.dp).rotate(to))

@Composable
private fun Handle(modifier: Modifier) =
    Box(modifier.size(44.dp, 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), CircleShape))

/** A card's [content] with its button to minimize it, if it has one ([LocalCardControl]). */
@Composable
internal fun CardWithControl(content: @Composable () -> Unit) {
    val control = LocalCardControl.current ?: return content()
    val to = if (control.row) DOWN else UP
    val label = stringResource(R.string.card_minimize)
    // What is drawn is small; the finger has more.
    fun Modifier.button() = carClickable(CircleShape, onClick = control.minimize).semantics { contentDescription = label }
    Box(Modifier.fillMaxSize()) {
        val below = if (control.makesRoom) 0.dp else when (control.button) {
            MinimizeButton.CORNER -> 16.dp
            MinimizeButton.TITLE -> 28.dp
            MinimizeButton.HANDLE -> 8.dp
        }
        Box(Modifier.fillMaxSize().padding(top = below), propagateMinConstraints = true) { content() }
        when (control.button) {
            MinimizeButton.CORNER -> Box(Modifier.align(Alignment.TopEnd).size(64.dp).button()) {
                Arrow(to, Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp))
            }
            MinimizeButton.TITLE -> Row(Modifier.fillMaxWidth().height(48.dp).button().padding(start = 16.dp, end = 10.dp, top = 8.dp)) {
                Text(control.title, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium.copy(fontSize = 16.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Arrow(to)
            }
            MinimizeButton.HANDLE -> Box(Modifier.align(Alignment.TopCenter).size(120.dp, 48.dp).button()) {
                Handle(Modifier.align(Alignment.TopCenter).padding(top = 7.dp))
            }
        }
    }
}

/** How far the title over a card moves its content down; the card's own padding leaves the rest of its room. */
@Composable
internal fun titleRoom(): Dp = if (LocalCardControl.current?.button == MinimizeButton.TITLE) 22.dp else 0.dp

/**
 * A swipe over the card towards the screen's edge minimizes it, or with [expand] one away from there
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
 * Card [id] minimized: a strip across, or a narrow card where it's higher than wide. A press
 * anywhere but on the music's own buttons brings the card back.
 */
@Composable
internal fun MinimizedCard(id: String, state: CarUiState, actions: CarActions, row: Boolean, modifier: Modifier, onExpand: () -> Unit) {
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
            val height = maxHeight
            val handle = state.minimizeButton == MinimizeButton.HANDLE
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize().padding(start = 14.dp, end = if (handle) 14.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    when (id) {
                        DashCard.WEATHER.id -> WeatherStrip(state, Modifier.weight(1f))
                        DashCard.CALENDAR.id -> CalendarStrip(state, Modifier.weight(1f))
                        DashCard.MEDIA.id -> MediaStrip(state, actions, Modifier.weight(1f))
                        else -> if (brief != null) BriefStrip(brief, Modifier.weight(1f)) else Picture(id, state, Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp))
                    }
                    if (!handle) Arrow(if (row) UP else DOWN)
                }
                // Where the open cards have it: at the lower edge it would double the next card's.
                if (handle) Handle(Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
            } else {
                Column(Modifier.fillMaxSize().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!handle) Arrow(if (row) RIGHT else LEFT)
                    Column(Modifier.weight(1f), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
                        when (id) {
                            DashCard.WEATHER.id -> WeatherTile(state, height)
                            DashCard.CALENDAR.id -> CalendarTile(state, height)
                            DashCard.MEDIA.id -> MediaTile(state, actions, height)
                            else -> if (brief != null) BriefTile(brief, height) else Picture(id, state, Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp))
                        }
                    }
                }
                // It opens to the side.
                if (handle) Box(Modifier.align(Alignment.CenterStart).padding(start = 4.dp).size(4.dp, 44.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), CircleShape))
            }
        }
    }
}

// ---------------------------------------------------------------- what the other cards say

/** A card in short: one [value] and what it is ([label]), with a picture. [number]: large, and the label beside it. */
private class Brief(val value: String, val label: String?, val number: Boolean, /** On a narrow card. */ val short: String = value, val icon: @Composable (Dp) -> Unit)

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
                        val color = MaterialTheme.colorScheme.onSurface
                        BatteryGauge(status.battery, status.charging, color, color.copy(alpha = 0.25f))
                        NetworkStatusIcons(status)
                    }
                }
            }
        }
        DashCard.SPEED -> {
            val miles = usesMiles()
            val speed = CarData.state.collectAsState().value.speed?.value?.metersPerSecond
            iconBrief(Icons.Rounded.Speed, speed?.let { "%.0f".format(it * if (miles) 2.23694f else 3.6f) } ?: "–", stringResource(if (miles) R.string.dash_speed_mph else R.string.dash_speed_kmh), number = true)
        }
        DashCard.CAR -> iconBrief(Icons.Rounded.DirectionsCar, net.prototux.aare.obdapp.ObdApp.snapshot.collectAsState().value.readings?.speed?.let { "%.0f".format(it) } ?: "–",
            stringResource(R.string.unit_kmh), number = true)
        DashCard.VEHICLE -> vehicleRows(CarData.state.collectAsState().value).firstOrNull().let { row ->
            iconBrief(Icons.Rounded.DirectionsCar, row?.second ?: name, row?.first, short = (row?.second ?: name).substringBefore(" · "))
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
        if (brief.label != null) FitText(brief.label, MaterialTheme.typography.labelLarge, Modifier.weight(1f), color = scheme.onSurfaceVariant, minSize = 13.sp)
    } else Column(Modifier.weight(1f).padding(start = 12.dp)) {
        Text(brief.value, style = MaterialTheme.typography.titleMedium.copy(fontSize = 19.sp, lineHeight = 24.sp), color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (brief.label != null) Text(brief.label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 15.sp, lineHeight = 19.sp), color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BriefTile(brief: Brief, height: Dp) {
    val scheme = MaterialTheme.colorScheme
    brief.icon(52.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (brief.number) FitText(brief.short, TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Light), color = scheme.onSurface, minSize = 18.sp, textAlign = TextAlign.Center)
        else Text(brief.short, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 20.sp), color = scheme.onSurface,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (brief.label != null) Text(brief.label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp, lineHeight = 17.sp), color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center, maxLines = if (height >= 190.dp) 2 else 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------- strips

@Composable
private fun WeatherStrip(state: CarUiState, modifier: Modifier) {
    val weather = state.weather ?: return
    val sky = Sky.of(weather.code)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        SkyArt(sky, weather.day, Modifier.size(48.dp))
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
        DateLeaf(now, 54.dp)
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
        Art(np, 48)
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

@Composable
private fun WeatherTile(state: CarUiState, height: Dp) {
    val weather = state.weather ?: return
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        SkyArt(Sky.of(weather.code), weather.day, Modifier.size(56.dp))
        Text("${weather.temperature}°", style = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Light), color = scheme.onSurface, maxLines = 1)
    }
    val hours = forecastShown(weather.hours, ((height - 160.dp) / 26.dp).toInt().coerceIn(0, 3))
    if (hours.isNotEmpty()) Column {
        hours.forEach { hour ->
            Row(Modifier.width(74.dp).height(26.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(hourLabel(hour.startMs, context), style = MaterialTheme.typography.labelMedium.copy(fontSize = 15.sp), color = scheme.onSurfaceVariant, maxLines = 1)
                Text("${hour.temperature}°", style = MaterialTheme.typography.labelMedium.copy(fontSize = 17.sp), color = scheme.onSurface, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CalendarTile(state: CarUiState, height: Dp) {
    val now = minuteNow()
    val next = nextOnAgenda(state, now)
    val scheme = MaterialTheme.colorScheme
    DateLeaf(now, 72.dp)
    if (next != null) Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        FitText(eventWhen(next, LocalContext.current, short = true), MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp), color = scheme.primary, minSize = 13.sp, textAlign = TextAlign.Center)
        if (height >= 200.dp) Text(next.event.title, style = MaterialTheme.typography.labelMedium.copy(fontSize = 16.sp, lineHeight = 19.sp), color = scheme.onSurface,
            textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MediaTile(state: CarUiState, actions: CarActions, height: Dp) {
    Art(state.nowPlaying, 60)
    PlayPause(state, actions)
    if (height >= 240.dp) RoundIcon(Icons.Rounded.SkipNext, stringResource(R.string.media_action_next), filled = false, size = 64.dp) { actions.mediaNext() }
}

/** The event the small calendar shows: the first one still ahead today, else the first there is. */
private fun nextOnAgenda(state: CarUiState, now: Long) =
    labelAgenda(state.nextEvents.ifEmpty { state.laterEvents }, now, TimeZone.getDefault()).firstOrNull()
