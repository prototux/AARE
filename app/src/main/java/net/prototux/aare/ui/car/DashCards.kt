package net.prototux.aare.ui.car

import android.graphics.Bitmap
import android.net.Uri
import android.text.format.DateFormat
import androidx.car.app.model.CarIcon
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.car.Calls
import net.prototux.aare.car.CarData
import net.prototux.aare.host.templates.CarFormat
import net.prototux.aare.host.templates.isNight
import net.prototux.aare.host.templates.looksLikeMonochromeGlyph
import net.prototux.aare.host.templates.maneuverVector
import net.prototux.aare.ui.theme.GaugeLook
import net.prototux.aare.ui.theme.LocalCarColors
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.Numbers
import net.prototux.aare.ui.theme.running

/**
 * What the dashboard's newer cards need from the car runtime, which the shell doesn't know:
 * the navigation app's turn icons and the music visualizer. The defaults draw without them.
 */
internal class DashCardHooks(
    /** The navigation app's own icon (a maneuver arrow) at this size in px, from that app's package. */
    val icon: (CarIcon, Int, String?) -> ImageBitmap? = { _, _, _ -> null },
    /** The visualizer for the visualizer card: one channel or both mixed, and its bar colours (null: the app's). */
    val visualizer: @Composable (Modifier, net.prototux.aare.audio.Mix, String?) -> Unit = { _, _, _ -> },
    /** Cached artwork for a media queue track (null if not yet in memory). */
    val cachedMediaArt: (Uri?, ByteArray?, String?, Int) -> Bitmap? = { _, _, _, _ -> null },
    /** Loads artwork for a media queue track off the main thread; null when unavailable. */
    val loadMediaArt: suspend (Uri?, ByteArray?, String?, Int) -> Bitmap? = { _, _, _, _ -> null },
    /** The video card (when a video is docked there or playing). */
    val video: @Composable (Modifier) -> Unit = {},
    /** Whether a video is open (drives the video card's shown/empty state). */
    val hasVideo: () -> Boolean = { false },
)

internal val LocalDashCardHooks = staticCompositionLocalOf { DashCardHooks() }

/** Miles and mph for these countries (the ones that drive in miles), km and km/h elsewhere. */
internal fun usesMiles(locale: Locale = Locale.getDefault()): Boolean = locale.country in setOf("US", "GB", "LR", "MM")

/** The car's vehicle data the "Car health" card can show: none of it on a car that doesn't send it. */
internal fun CarData.State.hasVehicleData(): Boolean =
    fuel != null || odometer != null || environment?.value?.temperatureC != null || tirePressuresKpa != null ||
        doors != null || gearName != null || hvac != null || energyModel?.value?.batteryPercent != null

/** The navigation app is guiding (its own trip, or Google Maps / Waze on the phone). */
internal fun CarUiState.guiding(): Boolean = trip?.steps?.isNotEmpty() == true || phoneGuidance != null

// ---------------------------------------------------------------- navigation

/**
 * The next turn (arrow, distance, road) and the trip (arrival time, time left, distance left).
 * A thin strip gets one line. Tapping it opens the navigation app.
 */
@Composable
internal fun TripCard(state: CarUiState, actions: CarActions, compact: Boolean, modifier: Modifier) {
    val nav = state.app(state.activeNavAppId)
    Card(modifier, onClick = nav?.let { { actions.openApp(it) } }, title = cardName(DashCard.TRIP.id)) {
        val trip = state.trip
        val step = trip?.steps?.firstOrNull()
        val phone = state.phoneGuidance
        val context = LocalContext.current
        // The turn: arrow, distance and road; the trip: arrival, time and distance left.
        val turnDistance: String?
        val road: String?
        val arrival: String?
        // The arrival without AM/PM (for a narrow card: the next hours are clear enough), on a 12-hour clock.
        var arrivalShort: String? = null
        val timeLeft: String?
        val distanceLeft: String?
        if (step != null) {
            turnDistance = trip.stepTravelEstimates.firstOrNull()?.remainingDistance?.let { CarFormat.distance(it.displayDistance, it.displayUnit) }
            road = (step.road ?: step.cue ?: trip.currentRoad)?.toString()?.takeIf { it.isNotBlank() }
            val dest = trip.destinationTravelEstimates.firstOrNull()
            arrival = dest?.arrivalTimeAtDestination?.let { DateFormat.getTimeFormat(context).format(it.timeSinceEpochMillis) }
            arrivalShort = dest?.arrivalTimeAtDestination?.let {
                if (DateFormat.is24HourFormat(context)) arrival else java.text.SimpleDateFormat("h:mm", java.util.Locale.getDefault()).format(java.util.Date(it.timeSinceEpochMillis))
            }
            timeLeft = dest?.remainingTimeSeconds?.let(CarFormat::duration)
            distanceLeft = dest?.remainingDistance?.let { CarFormat.distance(it.displayDistance, it.displayUnit) }
        } else if (phone != null) {
            turnDistance = phone.primary.takeIf { it.isNotBlank() }
            road = phone.secondary.takeIf { it.isNotBlank() }
            arrival = null
            timeLeft = phone.detail.takeIf { it.isNotBlank() }
            distanceLeft = null
        } else {
            Box(Modifier.fillMaxSize().padding(cardPadding(16.dp)), contentAlignment = Alignment.Center) {
                FitText(stringResource(R.string.dash_trip_none), MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Card
        }
        val roadName = road?.let { skinCase(it) }
        val arrow: @Composable (Int) -> Unit = { dp ->
            val icon = step?.maneuver?.icon?.let { LocalDashCardHooks.current.icon(it, dp * 2, state.tripPackage) }
            val vector = step?.maneuver?.type?.let { maneuverVector(it) }
            val tint = MaterialTheme.colorScheme.onSurface
            // The apps' arrows are thin line drawings: thickened, so they read at a glance.
            val m = Modifier.size(dp.dp).boldGlyph((dp * 0.035f).dp)
            when {
                // White, drawn for a dark screen: in the text's colour on a light card.
                icon != null -> Image(icon, null, m, colorFilter = if (rememberWhiteGlyph(icon)) ColorFilter.tint(tint) else null)
                step == null && phone?.arrow != null -> PhoneArrow(phone, tint, Modifier.size(dp.dp), bare = m)
                vector != null -> Icon(vector, null, m, tint = tint)
                else -> Icon(Icons.Rounded.Navigation, null, m, tint = tint)
            }
        }
        val tripLine = listOfNotNull(
            arrival?.let { stringResource(R.string.dash_trip_arrival, it) }, timeLeft, distanceLeft,
        ).joinToString(" · ")
        if (compact) {
            Row(Modifier.fillMaxSize().padding(cardPadding(16.dp, 0.dp)), verticalAlignment = Alignment.CenterVertically) {
                arrow(52)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    // In segments the distance stands alone, so the road's own digits stay text.
                    if (turnDistance != null && inSegments(LocalCarSkin.current.numbers, turnDistance)) {
                        SkinText(turnDistance, MaterialTheme.typography.titleMedium, minSize = 12.sp)
                        roadName?.let { FitText(it, MaterialTheme.typography.bodyMedium, minSize = 10.sp) }
                    } else {
                        FitText(listOfNotNull(turnDistance, roadName).joinToString(" · "), MaterialTheme.typography.titleMedium, minSize = 12.sp)
                    }
                    if (tripLine.isNotEmpty()) SkinText(tripLine, MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, minSize = 10.sp)
                }
            }
            return@Card
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(cardPadding(14.dp, 8.dp))) {
            val wide = maxWidth > maxHeight * 1.6f
            if (wide) {
                // A short, wide card: the arrow as tall as the card beside the distance and road, the
                // trip on the right; the text follows the card's height.
                val h = maxHeight.value
                val arrowSize = minOf(h * 0.9f, maxWidth.value * 0.3f).toInt()
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    arrow(arrowSize)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        turnDistance?.let { SkinText(it, MaterialTheme.typography.displaySmall, maxSize = (h * 0.34f).coerceAtMost(110f).sp, minSize = 14.sp) }
                        roadName?.let { FitText(it, MaterialTheme.typography.titleLarge, maxSize = (h * 0.19f).coerceAtMost(56f).sp, minSize = 11.sp, maxLines = 2) }
                    }
                    Spacer(Modifier.width(10.dp))
                    // The trip shares the width with the turn, which matters more: the text shrinks to fit.
                    Column(Modifier.weight(1.1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val short = h < 150f
                        val fits = tripLinesFit(h, if (short) 0.77f else 0.89f, gaps = if (short) 4f else 6f, LocalDensity.current.fontScale)
                        (if (short) arrivalShort ?: arrival else arrival)?.let { SkinText(it, MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, maxSize = (h * fits * 0.34f).coerceAtMost(96f).sp, minSize = 13.sp, textAlign = TextAlign.End) }
                        // A short card: no "Arrival" label (the time in color says it), the time and
                        // distance left on a line each so neither is cut off.
                        if (!short) arrival?.let { FitText(stringResource(R.string.dash_trip_arrival_label), MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxSize = (h * fits * 0.1f).coerceAtMost(28f).sp, minSize = 10.sp, textAlign = TextAlign.End) }
                        // The minutes left are what's glanced at: big; the distance left smaller.
                        timeLeft?.let { SkinText(it, MaterialTheme.typography.titleLarge, maxSize = (h * fits * 0.28f).coerceAtMost(80f).sp, minSize = 12.sp, textAlign = TextAlign.End) }
                        distanceLeft?.let { SkinText(it, MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxSize = (h * fits * (if (short) 0.15f else 0.17f)).coerceAtMost(44f).sp, minSize = 10.sp, textAlign = TextAlign.End) }
                    }
                }
                return@BoxWithConstraints
            }
            // A taller card: the turn above the trip. Everything grows and shrinks with the card: a
            // 200 x 300 dp card is the reference.
            val s = cardScale(maxWidth, maxHeight, 200f, 300f, hi = 3f)
            val arrowSize = (88 * s).toInt()
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    arrow(arrowSize)
                    turnDistance?.let { SkinText(it, MaterialTheme.typography.displaySmall, maxSize = (42 * s).sp, minSize = 14.sp, textAlign = TextAlign.Center) }
                    roadName?.let { FitText(it, MaterialTheme.typography.titleLarge, maxSize = (24 * s).sp, minSize = 11.sp, maxLines = 2, textAlign = TextAlign.Center) }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    arrival?.let { SkinText(it, MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, maxSize = (46 * s).sp, minSize = 13.sp, textAlign = TextAlign.Center) }
                    arrival?.let { FitText(stringResource(R.string.dash_trip_arrival_label), MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxSize = (15 * s).sp, minSize = 10.sp, textAlign = TextAlign.Center) }
                    timeLeft?.let { SkinText(it, MaterialTheme.typography.titleLarge, maxSize = (32 * s).sp, minSize = 12.sp, textAlign = TextAlign.Center) }
                    distanceLeft?.let { SkinText(it, MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxSize = (20 * s).sp, minSize = 11.sp, textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

/**
 * What the lines of a trip on a wide card [h] high are multiplied with, so that the last one isn't cut off. [lines]: their
 * sizes together as a part of [h]; [gaps]: between them. Never more than 1.
 */
internal fun tripLinesFit(h: Float, lines: Float, gaps: Float, fontScale: Float): Float =
    ((h - gaps) / (h * lines * LINE_HEIGHT * fontScale)).coerceIn(0.1f, 1f)

/** A font's line is higher than its size. */
private const val LINE_HEIGHT = 1.18f

/** [icon] is a white glyph that a light theme's card would hide. */
@Composable
private fun rememberWhiteGlyph(icon: ImageBitmap): Boolean {
    val light = !MaterialTheme.colorScheme.isNight
    return light && remember(icon) { looksLikeMonochromeGlyph(IntArray(icon.width * icon.height).also(icon::readPixels)) }
}

// ---------------------------------------------------------------- clock

/** The clock: in the style picked on the phone ([CarUiState.clockFace]), else the plain one. */
@Composable
internal fun ClockCard(state: CarUiState, modifier: Modifier) {
    val background = !slotHasBackground()
    Card(modifier) { state.clockFace?.let { FaceView(it, state, Modifier.fillMaxSize(), background) } ?: PlainClock(Modifier.fillMaxSize()) }
}

/** The clock card's plain style, the default: the time as big as the card allows, and the date. */
@Composable
internal fun PlainClock(modifier: Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000 - now % 1_000 + 5)
        }
    }
    val context = LocalContext.current
    BoxWithConstraints(modifier.padding(cardPadding(12.dp)), contentAlignment = Alignment.Center) {
        val time = DateFormat.format(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm", now).toString()
        val date = DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEMMMd"), now).toString()
        // As big as the card allows, the date growing with it: the time is about 2.6 em wide and
        // 1.15 em high, the date (0.26 of it) adds about 0.35 em. FitText shrinks what's still too wide.
        val showDate = maxHeight > 90.dp
        val segments = LocalCarSkin.current.numbers == Numbers.SEGMENTS
        // Segment digits are wider: "88:88" is about 3.7 em.
        val size = minOf(maxWidth.value / (if (segments) 3.7f else 2.7f), maxHeight.value / (if (showDate) 1.55f else 1.2f), 260f).coerceAtLeast(20f)
        val dateSize = (size * 0.26f).coerceIn(14f, 44f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Its colour given, not taken from around it: also drawn outside a card (the phone's preview).
            if (segments) SegmentText(time.padStart(5, '!'), MaterialTheme.typography.displayLarge, maxSize = size.sp, minSize = 16.sp)
            else FitText(time, MaterialTheme.typography.displayLarge.copy(lineHeight = (size * 1.1f).sp), color = MaterialTheme.colorScheme.onSurface,
                maxSize = size.sp, minSize = 20.sp)
            if (showDate) FitText(skinCase(date), MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxSize = dateSize.sp, minSize = 12.sp)
        }
    }
}

// ---------------------------------------------------------------- phone

/**
 * The phone: battery and signal, and the call. While this card is on the dashboard it takes over
 * from the floating call strip and the ringing card ([CarUiState.phoneCardsShown]): Answer and
 * Decline while it rings (the knob lands on Answer), the caller, the time and Hang up during it.
 */
@Composable
internal fun PhoneCard(state: CarUiState, actions: CarActions, modifier: Modifier) {
    // Not while the layout editor covers it: then the floating call strip takes the call as usual.
    val editing = LocalDashEditing.current
    DisposableEffect(editing) {
        if (editing) return@DisposableEffect onDispose {}
        state.phoneCardsShown++
        onDispose { state.phoneCardsShown-- }
    }
    val call = state.call
    val phoneApp = state.apps.firstOrNull { it.kind == CarAppKind.PHONE }
    val colors = LocalCarColors.current
    val name = stringResource(R.string.dash_card_phone)
    Card(modifier, onClick = phoneApp?.let { { actions.openApp(it) } }, title = name) {
        BoxWithConstraints(Modifier.fillMaxSize().let { if (call != null) it.background(colors.accept.copy(alpha = 0.18f)) else it }.padding(cardPadding(16.dp, 8.dp))) {
            val small = maxHeight < 150.dp
            if (call != null) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(call.ringing, editing) {
                    if (!editing && (call.ringing || state.takeHangUpFocus(call))) runCatching { focus.requestFocus() }
                }
                val elapsed by produceState(0L, call.sinceMs, call.ringing) {
                    while (!call.ringing) { value = (System.currentTimeMillis() - call.sinceMs) / 1000; delay(1_000) }
                }
                val info: @Composable () -> Unit = {
                    Column {
                        val duration = "${elapsed / 60}:${"%02d".format(elapsed % 60)}"
                        if (!call.ringing && LocalCarSkin.current.numbers == Numbers.SEGMENTS) {
                            SegmentText(duration, MaterialTheme.typography.titleLarge, color = LocalCarColors.current.running)
                        } else {
                            Text(if (call.ringing) stringResource(R.string.phone_incoming_call) else duration,
                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(call.name, style = if (small) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                val buttons: @Composable () -> Unit = {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (Calls.canEnd) CallButton(Icons.Rounded.CallEnd, stringResource(if (call.ringing) R.string.phone_action_decline else R.string.phone_action_hang_up),
                            colors.decline, if (call.ringing) Modifier else Modifier.focusRequester(focus)) { actions.endCall() }
                        if (call.ringing && Calls.canAnswer) CallButton(Icons.Rounded.Call, stringResource(R.string.phone_action_answer), colors.accept, Modifier.focusRequester(focus)) { actions.answerCall() }
                    }
                }
                if (maxWidth > maxHeight * 1.4f) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { info() }
                        buttons()
                    }
                } else {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
                        info()
                        buttons()
                    }
                }
            } else {
                val status = rememberPhoneStatus()
                // A low card (or one shrunk between calls): battery and signal on one line.
                val roomForSignal = maxWidth > 140.dp
                if (maxHeight < 90.dp) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        if (status != null) {
                            val fg = MaterialTheme.colorScheme.onSurface
                            BatteryGauge(status.battery, status.charging, fg, fg.copy(alpha = 0.25f))
                            Spacer(Modifier.width(6.dp))
                            FitText("${status.battery}%", MaterialTheme.typography.titleLarge, minSize = 12.sp)
                            if (status.charging) Icon(Icons.Rounded.Bolt, stringResource(R.string.phone_status_charging), Modifier.size(20.dp), tint = colors.accept)
                            if (roomForSignal) {
                                Spacer(Modifier.width(12.dp))
                                NetworkStatusIcons(status)
                            }
                        }
                    }
                    return@BoxWithConstraints
                }
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (status != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val fg = MaterialTheme.colorScheme.onSurface
                            BatteryGauge(status.battery, status.charging, fg, fg.copy(alpha = 0.25f))
                            Spacer(Modifier.width(8.dp))
                            Text("${status.battery}%", style = if (small) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.displaySmall, maxLines = 1)
                            if (status.charging) Icon(Icons.Rounded.Bolt, stringResource(R.string.phone_status_charging), Modifier.size(28.dp), tint = colors.accept)
                        }
                        Spacer(Modifier.height(8.dp))
                        NetworkStatusIcons(status)
                    }
                    if (!small && !LocalCardTitled.current) {
                        Spacer(Modifier.height(8.dp))
                        Text(skinCase(name), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- speed

/** The car's speed, large, in mph or km/h; as the theme's gauge where it has one. */
@Composable
internal fun SpeedCard(car: CarData.State, modifier: Modifier) = Card(modifier, title = cardName(DashCard.SPEED.id)) {
    val mps = car.speed?.value?.metersPerSecond
    val miles = usesMiles()
    val skin = LocalCarSkin.current
    if (skin.gauge != GaugeLook.PLAIN || skin.numbers == Numbers.SEGMENTS) {
        val speed = mps?.let { it * if (miles) 2.23694f else 3.6f }
        val unit = stringResource(if (miles) R.string.dash_speed_mph else R.string.dash_speed_kmh)
        SkinGauge(GaugeValue(speed, speedScale(miles, speed), speed?.let { "%.0f".format(it) } ?: "–", unit), null,
            Modifier.fillMaxSize().padding(cardPadding(12.dp)))
        return@Card
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(cardPadding(12.dp)), contentAlignment = Alignment.Center) {
        // One line, the unit after the number: about 1.05 em high, and three digits plus "km/h" about 2.5 em wide.
        val size = minOf(maxWidth.value / 2.5f, maxHeight.value / 1.1f, 280f).coerceAtLeast(24f)
        val value = mps?.let { "%.0f".format(it * if (miles) 2.23694f else 3.6f) } ?: "–"
        val unit = stringResource(if (miles) R.string.dash_speed_mph else R.string.dash_speed_kmh)
        val unitColor = MaterialTheme.colorScheme.onSurfaceVariant
        // One text, so it shrinks as a whole and never wraps the unit under the number.
        Text(
            buildAnnotatedString {
                append(value)
                withStyle(SpanStyle(fontSize = 0.3.em, fontWeight = FontWeight.Normal, color = unitColor)) { append("\u00A0" + unit) }
            },
            style = MaterialTheme.typography.displayLarge.copy(lineHeight = TextUnit.Unspecified, fontWeight = FontWeight.Medium),
            maxLines = 1, softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = size.sp, stepSize = 1.sp),
        )
    }
}

// ---------------------------------------------------------------- visualizer

/** The music visualizer on its own card, while music plays. */
@Composable
internal fun VisualizerCard(state: CarUiState, actions: CarActions, modifier: Modifier) {
    val media = state.app(state.nowPlaying?.appId ?: state.activeMediaAppId)
    // A tap opens the full-screen visualizer in the player, or the player where that isn't allowed.
    Card(modifier, onClick = media?.let { { actions.openVisualizer(it) } }) {
        // The art over the card's background and under the bars, as strong as set in the layout editor.
        val artAlpha = LocalCardArt.current
        val art = state.nowPlaying?.art?.takeIf { artAlpha > 0f }
        if (art != null) Image(remember(art) { art.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = artAlpha)
        LocalDashCardHooks.current.visualizer(Modifier.fillMaxSize().padding(12.dp), LocalCardChannel.current, LocalCardBars.current)
        // What's playing, small, so the card says what it is between songs and in quiet parts.
        state.nowPlaying?.let { np ->
            Box(Modifier.fillMaxSize().padding(cardPadding(16.dp)), contentAlignment = Alignment.TopStart) {
                Text(np.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ---------------------------------------------------------------- vehicle

/** What the car reports about itself (fuel, range, odometer, tyres, doors…): only what it sends. */
@Composable
internal fun VehicleCard(car: CarData.State, modifier: Modifier) = Card(modifier, title = cardName(DashCard.VEHICLE.id)) {
    val miles = usesMiles()
    val distance = stringResource(if (miles) R.string.unit_mi else R.string.unit_km)
    val degrees = stringResource(if (miles) R.string.unit_fahrenheit else R.string.unit_celsius)
    val pressure = stringResource(if (miles) R.string.unit_psi else R.string.unit_kpa)
    fun dist(km: Float) = "%.0f %s".format(if (miles) km * 0.621371f else km, distance)
    fun temp(c: Float) = "%.0f %s".format(if (miles) c * 9 / 5 + 32 else c, degrees)
    val rows = buildList {
        car.fuel?.value?.let { f ->
            listOfNotNull(f.levelPercent?.let { "$it%" }, f.rangeKm?.let { dist(it.toFloat()) }).joinToString(" · ").takeIf { it.isNotEmpty() }
                ?.let { add(stringResource(R.string.car_data_fuel) to it + if (f.low == true) " · " + stringResource(R.string.car_data_low) else "") }
        }
        car.energyModel?.value?.batteryPercent?.let { add(stringResource(R.string.dash_vehicle_battery) to "%.0f%%".format(it)) }
        car.odometer?.value?.let { o -> add(stringResource(R.string.car_data_odometer) to dist(o.km)) }
        car.environment?.value?.temperatureC?.let { add(stringResource(R.string.dash_vehicle_outside) to temp(it)) }
        car.hvac?.value?.currentC?.let { add(stringResource(R.string.car_data_climate) to temp(it)) }
        car.gearName?.let { add(stringResource(R.string.car_data_gear) to it) }
        car.tirePressuresKpa?.value?.let { t ->
            add(stringResource(R.string.car_data_tyres) to t.joinToString(" · ") { if (miles) "%.0f".format(it * 0.145038f) else "%.0f".format(it) } + " $pressure")
        }
        car.doors?.value?.let { d ->
            val open = d.hoodOpen == true || d.trunkOpen == true || d.doorsOpen.any { it }
            add(stringResource(R.string.car_data_doors) to stringResource(if (open) R.string.dash_vehicle_open else R.string.car_data_closed))
        }
    }
    if (rows.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(cardPadding(16.dp)), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.dash_vehicle_none), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else if (LocalCarSkin.current.gauge == GaugeLook.PLAIN) {
        VehicleRows(rows, Modifier.fillMaxSize().padding(cardPadding(16.dp)))
    } else {
        VehicleGauges(car, rows, miles, distance)
    }
}

/** The car's values, as many as fit on the card. */
@Composable
private fun VehicleRows(rows: List<Pair<String, String>>, modifier: Modifier) {
    Layout(modifier = modifier, content = {
        rows.forEach { (label, value) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(skinCase(label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1)
                if (inSegments(LocalCarSkin.current.numbers, value)) SegmentText(value, MaterialTheme.typography.titleMedium)
                else Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
        }
    }) { measurables, constraints ->
        val gap = 6.dp.roundToPx()
        val lines = measurables.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
        val shown = lines.take(linesThatFit(lines.map { it.height }, gap, constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            var y = ((constraints.maxHeight - shown.sumOf { it.height } - gap * (shown.size - 1).coerceAtLeast(0)) / 2f).roundToInt()
            for (line in shown) { line.place(0, y); y += line.height + gap }
        }
    }
}

/** How many lines of [heights], [gap] apart, fit in [room] from the first on: half a line says nothing. */
internal fun linesThatFit(heights: List<Int>, gap: Int, room: Int): Int {
    var used = -gap
    return heights.takeWhile { used += it + gap; used <= room }.size
}

/** Gauges for the tank (or battery) and the range above the other rows, where the card is high enough for both. */
@Composable
private fun VehicleGauges(car: CarData.State, rows: List<Pair<String, String>>, miles: Boolean, distance: String) {
    val fuel = car.fuel?.value
    val fuelName = stringResource(R.string.car_data_fuel)
    val batteryName = stringResource(R.string.dash_vehicle_battery)
    val level = fuel?.levelPercent
    val battery = car.energyModel?.value?.batteryPercent
    val gauges = buildList {
        level?.let { add(fuelName to GaugeValue(it.toFloat(), fuelScale(), "$it", "%")) }
        battery?.let { add(batteryName to GaugeValue(it.toFloat(), fuelScale(), "%.0f".format(it), "%")) }
        fuel?.rangeKm?.let {
            val range = if (miles) it * 0.621371f else it.toFloat()
            add(null to GaugeValue(range, rangeScale(miles, range), "%.0f".format(range), distance))
        }
    }.take(2)
    // The rows the gauges say already: fuel (level and range) and the battery.
    val said = listOfNotNull(fuelName.takeIf { level != null }, batteryName.takeIf { battery != null })
    val rest = rows.filter { it.first !in said }
    BoxWithConstraints(Modifier.fillMaxSize().padding(cardPadding(16.dp))) {
        if (gauges.isEmpty() || !vehicleGaugesFit(maxHeight, rest.size)) {
            VehicleRows(rows, Modifier.fillMaxSize())
            return@BoxWithConstraints
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                gauges.forEach { (name, value) -> SkinGauge(value, name, Modifier.weight(1f).fillMaxHeight()) }
            }
            if (rest.isNotEmpty()) VehicleRows(rest, Modifier.fillMaxWidth())
        }
    }
}

/** Whether the gauges have their height above [rows] plain rows. */
internal fun vehicleGaugesFit(height: Dp, rows: Int): Boolean = height >= 120.dp + 36.dp * rows

@Composable
private fun CallButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: androidx.compose.ui.graphics.Color,
                       modifier: Modifier = Modifier, onClick: () -> Unit) {
    // The buttons drivers use most: the full touch target, as on the call strip this card replaces.
    Box(modifier.size(LocalCarDimens.current.touchTarget).clip(CircleShape).background(color).carClickable(CircleShape, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = LocalCarColors.current.onCall)
    }
}

// ---------------------------------------------------------------- queue

/**
 * The playing app's queue, from the current track on: press a track to play it. The list follows the
 * current track (it scrolls back to it when the song changes); the knob walks the rows.
 */
@Composable
internal fun QueueCard(state: CarUiState, actions: CarActions, modifier: Modifier) = Card(modifier, title = stringResource(R.string.dash_queue_title)) {
    val queue = state.mediaQueue
    if (queue.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(cardPadding(16.dp)), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.dash_queue_empty), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        return@Card
    }
    val playing = queue.indexOfFirst { it.current }.coerceAtLeast(0)
    // While driving: the current track and the next ones, a few at most, like the other lists.
    val shown = queueShown(queue, playing, state.drivingRestricted)
    val current = if (state.drivingRestricted) 0 else playing
    val currentTrack = shown.getOrNull(current)
    val keys = remember(shown) { queueRowKeys(shown) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = current)
    val currentFocus = remember { FocusRequester() }
    var cardHasFocus by remember { mutableStateOf(false) }
    // Knob move count when a track was picked in this card (-1 when none is pending): if the app
    // re-keys the queue and disposes the pressed row before the effect runs, this still restores
    // focus to the newly playing row (unless the driver already moved the knob elsewhere).
    var restoreFocusAtMove by remember { mutableIntStateOf(-1) }
    LaunchedEffect(restoreFocusAtMove) {
        if (restoreFocusAtMove >= 0) {
            delay(QUEUE_FOCUS_RESTORE_MS)
            restoreFocusAtMove = -1
        }
    }
    val editing = LocalDashEditing.current
    // Follow a song change (not just tracks appended at the end), keeping knob focus on the newly
    // playing row when focus was in this card.
    LaunchedEffect(current, currentTrack?.id, currentTrack?.title, currentTrack?.subtitle) {
        val keepFocus = shouldFocusCurrentQueueRow(CarFocusVisibility.keyInput, editing, cardHasFocus, restoreFocusAtMove, CarFocusVisibility.knobMoves)
        restoreFocusAtMove = -1
        list.scrollToItem(current)
        if (keepFocus) {
            withFrameNanos { }
            runCatching { currentFocus.requestFocus() }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().onFocusChanged { cardHasFocus = it.hasFocus }) {
    // One text size for every row (per-row fitting made them uneven): from the card's width.
    val titleSize = (maxWidth.value / 12f).coerceIn(14f, 18f).sp
    val subSize = (titleSize.value * 0.72f).coerceAtLeast(10f).sp
    Column(Modifier.fillMaxSize().padding(cardPadding(8.dp, 10.dp))) {
        if (!LocalCardTitled.current) Text(skinCase(stringResource(R.string.dash_queue_title)), style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) {
            // Keyed by id + occurrence so trimming/shifting the queue keeps the focused row alive,
            // while buggy apps repeating queue ids still can't crash the list.
            itemsIndexed(shown, key = { i, _ -> keys[i] }) { i, track ->
                val shape = MaterialTheme.shapes.medium
                val thumb = rememberQueueArt(track, state.nowPlaying?.art)
                val onBg = if (track.current) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                val subColor = if (track.current) onBg.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                Row(
                    Modifier.fillMaxWidth().heightIn(min = LocalCarDimens.current.touchTarget).clip(shape)
                        .background(if (track.current) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .let { if (i == current) it.focusRequester(currentFocus) else it }
                        // Keep the current row focusable so becoming current after a press doesn't drop knob focus;
                        // clicking the already-playing track is simply a no-op.
                        .carClickable(shape, enabled = !editing) {
                            if (!track.current) {
                                if (CarFocusVisibility.keyInput) restoreFocusAtMove = CarFocusVisibility.knobMoves
                                actions.mediaSkipTo(track)
                            }
                        }
                        .padding(start = 8.dp, top = 8.dp, end = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QueueThumbnail(thumb, current = track.current)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = titleSize, lineHeight = titleSize * 1.2f),
                            color = onBg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (track.subtitle.isNotEmpty()) {
                            Text(track.subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = subSize, lineHeight = subSize * 1.2f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis, color = subColor)
                        }
                    }
                    if (track.current) {
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Rounded.Equalizer, null, tint = onBg, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
    }
}

private val QUEUE_ART_SIZE = 48.dp
private val QUEUE_ART_CORNER = 8.dp
private const val QUEUE_ART_PX = 128

/** How long a pending knob pick in [QueueCard] waits for the player to update the queue before expiring. */
private const val QUEUE_FOCUS_RESTORE_MS = 2_500L

/**
 * Stable, collision-free `LazyColumn` keys for [queue]: `"<id>#<occurrence>"`. Unlike positional
 * keys (`"$i:$id"`), a track keeps its key when earlier tracks drop off the front of the queue, so
 * Compose doesn't dispose the focused row; duplicate ids from buggy apps still get distinct keys.
 */
internal fun queueRowKeys(queue: List<QueueTrack>): List<String> {
    val seen = HashMap<Long, Int>(queue.size)
    return queue.map { track ->
        val occurrence = seen[track.id] ?: 0
        seen[track.id] = occurrence + 1
        "${track.id}#$occurrence"
    }
}

/**
 * Whether [QueueCard] should move focus onto the newly playing row after a song change: only in
 * key/knob mode outside the layout editor, and only when focus is in the card or a track was just
 * picked here without the driver moving the knob elsewhere since.
 */
internal fun shouldFocusCurrentQueueRow(
    keyInput: Boolean,
    editing: Boolean,
    cardHasFocus: Boolean,
    restoreFocusAtMove: Int,
    knobMoves: Int,
): Boolean = keyInput && !editing && (cardHasFocus || (restoreFocusAtMove >= 0 && restoreFocusAtMove == knobMoves))

/** Square rounded album-art thumbnail for a queue row, or a neutral music-note tile when unavailable. */
@Composable
private fun QueueThumbnail(art: Bitmap?, current: Boolean) {
    val shape = RoundedCornerShape(QUEUE_ART_CORNER)
    if (art != null) {
        Image(art.asImageBitmap(), null, Modifier.size(QUEUE_ART_SIZE).clip(shape), contentScale = ContentScale.Crop)
    } else {
        val tileBg = if (current) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f)
            else MaterialTheme.colorScheme.surfaceContainerHighest
        val iconTint = if (current) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant
        Box(Modifier.size(QUEUE_ART_SIZE).clip(shape).background(tileBg), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, tint = iconTint, modifier = Modifier.size(24.dp))
        }
    }
}

/** Resolves a queue track's thumbnail from its embedded bitmap, cached/async URI or bytes, or now-playing art for the active row. */
@Composable
private fun rememberQueueArt(track: QueueTrack, nowPlayingArt: Bitmap?): Bitmap? {
    if (track.art != null) return track.art
    val hooks = LocalDashCardHooks.current
    val uri = track.artUri
    val data = track.artData
    val owner = track.owner
    val dataKey = remember(data) { data?.let { "${it.size}:${it.contentHashCode()}" } }
    val hasSource = uri != null || data != null
    val loaded by produceState(
        initialValue = if (hasSource) hooks.cachedMediaArt(uri, data, owner, QUEUE_ART_PX) else null,
        key1 = uri, key2 = dataKey, key3 = owner,
    ) {
        if (!hasSource) { value = null; return@produceState }
        val cached = hooks.cachedMediaArt(uri, data, owner, QUEUE_ART_PX)
        if (cached != null) { value = cached; return@produceState }
        value = hooks.loadMediaArt(uri, data, owner, QUEUE_ART_PX)
    }
    return loaded ?: if (track.current) nowPlayingArt else null
}

/** Rows the queue card shows while driving at most. */
internal const val QUEUE_DRIVING_ROWS = 6

/** The queue card's tracks: all of them parked; while [driving], [current] and the next ones, [QUEUE_DRIVING_ROWS] at most. */
internal fun <T> queueShown(queue: List<T>, current: Int, driving: Boolean): List<T> =
    if (driving) queue.drop(current.coerceIn(0, queue.size)).take(QUEUE_DRIVING_ROWS) else queue

/**
 * Thickens a one-color glyph (a turn arrow) by drawing it again around a small circle of [radius]:
 * the apps' maneuver icons are thin line drawings, hard to read at a glance in a small card.
 */
internal fun Modifier.boldGlyph(radius: Dp): Modifier = drawWithContent {
    val r = radius.toPx()
    if (r >= 0.5f) for (i in 0 until 12) {
        val a = i * (Math.PI / 6)
        translate((r * kotlin.math.cos(a)).toFloat(), (r * kotlin.math.sin(a)).toFloat()) { this@drawWithContent.drawContent() }
    }
    drawContent()
}
