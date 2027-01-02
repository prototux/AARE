package net.prototux.aare.ui.car

import androidx.compose.ui.unit.sp
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import net.prototux.aare.R
import net.prototux.aare.car.AgendaDay
import net.prototux.aare.car.AgendaItem
import net.prototux.aare.car.NextEvent
import net.prototux.aare.car.Weather
import net.prototux.aare.car.labelAgenda
import net.prototux.aare.ui.theme.LocalCarDimens
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** WMO weather codes (Open-Meteo) to an icon. */
internal fun weatherIcon(w: Weather): ImageVector = when (w.code) {
    0, 1 -> if (w.day) Icons.Rounded.WbSunny else Icons.Rounded.NightsStay
    in 51..67, in 80..82 -> Icons.Rounded.Umbrella
    in 71..77, 85, 86 -> Icons.Rounded.AcUnit
    in 95..99 -> Icons.Rounded.Thunderstorm
    else -> Icons.Rounded.Cloud
}

/** The temperature and sky, next to the clock like Android Auto's. */
@Composable
internal fun WeatherChip(weather: Weather?) {
    val w = weather ?: return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(weatherIcon(w), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
        Text("${w.temperature}${w.unit}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** The weather as a dashboard card: the sky and the temperature, big. */
@Composable
internal fun WeatherCard(weather: Weather) {
    if (LocalDashFit.current) FittedWeatherCard(weather) else Row(Modifier.fillMaxSize().padding(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(weatherIcon(weather), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(72.dp))
        Spacer(Modifier.width(16.dp))
        Text("${weather.temperature}${weather.unit}", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** [WeatherCard] on a saved layout: it grows with the card. */
@Composable
private fun FittedWeatherCard(weather: Weather) = BoxWithConstraints(Modifier.fillMaxSize().padding(cardPadding(12.dp)), contentAlignment = Alignment.Center) {
    // The icon and the temperature grow with the card: side by side when it's wide, stacked when it's tall.
    val tall = maxHeight > maxWidth * 0.9f
    val s = if (tall) cardScale(maxWidth, maxHeight, 160f, 200f, hi = 3.5f) else cardScale(maxWidth, maxHeight, 190f, 100f, hi = 3.5f)
    val icon: @Composable () -> Unit = { Icon(weatherIcon(weather), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size((56 * s).dp)) }
    val temp: @Composable () -> Unit = {
        FitText("${weather.temperature}${weather.unit}", MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface,
            maxSize = (44 * s).sp, minSize = 14.sp)
    }
    if (tall) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { icon(); Spacer(Modifier.height(6.dp)); temp() }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) { icon(); Spacer(Modifier.width((12 * s).dp)); temp() }
    }
}

/**
 * The calendar card: one event looks as it always has ([CalendarCard], with its day when it isn't
 * today); more than one (Settings.dashboard.calendarAgendaCount > 1) becomes an agenda, each row labelled
 * with its day ("today", "tomorrow", or the weekday) and time, still with a shortcut to navigate
 * where it has a place. Only the rows the card's height holds are shown.
 */
@Composable
internal fun CalendarAgendaCard(events: List<NextEvent>, onNavigate: (String) -> Unit, onDismiss: (NextEvent) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val items = remember(events) { labelAgenda(events, System.currentTimeMillis(), TimeZone.getDefault()) }
    val rowHeight = LocalCarDimens.current.touchTarget
    BoxWithConstraints(modifier) {
        // As many rows as the card's height holds (each the navigate button's touch target tall),
        // never a clipped one; room for one only, or one event: the single-event card.
        val rows = agendaRowsThatFit(maxHeight, rowHeight, padding = cardPad(AGENDA_PADDING), spacing = AGENDA_SPACING)
        val first = items.first()
        if (items.size == 1 || rows <= 1) {
            // A later day's event says which day; today's keeps the card's usual time (or "Today").
            CalendarCard(first.event, onNavigate, { onDismiss(first.event) }, Modifier.fillMaxSize(), whenLabel = agendaWhen(first, context).takeIf { first.day != AgendaDay.Today })
        } else {
            AgendaRows(items.take(rows), rowHeight, maxWidth, context, onNavigate, onDismiss)
        }
    }
}

private val AGENDA_PADDING = 16.dp
private val AGENDA_SPACING = 8.dp

/** How many agenda rows of [rowHeight] fit in [height], inside [padding] (top and bottom) and [spacing] apart. */
internal fun agendaRowsThatFit(height: Dp, rowHeight: Dp, padding: Dp, spacing: Dp): Int =
    ((height - padding * 2 + spacing) / (rowHeight + spacing)).toInt().coerceAtLeast(0)

@Composable
private fun AgendaRows(items: List<AgendaItem>, rowHeight: Dp, width: Dp, context: Context, onNavigate: (String) -> Unit, onDismiss: (NextEvent) -> Unit) {
    Column(Modifier.padding(cardPadding(start = 20.dp, top = AGENDA_PADDING, end = 8.dp, bottom = AGENDA_PADDING)), verticalArrangement = Arrangement.spacedBy(AGENDA_SPACING)) {
        items.forEach { item ->
            Row(Modifier.fillMaxWidth().height(rowHeight), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(agendaWhen(item, context), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(skinCase(item.event.title), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val hasPlace = item.event.location.isNotBlank()
                if (hasPlace) {
                    RoundIcon(Icons.Rounded.Navigation, stringResource(R.string.dash_event_navigate), filled = false) { onNavigate(item.event.location) }
                }
                if (dismissFits(width - 28.dp - if (hasPlace) rowHeight else 0.dp, rowHeight))
                    RoundIcon(Icons.Rounded.Close, stringResource(R.string.common_dismiss), filled = false) { onDismiss(item.event) }
            }
        }
    }
}

/** Whether a dismiss button [touch] wide leaves an event's text enough of [width] to read. Without room, the event has none. */
internal fun dismissFits(width: Dp, touch: Dp): Boolean = width - touch >= 110.dp

/** "Today", "Tomorrow", or the weekday: the day of an event. */
internal fun agendaDay(item: AgendaItem, context: Context): String =
    when (val d = item.day) {
        AgendaDay.Today -> context.getString(R.string.dash_event_today)
        AgendaDay.Tomorrow -> context.getString(R.string.dash_agenda_tomorrow)
        is AgendaDay.Later -> Calendar.getInstance(Locale.getDefault()).apply { set(Calendar.DAY_OF_WEEK, d.dayOfWeek) }
            .getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault()) ?: ""
    }

/** "Today", "Tomorrow · 3:00 PM"...: the agenda row's day and (for a timed event) its time. */
private fun agendaWhen(item: AgendaItem, context: Context): String {
    val day = agendaDay(item, context)
    return if (item.event.allDay) day else "$day · " + DateFormat.getTimeFormat(context).format(item.event.startMs)
}

/** The next calendar event, with a shortcut to navigate to its place and a button to dismiss it. */
@Composable
internal fun CalendarCard(event: NextEvent, onNavigate: (String) -> Unit, onDismiss: () -> Unit, modifier: Modifier, whenLabel: String? = null) {
    val context = LocalContext.current
    val time = whenLabel ?: if (event.allDay) stringResource(R.string.dash_event_today) else DateFormat.getTimeFormat(context).format(event.startMs)
    // A narrow card (a saved layout) gets less padding and a time that shrinks to fit; at the
    // automatic layout's sizes it's as it always was.
    BoxWithConstraints(modifier) {
        val narrow = LocalDashFit.current && maxWidth < 220.dp
        val touch = LocalCarDimens.current.touchTarget
        // On a round card the button moves in with the text, clear of the corner.
        val inset = LocalCardInset.current
        val endPad = maxOf(if (narrow) 4.dp else 24.dp, inset.horizontal)
        val dismissable = dismissFits(maxWidth - maxOf(if (narrow) 14.dp else 24.dp, inset.horizontal) - inset.horizontal, touch)
        // Overlay the 76 dp dismiss button in the top-end corner so the header row keeps its
        // original height (a short card with a 2-line title and location stays unclipped), while
        // reserving horizontal space beside the time and title so text never draws under the X.
        val clearDismiss = if (dismissable) (touch + inset.horizontal - endPad).coerceAtLeast(0.dp) else 0.dp
        Column(
            Modifier.fillMaxSize().padding(if (narrow) cardPadding(start = 14.dp, top = 12.dp, end = 4.dp, bottom = 14.dp) else cardPadding(24.dp)),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(Modifier.padding(end = clearDismiss), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Event, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(if (narrow) 20.dp else 24.dp))
                Spacer(Modifier.width(if (narrow) 6.dp else 10.dp))
                if (narrow) FitText(time, MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f), minSize = 10.sp)
                else Text(time, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.padding(end = clearDismiss)) {
                CardText(skinCase(event.title), MaterialTheme.typography.titleMedium, maxLines = 2, minSize = 12.sp)
            }
            if (event.location.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.secondaryContainer)
                        .carClickable(MaterialTheme.shapes.medium) { onNavigate(event.location) }.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Navigation, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    CardText(event.location, MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer, minSize = 10.sp)
                }
            }
        }
        if (dismissable) Box(Modifier.align(Alignment.TopEnd).padding(cardPadding(0.dp))) {
            RoundIcon(Icons.Rounded.Close, stringResource(R.string.common_dismiss), filled = false, onClick = onDismiss)
        }
    }
}

/** Built-in wallpapers: soft gradients that keep the cards readable by day and by night. */
private val WALLPAPERS = mapOf(
    "dusk" to listOf(Color(0xFF2B1B3D), Color(0xFF6B3A5B), Color(0xFFC2735A)),
    "forest" to listOf(Color(0xFF0F2A1D), Color(0xFF1F4D36), Color(0xFF4F7A4A)),
    "ocean" to listOf(Color(0xFF071E3D), Color(0xFF1F4E79), Color(0xFF3E8DB8)),
)
val WALLPAPER_NAMES = WALLPAPERS.keys.toList()

internal fun wallpaperLabel(name: String): Int = when (name) {
    "dusk" -> R.string.setup_wallpaper_dusk
    "forest" -> R.string.setup_wallpaper_forest
    else -> R.string.setup_wallpaper_ocean
}

/** The dashboard's wallpaper, filling [modifier]; nothing for "none". */
@Composable
internal fun Wallpaper(ui: CarUiState, modifier: Modifier) {
    val image = ui.wallpaperImage
    when {
        ui.wallpaper == net.prototux.aare.settings.LookPrefs.WALLPAPER_CUSTOM && image != null ->
            Image(image.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
        else -> WALLPAPERS[ui.wallpaper]?.let { colors -> Box(modifier.background(Brush.linearGradient(colors))) }
    }
}

/** The latest message, for the third card of very wide dashboards. */
@Composable
internal fun LatestNotification(n: CarNotice, driving: Boolean) {
    BoxWithConstraints(Modifier.padding(cardPadding(24.dp))) {
        // Fit whole lines to the card: a short card clipped the text through the middle of a line. The
        // message gets the lines that fit (up to 3); with no room for one, the header makes way for it.
        val type = MaterialTheme.typography
        val fit = notificationFit(maxHeight, type.labelLarge.lineHeight, type.titleMedium.lineHeight, type.bodyMedium.lineHeight)
        Column {
            if (fit.header) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Notifications, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(skinCase(stringResource(R.string.dash_latest_label)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(NOTIFICATION_HEADER_GAP))
            }
            Text(n.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (fit.bodyLines > 0) {
                Text(if (driving && n.message) stringResource(R.string.notif_new_message_placeholder) else n.text, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = fit.bodyLines, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val NOTIFICATION_ICON = 24.dp // the header row is the taller of the bell and its label
private val NOTIFICATION_HEADER_GAP = 6.dp

internal data class NotificationFit(val header: Boolean, val bodyLines: Int)

/** What of the latest-notification card fits in [height]: the header, and how many message lines (0..3). */
@Composable
internal fun notificationFit(height: Dp, headerLine: TextUnit, titleLine: TextUnit, bodyLine: TextUnit): NotificationFit {
    val d = LocalDensity.current
    // A style without a line height: assume a generous one rather than throw.
    fun TextUnit.lineDp() = with(d) { if (isSpecified) toDp() else 28.sp.toDp() }
    return notificationFit(height, headerLine.lineDp(), titleLine.lineDp(), bodyLine.lineDp())
}

internal fun notificationFit(height: Dp, headerLine: Dp, titleLine: Dp, bodyLine: Dp): NotificationFit {
    fun lines(room: Dp) = if (bodyLine <= 0.dp) 3 else ((room - titleLine) / bodyLine).toInt().coerceIn(0, 3)
    val withHeader = lines(height - maxOf(NOTIFICATION_ICON, headerLine) - NOTIFICATION_HEADER_GAP)
    if (withHeader >= 1) return NotificationFit(true, withHeader)
    return NotificationFit(false, lines(height))
}
