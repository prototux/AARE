package net.prototux.aare.ui.car

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.foundation.text.TextAutoSize
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.car.app.model.CarIcon
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.car.CarData
import net.prototux.aare.car.Calls
import net.prototux.aare.host.templates.CarFormat
import net.prototux.aare.host.templates.maneuverVector
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarColors
import java.util.Locale

/**
 * What the dashboard's newer cards need from the car runtime, which the shell doesn't know:
 * the navigation app's turn icons and the music visualizer. The defaults draw without them.
 */
internal class DashCardHooks(
    /** The navigation app's own icon (a maneuver arrow) at this size in px, from that app's package. */
    val icon: (CarIcon, Int, String?) -> ImageBitmap? = { _, _, _ -> null },
    /** The visualizer for the visualizer card: one channel or both mixed, and its bar colours (null: the app's). */
    val visualizer: @Composable (Modifier, net.prototux.aare.audio.Mix, String?) -> Unit = { _, _, _ -> },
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

/** The turn: its [distance] and [road]; the trip: [arrival], time and distance left. Null: not known. */
internal class Turn(
    val distance: String?,
    val road: String?,
    val arrival: String?,
    /** The arrival without AM/PM (for a narrow card: the next hours are clear enough), on a 12-hour clock. */
    val arrivalShort: String?,
    val timeLeft: String?,
    val distanceLeft: String?,
)

/** What the navigation app guides to now, or Google Maps or Waze on the phone; null without a route. */
@Composable
internal fun currentTurn(state: CarUiState): Turn? {
    val trip = state.trip
    val step = trip?.steps?.firstOrNull()
    val phone = state.phoneGuidance
    val context = LocalContext.current
    if (step != null) {
        val dest = trip.destinationTravelEstimates.firstOrNull()
        val arrival = dest?.arrivalTimeAtDestination?.let { DateFormat.getTimeFormat(context).format(it.timeSinceEpochMillis) }
        return Turn(
            distance = trip.stepTravelEstimates.firstOrNull()?.remainingDistance?.let { CarFormat.distance(it.displayDistance, it.displayUnit) },
            road = (step.road ?: step.cue ?: trip.currentRoad)?.toString()?.takeIf { it.isNotBlank() },
            arrival = arrival,
            arrivalShort = dest?.arrivalTimeAtDestination?.let {
                if (DateFormat.is24HourFormat(context)) arrival else java.text.SimpleDateFormat("h:mm", java.util.Locale.getDefault()).format(java.util.Date(it.timeSinceEpochMillis))
            },
            timeLeft = dest?.remainingTimeSeconds?.let(CarFormat::duration),
            distanceLeft = dest?.remainingDistance?.let { CarFormat.distance(it.displayDistance, it.displayUnit) },
        )
    }
    if (phone == null) return null
    return Turn(phone.primary.takeIf { it.isNotBlank() }, phone.secondary.takeIf { it.isNotBlank() }, null, null, phone.detail.takeIf { it.isNotBlank() }, null)
}

/** The next turn's arrow, [dp] high. */
@Composable
internal fun TurnArrow(state: CarUiState, dp: Int) {
    val step = state.trip?.steps?.firstOrNull()
    val phone = state.phoneGuidance
    val icon = step?.maneuver?.icon?.let { LocalDashCardHooks.current.icon(it, dp * 2, state.tripPackage) }
    val vector = step?.maneuver?.type?.let { maneuverVector(it) }
    val tint = MaterialTheme.colorScheme.onSurface
    // The apps' arrows are thin line drawings: thickened, so they read at a glance.
    val m = Modifier.size(dp.dp).boldGlyph((dp * 0.035f).dp)
    when {
        icon != null -> Image(icon, null, m)
        step == null && phone?.arrow != null ->
            Image(phone.arrow.asImageBitmap(), null, m, colorFilter = ColorFilter.tint(tint, BlendMode.SrcIn))
        vector != null -> Icon(vector, null, m, tint = tint)
        else -> Icon(Icons.Rounded.Navigation, null, m, tint = tint)
    }
}

/**
 * The next turn (arrow, distance, road) and the trip (arrival time, time left, distance left).
 * A thin strip gets one line. Tapping it opens the navigation app.
 */
@Composable
internal fun TripCard(state: CarUiState, actions: CarActions, compact: Boolean, modifier: Modifier) {
    val nav = state.app(state.activeNavAppId)
    Card(modifier, onClick = nav?.let { { actions.openApp(it) } }) {
        val turn = currentTurn(state) ?: run {
            Box(Modifier.fillMaxSize().padding(cardPadding(16.dp)), contentAlignment = Alignment.Center) {
                FitText(stringResource(R.string.dash_trip_none), MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Card
        }
        val turnDistance = turn.distance
        val road = turn.road
        val arrival = turn.arrival
        val arrivalShort = turn.arrivalShort
        val timeLeft = turn.timeLeft
        val distanceLeft = turn.distanceLeft
        val arrow: @Composable (Int) -> Unit = { dp -> TurnArrow(state, dp) }
        val tripLine = listOfNotNull(
            arrival?.let { stringResource(R.string.dash_trip_arrival, it) }, timeLeft, distanceLeft,
        ).joinToString(" · ")
        if (compact) {
            Row(Modifier.fillMaxSize().padding(cardPadding(16.dp, 0.dp)), verticalAlignment = Alignment.CenterVertically) {
                arrow(52)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    FitText(listOfNotNull(turnDistance, road).joinToString(" · "), MaterialTheme.typography.titleMedium, minSize = 12.sp)
                    if (tripLine.isNotEmpty()) FitText(tripLine, MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, minSize = 10.sp)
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
                        turnDistance?.let { FitText(it, MaterialTheme.typography.displaySmall, maxSize = (h * 0.34f).coerceAtMost(110f).sp, minSize = 14.sp) }
                        road?.let { FitText(it, MaterialTheme.typography.titleLarge, maxSize = (h * 0.19f).coerceAtMost(56f).sp, minSize = 11.sp, maxLines = 2) }
                        // A phone app's trip is one line of its notification: under the turn, a column of its own would leave it tiny.
                        if (arrival == null && distanceLeft == null) timeLeft?.let {
                            FitText(it, MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, maxSize = (h * 0.17f).coerceAtMost(44f).sp, minSize = 12.sp)
                        }
                    }
                    if (arrival == null && distanceLeft == null) return@Row
                    Spacer(Modifier.width(10.dp))
                    // The trip shares the width with the turn, which matters more: the text shrinks to fit.
                    Column(Modifier.weight(1.1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val short = h < 150f
                        (if (short) arrivalShort ?: arrival else arrival)?.let { FitText(it, MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, maxSize = (h * 0.34f).coerceAtMost(96f).sp, minSize = 13.sp, textAlign = TextAlign.End) }
                        // A short card: no "Arrival" label (the time in color says it), the time and
                        // distance left on a line each so neither is cut off.
                        if (!short) arrival?.let { FitText(stringResource(R.string.dash_trip_arrival_label), MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxSize = (h * 0.1f).coerceAtMost(28f).sp, minSize = 10.sp, textAlign = TextAlign.End) }
                        // The minutes left are what's glanced at: big; the distance left smaller.
                        timeLeft?.let { FitText(it, MaterialTheme.typography.titleLarge, maxSize = (h * 0.28f).coerceAtMost(80f).sp, minSize = 12.sp, textAlign = TextAlign.End) }
                        distanceLeft?.let { FitText(it, MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxSize = (h * (if (short) 0.15f else 0.17f)).coerceAtMost(44f).sp, minSize = 10.sp, textAlign = TextAlign.End) }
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
                    turnDistance?.let { FitText(it, MaterialTheme.typography.displaySmall, maxSize = (42 * s).sp, minSize = 14.sp, textAlign = TextAlign.Center) }
                    road?.let { FitText(it, MaterialTheme.typography.titleLarge, maxSize = (24 * s).sp, minSize = 11.sp, maxLines = 2, textAlign = TextAlign.Center) }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    arrival?.let { FitText(it, MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, maxSize = (46 * s).sp, minSize = 13.sp, textAlign = TextAlign.Center) }
                    arrival?.let { FitText(stringResource(R.string.dash_trip_arrival_label), MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxSize = (15 * s).sp, minSize = 10.sp, textAlign = TextAlign.Center) }
                    timeLeft?.let { FitText(it, MaterialTheme.typography.titleLarge, maxSize = (32 * s).sp, minSize = 12.sp, textAlign = TextAlign.Center) }
                    distanceLeft?.let { FitText(it, MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxSize = (20 * s).sp, minSize = 11.sp, textAlign = TextAlign.Center) }
                }
            }
        }
    }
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
        val size = minOf(maxWidth.value / 2.7f, maxHeight.value / (if (showDate) 1.55f else 1.2f), 260f).coerceAtLeast(20f)
        val dateSize = (size * 0.26f).coerceIn(14f, 44f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Its colour given, not taken from around it: also drawn outside a card (the phone's preview).
            FitText(time, MaterialTheme.typography.displayLarge.copy(lineHeight = (size * 1.1f).sp), color = MaterialTheme.colorScheme.onSurface,
                maxSize = size.sp, minSize = 20.sp)
            if (showDate) FitText(date, MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxSize = dateSize.sp, minSize = 12.sp)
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
    Card(modifier, onClick = phoneApp?.let { { actions.openApp(it) } }) {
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
                        Text(if (call.ringing) stringResource(R.string.phone_incoming_call) else "${elapsed / 60}:${"%02d".format(elapsed % 60)}",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    if (!small) {
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.dash_card_phone), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- speed

/** The car's speed, large, in mph or km/h. */
@Composable
internal fun SpeedCard(car: CarData.State, modifier: Modifier) = Card(modifier) {
    val mps = car.speed?.value?.metersPerSecond
    val miles = usesMiles()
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

/** What the car reports about itself (fuel, range, odometer, tyres, doors…), as name and value: only what it sends. */
@Composable
internal fun vehicleRows(car: CarData.State): List<Pair<String, String>> {
    val miles = usesMiles()
    fun dist(km: Float) = if (miles) "%.0f mi".format(km * 0.621371f) else "%.0f km".format(km)
    fun temp(c: Float) = if (miles) "%.0f °F".format(c * 9 / 5 + 32) else "%.0f °C".format(c)
    return buildList {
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
            add(stringResource(R.string.car_data_tyres) to t.joinToString(" · ") { if (miles) "%.0f".format(it * 0.145038f) else "%.0f".format(it) } + if (miles) " psi" else " kPa")
        }
        car.doors?.value?.let { d ->
            val open = d.hoodOpen == true || d.trunkOpen == true || d.doorsOpen.any { it }
            add(stringResource(R.string.car_data_doors) to stringResource(if (open) R.string.dash_vehicle_open else R.string.car_data_closed))
        }
    }
}

@Composable
internal fun VehicleCard(car: CarData.State, modifier: Modifier) = Card(modifier) {
    val rows = vehicleRows(car)
    if (rows.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(cardPadding(16.dp)), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.dash_vehicle_none), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        // A low card has no room for all a car may send: the rest is there to scroll to.
        val scroll = rememberScrollState()
        Column(Modifier.fillMaxSize().fadesOut(scroll, row = false).verticalScroll(scroll).padding(cardPadding(16.dp)), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
            rows.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    FitText(value, MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), minSize = 12.sp, textAlign = TextAlign.End)
                }
            }
        }
    }
}

@Composable
private fun CallButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: androidx.compose.ui.graphics.Color,
                       modifier: Modifier = Modifier, onClick: () -> Unit) {
    // The buttons drivers use most: the full touch target, as on the call strip this card replaces.
    Box(modifier.size(LocalCarDimens.current.touchTarget).clip(CircleShape).background(color).carClickable(CircleShape, onClick = onClick), contentAlignment = Alignment.Center) {
        ButtonIcon(icon, label, tint = LocalCarColors.current.onCall)
    }
}

// ---------------------------------------------------------------- queue

/**
 * The playing app's queue, from the current track on: press a track to play it. The list follows the
 * current track (it scrolls back to it when the song changes); the knob walks the rows.
 */
@Composable
internal fun QueueCard(state: CarUiState, actions: CarActions, modifier: Modifier) = Card(modifier) {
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
    val list = rememberLazyListState(initialFirstVisibleItemIndex = current)
    val editing = LocalDashEditing.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // A low card has room for one track: the next one, as the current one is on the music's card.
    val top = if (maxHeight < 200.dp) (current + 1).coerceAtMost(shown.lastIndex) else current
    LaunchedEffect(top, shown.size) { list.scrollToItem(top) }
    // One text size for every row (per-row fitting made them uneven): from the card's width.
    val titleSize = (maxWidth.value / 12f).coerceIn(14f, 18f).sp
    val subSize = (titleSize.value * 0.72f).coerceAtLeast(10f).sp
    Column(Modifier.fillMaxSize().padding(cardPadding(8.dp, 10.dp))) {
        Text(stringResource(R.string.dash_queue_title), style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
        LazyColumn(Modifier.fillMaxWidth().weight(1f).fadesOut(list, row = false), state = list) {
            // keyed on the position too: buggy apps repeat queue ids, and duplicate keys crash the list
            itemsIndexed(shown, key = { i, t -> "$i:${t.id}" }) { _, track ->
                val shape = MaterialTheme.shapes.medium
                Row(
                    Modifier.fillMaxWidth().heightIn(min = LocalCarDimens.current.touchTarget).clip(shape)
                        .background(if (track.current) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .carClickable(shape, enabled = !editing && !track.current) { actions.mediaSkipTo(track) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                        if (track.current) Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f)) {
                        val onBg = if (track.current) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                        Text(track.title, style = MaterialTheme.typography.titleMedium.copy(fontSize = titleSize, lineHeight = titleSize * 1.2f),
                            color = onBg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (track.subtitle.isNotEmpty()) {
                            Text(track.subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = subSize, lineHeight = subSize * 1.2f), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, color = if (track.current) onBg else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    }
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
