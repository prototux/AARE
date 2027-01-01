package net.prototux.aare.ui.car

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.car.AgendaDay
import net.prototux.aare.car.AgendaItem
import net.prototux.aare.car.NextEvent
import net.prototux.aare.car.Weather
import net.prototux.aare.car.WeatherHour
import net.prototux.aare.car.labelAgenda
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.glassLook
import net.prototux.aare.ui.theme.pictureColor
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.onePane
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.sin

/*
 * The weather, calendar and music cards of a theme with `CarThemeSpec.richCards`: more on a card
 * than the plain ones, still two text sizes at a glance. Each fits any size: a small card keeps
 * what matters now (the temperature, the next event, the song) and leaves the rest out.
 */

// ---------------------------------------------------------------- weather

/** The kinds of sky the weather card names and draws, from the WMO codes Open-Meteo sends. */
internal enum class Sky(@StringRes val label: Int) {
    CLEAR(R.string.weather_clear),
    PARTLY(R.string.weather_partly_cloudy),
    CLOUDY(R.string.weather_cloudy),
    FOG(R.string.weather_fog),
    DRIZZLE(R.string.weather_drizzle),
    RAIN(R.string.weather_rain),
    SNOW(R.string.weather_snow),
    STORM(R.string.weather_thunderstorm);

    /** The color of this sky, for the card to fade out of. */
    fun glow(day: Boolean): Color = when (this) {
        CLEAR, PARTLY -> if (day) Color(0xFF0E7BE8) else Color(0xFF5A3FD0)
        CLOUDY, FOG -> if (day) Color(0xFF5B8FC7) else Color(0xFF4F63B0)
        DRIZZLE, RAIN -> Color(0xFF1593A5)
        SNOW -> Color(0xFF7FB6E8)
        STORM -> Color(0xFF7A48D8)
    }

    companion object {
        fun of(code: Int): Sky = when (code) {
            0 -> CLEAR
            1, 2 -> PARTLY
            45, 48 -> FOG
            in 51..57 -> DRIZZLE
            in 61..67, in 80..82 -> RAIN
            in 71..77, 85, 86 -> SNOW
            in 95..99 -> STORM
            else -> CLOUDY
        }
    }
}

/** The hours to show: [count] of them, [step] apart, so a few columns reach into the evening. */
internal fun forecastShown(hours: List<WeatherHour>, count: Int, step: Int = 2): List<WeatherHour> =
    hours.filterIndexed { i, _ -> i % step == 0 }.take(count.coerceAtLeast(0))

/** The temperature over [hours], a soft line with a dot over the middle of each hour's column below it. */
@Composable
private fun TemperatureCurve(hours: List<WeatherHour>, modifier: Modifier) {
    val line = MaterialTheme.colorScheme.tertiary
    Canvas(modifier) {
        val low = hours.minOf { it.temperature }
        // A degree or two is no mountain.
        val range = maxOf(hours.maxOf { it.temperature } - low, 4)
        val inset = 8.dp.toPx()
        val points = hours.mapIndexed { i, hour ->
            Offset(size.width * (i + 0.5f) / hours.size, inset + (size.height - 2 * inset) * (1f - (hour.temperature - low).toFloat() / range))
        }
        val curve = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.zipWithNext { a, b -> val mid = (a.x + b.x) / 2; cubicTo(mid, a.y, mid, b.y, b.x, b.y) }
        }
        val under = Path().apply { addPath(curve); lineTo(points.last().x, size.height); lineTo(points.first().x, size.height); close() }
        drawPath(under, Brush.verticalGradient(listOf(line.copy(alpha = 0.30f), Color.Transparent)))
        drawPath(curve, line, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        points.forEach { drawCircle(line, 5.dp.toPx(), it) }
    }
}

@Composable
internal fun RichWeatherCard(weather: Weather) = BoxWithConstraints(Modifier.fillMaxSize().glow(Sky.of(weather.code).glow(weather.day)).padding(top = titleRoom()).padding(cardPad(16.dp))) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val hours = forecastShown(weather.hours, (maxWidth / 64.dp).toInt().coerceAtMost(6))
    val forecast = maxHeight >= 182.dp && hours.size >= 3
    val top = if (forecast) (maxHeight * 0.46f).coerceIn(94.dp, 112.dp) else maxHeight
    val art = minOf(top, maxWidth * 0.34f, 110.dp)
    // As high as a column of its own: the hours one under another.
    val list = if (maxHeight - top >= 260.dp) forecastShown(weather.hours, ((maxHeight - top - 12.dp) / HOUR_HEIGHT).toInt(), step = 1) else emptyList()
    val curve = forecast && list.isEmpty() && maxHeight - top >= 154.dp
    // Low but wide: the hours beside the temperature.
    val beside = !forecast && maxWidth >= 440.dp && weather.hours.size >= 3
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth().height(top).padding(end = cornerRoom()), verticalAlignment = Alignment.CenterVertically) {
            SkyArt(Sky.of(weather.code), weather.day, Modifier.size(art))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FitText("${weather.temperature}${weather.unit}", TextStyle(fontSize = 54.sp, fontWeight = FontWeight.Light, letterSpacing = (-1.5).sp),
                        Modifier.weight(1f), color = scheme.onSurface, minSize = 28.sp)
                    if (weather.high != null && weather.low != null) Column(Modifier.padding(end = if (beside) 28.dp else 0.dp), horizontalAlignment = Alignment.End) {
                        Text("↑ ${weather.high}°", style = MaterialTheme.typography.labelMedium, color = scheme.onSurface)
                        Text("↓ ${weather.low}°", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    }
                }
                FitText(stringResource(Sky.of(weather.code).label), MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, minSize = 14.sp)
            }
            if (beside) HourColumns(forecastShown(weather.hours, ((this@BoxWithConstraints.maxWidth - 260.dp) / 64.dp).toInt().coerceIn(3, 6)), Modifier.weight(1.4f))
        }
        // A tall card has the room to draw how the temperature goes.
        if (curve) TemperatureCurve(hours, Modifier.fillMaxWidth().weight(1f).padding(vertical = 12.dp))
        if (list.isNotEmpty()) HourList(list) else if (forecast) HourColumns(hours, Modifier.fillMaxWidth())
    }
}

private val HOUR_HEIGHT = 46.dp

/** The hours side by side: when, the sky, how warm. */
@Composable
private fun HourColumns(hours: List<WeatherHour>, modifier: Modifier) = Row(modifier, horizontalArrangement = Arrangement.SpaceBetween) {
    val scheme = MaterialTheme.colorScheme
    hours.forEach { hour ->
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(hourLabel(hour.startMs, LocalContext.current), style = MaterialTheme.typography.labelMedium.copy(fontSize = 17.sp, lineHeight = 21.sp), color = scheme.onSurfaceVariant, maxLines = 1)
            SkyArt(Sky.of(hour.code), hour.day, Modifier.padding(vertical = 2.dp).size(34.dp))
            Text("${hour.temperature}°", style = MaterialTheme.typography.labelMedium.copy(fontSize = 19.sp), color = scheme.onSurface)
        }
    }
}

/** The hours one under another, with how likely rain is where it is at all. */
@Composable
private fun HourList(hours: List<WeatherHour>) = Column {
    val scheme = MaterialTheme.colorScheme
    val text = MaterialTheme.typography.labelMedium
    hours.forEach { hour ->
        Row(Modifier.fillMaxWidth().height(HOUR_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
            Text(hourLabel(hour.startMs, LocalContext.current), Modifier.weight(1f), style = text.copy(fontSize = 18.sp), color = scheme.onSurfaceVariant, maxLines = 1)
            SkyArt(Sky.of(hour.code), hour.day, Modifier.size(36.dp))
            Text(hour.rainChance?.takeIf { it >= 10 }?.let { "$it%" }.orEmpty(), Modifier.weight(1f), style = text.copy(fontSize = 16.sp), color = scheme.primary, maxLines = 1, textAlign = TextAlign.Center)
            Text("${hour.temperature}°", Modifier.width(44.dp), style = text.copy(fontSize = 21.sp), color = scheme.onSurface, maxLines = 1, textAlign = TextAlign.End)
        }
    }
}

/** "16" or "4 PM", as the phone tells the time. */
internal fun hourLabel(ms: Long, context: Context): String =
    DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h a", ms).toString()

/** [sky], drawn: a sun or a moon, a cloud, and what falls from it. */
@Composable
internal fun SkyArt(sky: Sky, day: Boolean, modifier: Modifier) {
    // White clouds don't show on white glass: gray ones there.
    val near = if (MaterialTheme.colorScheme.onSurface.luminance() > 0.5f) CLOUD else CLOUD_ON_WHITE
    Canvas(modifier) { sky(sky, day, near) }
}

private fun DrawScope.sky(sky: Sky, day: Boolean, near: List<Color>) {
    fun DrawScope.cloud(at: Offset, w: Float, far: Boolean = false) = cloud(at, w, if (far) CLOUD_FAR else near)
    val s = size.minDimension
    when (sky) {
        Sky.CLEAR -> if (day) sun(Offset(s * 0.5f, s * 0.5f), s * 0.24f) else moon(Offset(s * 0.5f, s * 0.5f), s * 0.32f)
        Sky.PARTLY -> {
            if (day) sun(Offset(s * 0.64f, s * 0.36f), s * 0.18f) else moon(Offset(s * 0.66f, s * 0.34f), s * 0.22f)
            cloud(Offset(s * 0.06f, s * 0.38f), s * 0.72f)
        }
        Sky.CLOUDY -> { cloud(Offset(s * 0.30f, s * 0.14f), s * 0.62f, far = true); cloud(Offset(s * 0.04f, s * 0.32f), s * 0.80f) }
        Sky.FOG -> {
            cloud(Offset(s * 0.12f, s * 0.10f), s * 0.76f)
            for (i in 0..2) drawLine(MIST, Offset(s * (0.14f + 0.06f * (i % 2)), s * (0.70f + 0.11f * i)), Offset(s * (0.80f + 0.06f * (i % 2)), s * (0.70f + 0.11f * i)), s * 0.055f, StrokeCap.Round)
        }
        Sky.DRIZZLE, Sky.RAIN -> {
            cloud(Offset(s * 0.08f, s * 0.10f), s * 0.84f)
            val drops = if (sky == Sky.RAIN) 4 else 3
            for (i in 0 until drops) {
                val x = s * (0.24f + 0.56f * i / (drops - 1))
                val y = s * (if (i % 2 == 0) 0.72f else 0.78f)
                drawLine(DROP, Offset(x, y), Offset(x - s * 0.05f, y + s * (if (sky == Sky.RAIN) 0.16f else 0.08f)), s * 0.055f, StrokeCap.Round)
            }
        }
        Sky.SNOW -> {
            cloud(Offset(s * 0.08f, s * 0.10f), s * 0.84f)
            for (i in 0..2) drawCircle(if (near === CLOUD) Color.White else DROP, s * 0.045f, Offset(s * (0.28f + 0.22f * i), s * (if (i % 2 == 0) 0.76f else 0.88f)))
        }
        Sky.STORM -> {
            cloud(Offset(s * 0.08f, s * 0.08f), s * 0.84f, far = true)
            drawPath(Path().apply {
                moveTo(s * 0.54f, s * 0.52f); lineTo(s * 0.36f, s * 0.78f); lineTo(s * 0.49f, s * 0.78f)
                lineTo(s * 0.43f, s * 0.98f); lineTo(s * 0.66f, s * 0.68f); lineTo(s * 0.52f, s * 0.68f); close()
            }, SUN)
        }
    }
}

private val CLOUD = listOf(Color.White, Color(0xFFB9CCEA))
private val CLOUD_ON_WHITE = listOf(Color(0xFFB4C2D6), Color(0xFF8495B0))
/** One behind another. */
private val CLOUD_FAR = listOf(Color(0xFF9DB2D3), Color(0xFF6C84AB))
private val SUN = Color(0xFFFFC53D)
private val DROP = Color(0xFF63B3FF)
private val MIST = Color(0xFFC3D3EA)

private fun DrawScope.sun(center: Offset, r: Float) {
    drawCircle(Brush.radialGradient(listOf(SUN.copy(alpha = 0.45f), Color.Transparent), center, r * 2.1f), r * 2.1f, center)
    for (i in 0 until 8) {
        val a = Math.PI * i / 4
        val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
        drawLine(SUN, center + dir * (r * 1.32f), center + dir * (r * 1.66f), r * 0.20f, StrokeCap.Round)
    }
    drawCircle(Brush.linearGradient(listOf(Color(0xFFFFE082), Color(0xFFFFA000)), center - Offset(r, r), center + Offset(r, r)), r, center)
}

private fun DrawScope.moon(center: Offset, r: Float) {
    fun disc(at: Offset, radius: Float) = Path().apply { addOval(androidx.compose.ui.geometry.Rect(at, radius)) }
    val crescent = Path.combine(PathOperation.Difference, disc(center, r), disc(center + Offset(r * 0.52f, -r * 0.34f), r * 0.86f))
    drawPath(crescent, Brush.linearGradient(listOf(Color(0xFFFFF3C4), Color(0xFFC9D8FF)), center - Offset(r, r), center + Offset(r, r)))
}

/** A cloud [w] wide with its box's corner at [at], in [colors] from its top down. */
private fun DrawScope.cloud(at: Offset, w: Float, colors: List<Color>) {
    val h = w * 0.60f
    fun puff(x: Float, y: Float, r: Float) = Path().apply { addOval(androidx.compose.ui.geometry.Rect(at + Offset(w * x, h * y), w * r)) }
    var shape = Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(at.x, at.y + h * 0.52f, at.x + w, at.y + h, androidx.compose.ui.geometry.CornerRadius(h * 0.24f)))
    }
    for (p in listOf(puff(0.24f, 0.62f, 0.20f), puff(0.50f, 0.42f, 0.25f), puff(0.76f, 0.62f, 0.18f))) shape = Path.combine(PathOperation.Union, shape, p)
    drawPath(shape, Brush.verticalGradient(colors, at.y, at.y + h))
}

// ---------------------------------------------------------------- calendar

/** The time now, again at each full minute: for "in 25 minutes" and the date. */
@Composable
internal fun minuteNow(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(60_000 - value % 60_000) }
    }
    return now
}

/** How far off [event] is, in words ("in 25 min"), when it's within [SOON_MS]; null when it's later, on or all day. */
internal fun startsIn(event: NextEvent, now: Long): CharSequence? {
    val left = event.startMs - now
    if (event.allDay || left < DateUtils.MINUTE_IN_MILLIS || left > SOON_MS) return null
    return DateUtils.getRelativeTimeSpanString(event.startMs, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
}

private const val SOON_MS = 12 * 3_600_000L

/** Today on a calendar leaf, the next event beside it, and the ones after it where there's room. Empty [events]: a free day. */
@Composable
internal fun RichCalendarCard(events: List<NextEvent>, onNavigate: (String) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize().glow(null).padding(top = titleRoom()).padding(cardPad(16.dp))) {
    val context = LocalContext.current
    val now = minuteNow()
    val items = remember(events, now) { labelAgenda(events, now, TimeZone.getDefault()) }
    val scheme = MaterialTheme.colorScheme
    val room = maxHeight - LEAF_HEIGHT - 12.dp
    // As high as a column of its own: each event on two lines, from the top.
    val tall = room >= 230.dp
    val rowHeight = if (tall) 64.dp else MORE_HEIGHT
    // A narrow card says the day once, over the times, and leaves the width to what is on.
    val oneDay = items.drop(1).take((room / rowHeight).toInt().coerceIn(1, 4)).map { it.day }.distinct().singleOrNull()
        ?.takeIf { it != AgendaDay.Today && maxWidth < 300.dp && room >= rowHeight + DAY_HEIGHT }
    // "Tomorrow" on every line would leave a narrow card nothing for the names: the weekday is short.
    val short = maxWidth < 300.dp
    val more = items.drop(1).take(((if (oneDay == null) room else room - DAY_HEIGHT) / rowHeight).toInt().coerceIn(0, 4))
    Column(Modifier.fillMaxSize(), verticalArrangement = if (tall) Arrangement.Top else Arrangement.Center) {
        Row(Modifier.fillMaxWidth().let { if (more.isEmpty() || tall) it else it.weight(1f) }.padding(end = cornerRoom()), verticalAlignment = Alignment.CenterVertically) {
            DateLeaf(now)
            Spacer(Modifier.width(16.dp))
            val next = items.firstOrNull()
            if (next == null) {
                FitText(stringResource(R.string.dash_no_events), MaterialTheme.typography.titleMedium, Modifier.weight(1f), color = scheme.onSurfaceVariant, minSize = 16.sp, maxLines = 2)
            } else {
                val place = next.event.location.takeIf { it.isNotBlank() }
                // A button beside it would leave a narrow card no room for the title: the event is the button.
                val tapToGo = place != null && this@BoxWithConstraints.maxWidth < 300.dp
                Column(Modifier.weight(1f).let { if (tapToGo) it.carClickable(MaterialTheme.shapes.small) { onNavigate(place.orEmpty()) } else it }) {
                    // On one line a narrow card would have to write the two very small.
                    val lines = listOfNotNull(eventWhen(next, context, short), startsIn(next.event, now)).let { if (short) it else listOf(it.joinToString(" · ")) }
                    lines.forEachIndexed { i, line ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (tapToGo && i == 0) ButtonIcon(Icons.Rounded.Navigation, stringResource(R.string.dash_event_navigate), scheme.primary, Modifier.padding(end = 5.dp).size(18.dp))
                            FitText(line.toString(), MaterialTheme.typography.labelMedium, color = scheme.primary, minSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    FitText(next.event.title, MaterialTheme.typography.titleMedium, color = scheme.onSurface, minSize = 17.sp, maxLines = 2)
                }
                if (place != null && !tapToGo) RoundIcon(Icons.Rounded.Navigation, stringResource(R.string.dash_event_navigate), filled = false) { onNavigate(place) }
            }
        }
        if (more.isNotEmpty()) {
            Spacer(Modifier.height(if (tall) 20.dp else 10.dp))
            if (oneDay != null) Text(agendaDay(items[1], context), Modifier.height(DAY_HEIGHT), style = MaterialTheme.typography.labelMedium.copy(fontSize = 15.sp), color = scheme.onSurfaceVariant, maxLines = 1)
            more.forEachIndexed { i, item ->
                Row(Modifier.fillMaxWidth().height(rowHeight), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(4.dp).fillMaxHeight(0.62f).clip(RoundedCornerShape(2.dp)).background(if (i % 2 == 0) scheme.tertiary else scheme.primary))
                    Spacer(Modifier.width(10.dp))
                    val at = if (oneDay == null) eventWhen(item, context, short) else eventTime(item, context)
                    val time: @Composable () -> Unit = { if (at != null) Text(at, Modifier.padding(end = 10.dp), style = MaterialTheme.typography.labelMedium.copy(fontSize = 18.sp), color = scheme.onSurfaceVariant, maxLines = 1) }
                    if (!tall) time()
                    Column(Modifier.weight(1f)) {
                        if (tall) time()
                        Text(item.event.title, style = MaterialTheme.typography.labelMedium.copy(fontSize = 20.sp), color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private val LEAF_HEIGHT = 92.dp
private val MORE_HEIGHT = 36.dp
private val LEAF_INK = Color(0xFF0B1F44)
/** The leaf on white glass, to be seen on it. */
private val LEAF_ON_WHITE = Color(0xFFDDE3EC)
private val DAY_HEIGHT = 22.dp

private fun eventTime(item: AgendaItem, context: Context): String? = if (item.event.allDay) null else DateFormat.getTimeFormat(context).format(item.event.startMs)

/** "17:15" today, "Tomorrow 9:00", or [short] "Thu 9:00", and "Fri" for a later or all-day one. */
internal fun eventWhen(item: AgendaItem, context: Context, short: Boolean = false): String {
    val time = eventTime(item, context)
    return if (item.day == AgendaDay.Today && time != null) time else listOfNotNull(if (short && item.day == AgendaDay.Tomorrow) tomorrowShort() else agendaDay(item, context), time).joinToString(" ")
}

private fun tomorrowShort(): String? =
    Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault())

/** A leaf of a tear-off calendar: the weekday on its colored head, the day big under it. */
@Composable
internal fun DateLeaf(now: Long, height: Dp = LEAF_HEIGHT) {
    val scale = height / LEAF_HEIGHT
    val scheme = MaterialTheme.colorScheme
    val date = Calendar.getInstance().apply { timeInMillis = now }
    Column(Modifier.size(width = 78.dp * scale, height = height).clip(MaterialTheme.shapes.small).background(if (scheme.onSurface.luminance() > 0.5f) Color.White else LEAF_ON_WHITE), horizontalAlignment = Alignment.CenterHorizontally) {
        // Glass themes have a translucent one, made for a dark or a light backdrop: not for the white leaf.
        val head = scheme.primaryContainer.compositeOver(if (scheme.onPrimaryContainer.luminance() > 0.5f) LEAF_INK else Color.White)
        Box(Modifier.fillMaxWidth().height(28.dp * scale).background(head), contentAlignment = Alignment.Center) {
            Text(date.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault()).orEmpty().uppercase(),
                style = TextStyle(fontSize = 16.sp * scale, fontWeight = FontWeight.Bold, letterSpacing = 1.sp * scale), color = scheme.onPrimaryContainer, maxLines = 1)
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(date.get(Calendar.DAY_OF_MONTH).toString(), style = TextStyle(fontSize = 40.sp * scale, fontWeight = FontWeight.SemiBold), color = LEAF_INK, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------- music

/**
 * The music, its color or its cover, faint, behind. A wide card has the cover at its end, as high as the card
 * ([sideCover]), one with the height for it on top, as wide as the card ([coverHeight]), another one small beside
 * the title; a low one of those leaves the progress bar out.
 */
@Composable
internal fun RichMediaCard(state: CarUiState, actions: CarActions, modifier: Modifier) {
    val np = state.nowPlaying
    val media = state.app(np?.appId ?: state.activeMediaAppId)
    val nothing = nothingPlaying(state)
    Card(modifier, onClick = { media?.let(actions::openApp) ?: actions.openLauncher() }) {
        MediaBackground(np)
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = titleRoom())) {
            val edge = cardPad(10.dp)
            val start = cardPad(16.dp)
            val end = edge + cornerRoom()
            val room = DpSize(maxWidth - start - end - COVER_GAP, maxHeight - edge * 2)
            val ratio = np?.art?.let { it.width.toFloat() / it.height }
            // In a row above the bar, the progress between the name and full-size buttons touched both.
            val button = LocalCarDimens.current.touchTarget.let { if (room.height < 190.dp) minOf(it, LOW_BUTTON) else it }
            // Like and dislike before a larger cover.
            val withThumbs = if (np?.rating == null) null else sideCover(room, ratio ?: 1f, button * 5)
            val cover = withThumbs ?: sideCover(room, ratio ?: 1f, button * 3)
            if (cover != null) WideMedia(np, media, nothing, actions, cover, thumbs = withThumbs != null, button, Modifier.padding(start = start, top = edge, end = end, bottom = edge))
            else NarrowMedia(np, media, nothing, actions, ratio ?: FILM_COVER, DpSize(maxWidth - start * 2, maxHeight - start * 2), Modifier.padding(start))
        }
    }
}

/** The music on a card too narrow for a cover beside the buttons. [room]: what [modifier] leaves of the card. */
@Composable
private fun NarrowMedia(np: NowPlaying?, media: CarAppEntry?, nothing: String, actions: CarActions, ratio: Float, room: DpSize, modifier: Modifier) {
    // Under the button in the corner, if there is one.
    val top = if (cornerRoom() > 0.dp) 22.dp else 0.dp
    val cover = coverHeight(room.width.value, (room.height - top).value, ratio, LocalCarDimens.current.touchTarget.value)
    if (cover != null) return TallMedia(np, media, nothing, actions, room.width, cover.dp, modifier.padding(top = top))
    val low = room.height < 190.dp
    val art: Dp = if (low) 54.dp else minOf(room.height * 0.38f, room.width * 0.32f, 104.dp)
    Column(modifier.fillMaxSize(), verticalArrangement = Together) {
        Row(Modifier.padding(end = cornerRoom()), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Covering(np, COVER) { Art(it, art, if (np?.art == null || low) art else art / ratio.coerceIn(1f, FILM_COVER)) }
                // Which app plays, on the cover's corner: the title has the width.
                if (media != null && !low) Box(Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp)) { AppIcon(media, 28) }
            }
            Spacer(Modifier.width(14.dp))
            Turning(np, SONG, Modifier.weight(1f)) { song -> Column {
                val title = song?.title ?: media?.label ?: stringResource(R.string.media_fallback_label)
                // A second line is for more words, not for the end of the one there is.
                FitText(title, MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface, minSize = 17.sp, maxLines = if (low || ' ' !in title) 1 else 2)
                Subtitle(song?.subtitle ?: nothing, MaterialTheme.typography.labelMedium)
            } }
        }
        if (np != null && np.durationMs > 0 && !low) TrackProgress(np)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            MediaButtons(np, actions, skips = mediaSkipsFit(room.width, LocalCarDimens.current.touchTarget))
        }
    }
}

/** The music on a wide card: its name, how far it is and the buttons, and at the end the [cover]. */
@Composable
private fun WideMedia(np: NowPlaying?, media: CarAppEntry?, nothing: String, actions: CarActions, cover: DpSize, thumbs: Boolean, button: Dp, modifier: Modifier) =
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(COVER_GAP), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Together) {
            Turning(np, SONG) { song -> Column {
                FitText(song?.title ?: media?.label ?: stringResource(R.string.media_fallback_label), MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, minSize = 18.sp)
                Subtitle(song?.subtitle ?: nothing, MaterialTheme.typography.labelLarge)
            } }
            if (np != null && np.durationMs > 0) TrackProgress(np)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                MediaButtons(np, actions, thumbs = thumbs, size = button)
            }
        }
        Box {
            Covering(np, COVER) { Art(it, cover.width, cover.height) }
            if (media != null) Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) { AppIcon(media, 32) }
        }
    }

/**
 * The size of a cover of [ratio] (width by height) in a [room] where the name and the buttons beside it need
 * [controls] of the width: as high as the room if it can be, a film's cut at its sides first, but no more than to a
 * square. Null if there is no room for one much larger than beside the title.
 */
internal fun sideCover(room: DpSize, ratio: Float, controls: Dp): DpSize? {
    val width = minOf(room.height * ratio.coerceIn(1f, FILM_COVER), room.width - controls)
    return if (width < SIDE_COVER_MIN) null else DpSize(width, minOf(width, room.height))
}

private val SIDE_COVER_MIN = 96.dp

/** The buttons of a wide card that is no higher than the row above the bar. */
private val LOW_BUTTON = 68.dp

/** Between the buttons and the cover at the end of a wide card. */
private val COVER_GAP = 16.dp

/** What makes it another song. */
private val SONG: (NowPlaying?) -> Any? = { it?.title }

/** And another cover: it may come a moment after the name, which stays as it is then. */
private val COVER: (NowPlaying?) -> Any? = { it?.title to (it?.art != null) }

/** Who the song is by and its album. Players may add that up to a second later: it fades in, and the name before it stays. */
@Composable
private fun Subtitle(text: String, style: TextStyle) {
    var before by remember { mutableStateOf(text) }
    val came = remember(text) { Animatable(if (text == before) 1f else 0f) }
    LaunchedEffect(text) {
        came.animateTo(1f, tween(220))
        before = text
    }
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val line = buildAnnotatedString {
        append(text)
        if (came.value < 1f) addStyle(SpanStyle(color.copy(alpha = color.alpha * came.value)), if (text.startsWith(before)) before.length else 0, text.length)
    }
    Text(line, color = color, style = style.copy(lineHeight = TextUnit.Unspecified), maxLines = 1, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(14.sp, maxOf(style.fontSize.value, 14f).sp, 1.sp))
}

/** Under the player's name when it has nothing loaded. */
@Composable
internal fun nothingPlaying(state: CarUiState): String = stringResource(if (state.mediaStarting) R.string.media_starting else R.string.media_nothing_playing)

/** Behind the music: the cover's color, in a theme with gradients, else the cover, large and faint. */
@Composable
internal fun MediaBackground(np: NowPlaying?) {
    val art = np?.art
    val look = glassLook()
    if (look?.gradient == null) {
        // Clear glass shows the map, and one picture behind the buttons is enough. On one pane it would have edges.
        if (art != null && look?.clear == null && !LocalCarTheme.current.onePane) Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.16f)
        return
    }
    val color = remember(art) { art?.let(::pictureColor) }
    Box(Modifier.fillMaxSize().glow(color))
}

/** The music in a column of its own: the cover as wide as the card. */
@Composable
private fun TallMedia(np: NowPlaying?, media: CarAppEntry?, nothing: String, actions: CarActions, width: Dp, cover: Dp, modifier: Modifier) = Column(modifier.fillMaxSize(), verticalArrangement = Together) {
    Box {
        Covering(np, COVER) { Art(it, width, cover) }
        if (media != null) Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) { AppIcon(media, 36) }
    }
    Column {
        FitText(np?.title ?: media?.label ?: stringResource(R.string.media_fallback_label), MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, minSize = 18.sp, maxLines = 2)
        Subtitle(np?.subtitle ?: nothing, MaterialTheme.typography.labelLarge)
    }
    if (np != null && np.durationMs > 0) TrackProgress(np)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        MediaButtons(np, actions, skips = mediaSkipsFit(width, LocalCarDimens.current.touchTarget))
    }
}

/**
 * How high a cover of [ratio] (width by height) as wide as the card is, in dp: whole if there is room for it above
 * the title, the progress and the buttons ([touch] high), cut to no less than half its width. Null if the card is
 * too low for that, or too wide for one so large.
 */
internal fun coverHeight(width: Float, height: Float, ratio: Float, touch: Float): Float? {
    val room = height - touch - 124f
    return if (width >= 420f || room < width / 2) null else (width / ratio).coerceIn(width / 2, room)
}

/** A film's cover, and the shape of the space for one that isn't there. */
private const val FILM_COVER = 16f / 9

/** The parts spread over the height, but not so far that they come apart: the rest is left above and below. */
private object Together : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        val spare = (totalSize - sizes.sum()).coerceAtLeast(0)
        val gap = if (sizes.size < 2) 0 else (spare / (sizes.size - 1)).coerceAtMost(22.dp.roundToPx())
        var y = (spare - gap * (sizes.size - 1)) / 2
        sizes.forEachIndexed { i, size -> outPositions[i] = y; y += size + gap }
    }
}
