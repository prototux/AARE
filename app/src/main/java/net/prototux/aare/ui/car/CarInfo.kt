package net.prototux.aare.ui.car

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AirlineSeatReclineNormal
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.OilBarrel
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Scale
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TireRepair
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform
import net.prototux.aare.R
import net.prototux.aare.car.CarData
import net.prototux.aare.car.DtcCodes
import net.prototux.aare.car.usesFahrenheit
import net.prototux.aare.host.templates.CarFormat
import net.prototux.aare.obd.ObdReadings
import net.prototux.aare.obdapp.ObdApp
import net.prototux.aare.ui.theme.ButtonIcon
import kotlin.math.abs

/*
 * The car info card: what the car tells of itself, as much of it as the user chose, in their order. A car sends only
 * some of it, and what it doesn't send takes no room. The battery (or the tank) is large on top of the rest.
 */

/** What a car, or an OBD2 adapter in it, can tell. */
enum class CarInfo(
    /** Stored in the settings: never change it once released. */
    val id: String,
    @StringRes val label: Int, val icon: ImageVector,
    /** Only an OBD2 adapter gives it. */
    val adapter: Boolean = false,
) {
    BATTERY("battery", R.string.dash_vehicle_battery, CarBattery),
    RANGE("range", R.string.car_info_range, Icons.Rounded.Route),
    ENERGY("energy", R.string.car_info_energy, Icons.Rounded.BatteryChargingFull),
    POWER("power", R.string.car_info_power, Icons.Rounded.Bolt),
    BATTERY_TEMPERATURE("battery_temperature", R.string.car_data_battery_temperature, CarBattery),
    CONSUMPTION("consumption", R.string.car_info_consumption, Icons.Rounded.Insights),
    CHARGE_DONE("charge_done", R.string.car_data_charge_done, Icons.Rounded.Timer),
    MAX_CHARGING("max_charging", R.string.car_data_max_charging, Icons.Rounded.EvStation),
    FUEL("fuel", R.string.car_data_fuel, Icons.Rounded.LocalGasStation),
    OUTSIDE("outside", R.string.dash_vehicle_outside, Icons.Rounded.Thermostat),
    CLIMATE("climate", R.string.car_data_climate, Icons.Rounded.AcUnit),
    SPEED("speed", R.string.car_data_speed, Icons.Rounded.Speed),
    CRUISE("cruise", R.string.car_data_cruise, Icons.Rounded.Speed),
    GEAR("gear", R.string.car_data_gear, Icons.Rounded.SwapVert),
    PARKING_BRAKE("parking_brake", R.string.car_data_parking_brake, Icons.Rounded.LocalParking),
    ODOMETER("odometer", R.string.car_data_odometer, Icons.Rounded.Straighten),
    TRIP("trip", R.string.car_info_trip, Icons.Rounded.Timeline),
    TYRES("tyres", R.string.car_data_tyres, Icons.Rounded.TireRepair),
    DOORS("doors", R.string.car_data_doors, Icons.Rounded.DirectionsCar),
    LIGHTS("lights", R.string.car_data_lights, Icons.Rounded.Highlight),
    HEADING("heading", R.string.car_data_compass, Icons.Rounded.Explore),
    SATELLITES("satellites", R.string.car_data_satellites, Icons.Rounded.SatelliteAlt),
    PRESSURE("pressure", R.string.car_info_pressure, Icons.Rounded.Compress),
    PASSENGER("passenger", R.string.car_data_passenger, Icons.Rounded.AirlineSeatReclineNormal),
    TOLL_CARD("toll_card", R.string.car_data_toll, Icons.Rounded.CreditCard),
    WEIGHT("weight", R.string.car_data_weight, Icons.Rounded.Scale),
    TROUBLE_CODES("trouble_codes", R.string.car_data_dtc, Icons.Rounded.WarningAmber),
    RPM("rpm", R.string.car_data_rpm, Icons.Rounded.Speed),
    COOLANT("coolant", R.string.obd_coolant, Icons.Rounded.WaterDrop, adapter = true),
    OIL("oil", R.string.car_info_oil, Icons.Rounded.OilBarrel, adapter = true),
    ENGINE_LOAD("engine_load", R.string.obd_load, Icons.Rounded.Speed, adapter = true),
    BOOST("boost", R.string.obd_boost, Icons.Rounded.Air, adapter = true),
    INTAKE_AIR("intake_air", R.string.obd_intake_air, Icons.Rounded.Air, adapter = true),
    LOW_VOLTAGE("low_voltage", R.string.car_info_low_voltage, Icons.Rounded.Bolt, adapter = true),
    ETHANOL("ethanol", R.string.obd_ethanol, Icons.Rounded.LocalGasStation, adapter = true);

    /** No car sends it: AARE has it from the battery's level ([net.prototux.aare.car.EnergyMeter]). */
    val workedOut: Boolean get() = this == POWER || this == CONSUMPTION

    companion object {
        /** Until the user chooses: what one looks for on the road. */
        val DEFAULT = listOf(BATTERY, RANGE, ENERGY, POWER, BATTERY_TEMPERATURE, CONSUMPTION, CHARGE_DONE, FUEL, OUTSIDE, CLIMATE, ODOMETER, TYRES, DOORS)

        /** The user's choice by id, null for none made yet; without what this version doesn't know. */
        fun parse(chosen: List<String>?): List<CarInfo> = chosen?.mapNotNull { id -> entries.firstOrNull { it.id == id } }?.distinct() ?: DEFAULT
    }
}

/** The units this phone's country drives in. [american]: Fahrenheit and pounds as well. */
@Immutable
internal data class CarUnits(val miles: Boolean, val american: Boolean) {
    companion object { fun here() = CarUnits(usesMiles(), usesFahrenheit()) }
}

/** A text by its resource, with what goes into it. */
internal fun interface Words { fun of(@StringRes id: Int, vararg with: Any): String }

/** How a reading stands out from the others. */
internal enum class Tone { PLAIN, CHARGING, WARM, LOW, /** The car will say, but hasn't yet. */ AWAITED }

/** One [info] as the car has it now. */
@Immutable
internal data class CarReading(
    val info: CarInfo, val value: String, val unit: String? = null,
    /** What it is, where [CarInfo.label] can say more now. */
    val label: String,
    /** How full the battery or the tank is: the one that stands large on the card. */
    val main: Boolean = false,
    val tone: Tone = Tone.PLAIN,
) {
    /** The value with its unit; a degree or percent sign is part of the value. */
    val full: String get() = if (unit == null) value else "$value\u00A0$unit"
}

/** This as [car] and the adapter ([obd]) tell it now; null: they don't. [warming]: AARE has the car warm its battery. */
internal fun CarInfo.read(car: CarData.State, obd: ObdReadings?, warming: Boolean, units: CarUnits, words: Words): CarReading? {
    fun of(value: String, @StringRes unit: Int? = null, label: String = words.of(this.label), main: Boolean = false, tone: Tone = Tone.PLAIN) =
        CarReading(this, value, unit?.let { words.of(it) }, label, main, tone)
    fun number(v: Float) = if (abs(v) < 9.95f) "%.1f".format(v) else "%.0f".format(v)
    fun way(km: Float) = of("%,.0f".format(if (units.miles) km * MILES else km), if (units.miles) R.string.unit_mi else R.string.unit_km)
    fun degrees(c: Float) = temperatureLabel(c, units.american)
    fun yesNo(b: Boolean) = of(words.of(if (b) R.string.car_data_yes else R.string.car_data_no).capital())
    fun onOff(b: Boolean) = words.of(if (b) R.string.car_data_on else R.string.car_data_off).capital()
    val battery = car.energyModel?.value
    val power = car.energyUse?.powerW
    // Below 0 in reverse.
    val speed = car.speed?.value?.metersPerSecond?.let { abs(it) }
    val charging = (battery?.chargeDoneInSeconds ?: 0) > 0 || power != null && power < 0 && (speed ?: 0f) < 0.5f
    return when (this) {
        CarInfo.BATTERY -> car.batteryPercent?.let {
            of("%.0f%%".format(it), main = true, tone = if (charging) Tone.CHARGING else if (it <= LOW_PERCENT) Tone.LOW else Tone.PLAIN)
        } ?: if (car.batteryAwaited) of("–%", label = words.of(R.string.car_info_awaited), main = true, tone = Tone.AWAITED) else null
        CarInfo.RANGE -> (car.fuel?.value?.rangeKm?.toFloat())?.let { way(it).copy(tone = if (car.fuel.value.low == true) Tone.LOW else Tone.PLAIN) }
        // Not of how much: what a car counts as full goes with the cold and its age, and isn't the battery's size.
        CarInfo.ENERGY -> battery?.batteryWh?.let { of("%.1f".format(it / 1000f), R.string.unit_kwh) }
        CarInfo.POWER -> power?.let {
            if (it < -50) of(number(-it / 1000), R.string.unit_kw, words.of(R.string.car_info_power_in), tone = Tone.CHARGING)
            else of(number(maxOf(it, 0f) / 1000), R.string.unit_kw, words.of(if (car.energyUse.stepWh > 0) R.string.car_info_power_average else label))
        }
        CarInfo.BATTERY_TEMPERATURE -> {
            // Short beside its icon, a battery's: there is little room on the card.
            val label = words.of(if (warming) R.string.car_info_warming else R.string.dash_vehicle_battery)
            val tone = if (warming) Tone.WARM else Tone.PLAIN
            battery?.batteryTemperatureC?.let { of(degrees(it), label = label, tone = tone) } ?: if (warming) of(onOff(true), label = label, tone = tone) else null
        }
        CarInfo.CONSUMPTION -> car.energyUse?.let { use ->
            use.per100Km?.let { per100 ->
                of("%.1f".format(if (units.miles) 100 * MILES / per100 else per100), if (units.miles) R.string.unit_mi_kwh else R.string.unit_kwh_100km,
                    words.of(R.string.car_info_drive_used, "%.1f".format(use.usedWh / 1000f)))
            }
        }
        // The car sends an empty time while it isn't plugged in.
        CarInfo.CHARGE_DONE -> battery?.chargeDoneInSeconds?.takeIf { it > 0 }?.let { s -> CarFormat.duration(s.toLong())?.let { of(it, tone = Tone.CHARGING) } }
        CarInfo.MAX_CHARGING -> battery?.maxChargeW?.let { of(number(it / 1000f), R.string.unit_kw) }
        CarInfo.FUEL -> (car.fuel?.value?.levelPercent?.toFloat()?.takeIf { !car.electric } ?: obd?.fuel)?.let {
            of("%.0f%%".format(it), main = true, tone = if (car.fuel?.value?.low == true || it <= LOW_PERCENT) Tone.LOW else Tone.PLAIN)
        }
        CarInfo.OUTSIDE -> (car.environment?.value?.temperatureC ?: battery?.outsideTemperatureC ?: obd?.outside)?.let {
            of(degrees(it), label = words.of(label) + if ((car.environment?.value?.rain ?: 0) > 0) ", " + words.of(R.string.car_data_rain) else "")
        }
        CarInfo.CLIMATE -> {
            val hvac = car.hvac?.value
            hvac?.currentC?.let { of(degrees(it), label = hvac.targetC?.let { to -> words.of(R.string.car_info_cabin_set, degrees(to)) } ?: words.of(R.string.car_info_cabin)) }
                ?: hvac?.targetC?.let { of(degrees(it)) } ?: battery?.hvacOn?.let { of(onOff(it)) }
        }
        CarInfo.SPEED -> (speed?.let { it * 3.6f } ?: obd?.speed)?.let {
            of("%.0f".format(if (units.miles) it * MILES else it), if (units.miles) R.string.dash_speed_mph else R.string.dash_speed_kmh)
        }
        CarInfo.CRUISE -> car.speed?.value?.cruiseSetSpeed?.let { of("$it") }
        CarInfo.GEAR -> car.gear?.value?.let { of(when (it) { 0 -> "N"; 100 -> "D"; 101 -> "P"; 102 -> "R"; else -> "$it" }) }
        CarInfo.PARKING_BRAKE -> car.parkingBrake?.value?.let { of(onOff(it)) }
        CarInfo.ODOMETER -> car.odometer?.value?.let { way(it.km) }
        CarInfo.TRIP -> car.odometer?.value?.tripKm?.let { way(it) }
        CarInfo.TYRES -> car.tirePressuresKpa?.value?.takeIf { it.isNotEmpty() }?.let { all ->
            of(all.joinToString(" · ") { "%.0f".format(if (units.miles) it * PSI else it) }, if (units.miles) R.string.unit_psi else R.string.unit_kpa)
        }
        CarInfo.DOORS -> car.doors?.value?.let { d ->
            val open = listOfNotNull(R.string.car_data_hood.takeIf { d.hoodOpen == true }, R.string.car_data_trunk.takeIf { d.trunkOpen == true }) + d.doorsOpen.filter { it }.map { R.string.car_data_door }
            if (open.isEmpty()) of(words.of(R.string.car_data_closed).capital())
            else of(open.distinct().joinToString(", ") { words.of(it) }.capital(), label = words.of(R.string.dash_vehicle_open), tone = Tone.WARM)
        }
        CarInfo.LIGHTS -> car.lights?.value?.let { l ->
            if (l.hazard == true) of(words.of(R.string.car_data_hazard).capital(), tone = Tone.WARM) else l.headLights?.let { of(onOff(it != CarData.HeadLights.OFF)) }
        }
        CarInfo.HEADING -> car.compass?.value?.let { of("%.0f°".format(it.bearingDeg)) }
        CarInfo.SATELLITES -> car.satellites?.value?.let { s -> of(listOfNotNull(s.inUse, s.inView).joinToString(" / ")) }
        CarInfo.PRESSURE -> car.environment?.value?.pressureKpa?.let { of("%.0f".format(it), R.string.unit_kpa) }
        CarInfo.PASSENGER -> car.passengerPresent?.value?.let { yesNo(it) }
        CarInfo.TOLL_CARD -> car.tollCardPresent?.value?.let { yesNo(it) }
        CarInfo.WEIGHT -> battery?.massKg?.let { of("%,.0f".format(if (units.american) it * POUNDS else it.toFloat()), if (units.american) R.string.unit_lb else R.string.unit_kg) }
        CarInfo.TROUBLE_CODES -> car.diagnostics?.value?.let { DtcCodes.decode(it) }?.let { codes ->
            if (codes.isEmpty()) yesNo(false) else of(codes.take(2).joinToString(", ") + if (codes.size > 2) " +${codes.size - 2}" else "", tone = Tone.LOW)
        }
        CarInfo.RPM -> (car.rpm?.value ?: obd?.rpm)?.let { of("%,.0f".format(it)) }
        CarInfo.COOLANT -> obd?.coolant?.let { of(degrees(it)) }
        CarInfo.OIL -> obd?.oil?.let { of(degrees(it)) }
        CarInfo.ENGINE_LOAD -> obd?.load?.let { of("%.0f%%".format(it)) }
        CarInfo.BOOST -> obd?.boost?.let { of("%+.2f".format(it), R.string.unit_bar) }
        CarInfo.INTAKE_AIR -> obd?.intakeAir?.let { of(degrees(it)) }
        CarInfo.LOW_VOLTAGE -> obd?.battery?.let { of("%.1f".format(it), R.string.unit_volt) }
        CarInfo.ETHANOL -> obd?.ethanol?.let { of("%.0f%%".format(it)) }
    }
}

private const val MILES = 0.621371f
private const val POUNDS = 2.20462f
private const val PSI = 0.145038f
private const val LOW_PERCENT = 15

private fun String.capital() = replaceFirstChar { it.uppercase() }

/** The car tells at least one of these, so that there is a card to show. */
internal fun List<CarInfo>.anyGiven(car: CarData.State, obd: ObdReadings?): Boolean =
    CarUnits.here().let { units -> any { it.read(car, obd, warming = false, units, NO_WORDS) != null } }

private val NO_WORDS = Words { _, _ -> "" }

/** [anyGiven] as it is now, without drawing anything again until that changes. */
@Composable
internal fun carInfoGiven(infos: List<CarInfo>): Boolean = remember(infos) {
    combine(CarData.state, ObdApp.snapshot) { car, obd -> infos.anyGiven(car, obd.readings) }.distinctUntilChanged()
}.collectAsState(remember(infos) { infos.anyGiven(CarData.state.value, ObdApp.snapshot.value.readings) }).value

/** [infos] as they are now, those the car gives. Read at most twice a second: some sensors report far more often, and each time the whole picture is drawn. */
@Composable
internal fun carReadings(infos: List<CarInfo>): List<CarReading> {
    val context = LocalContext.current
    val warming = batteryWarmingUp()
    val read = remember(infos, warming, context) {
        val units = CarUnits.here()
        val words = Words { id, with -> context.getString(id, *with) };
        { car: CarData.State, obd: ObdReadings? -> infos.mapNotNull { it.read(car, obd, warming, units, words) } }
    }
    val now by remember(read) {
        combine(CarData.state, ObdApp.snapshot, ::Pair).conflate().transform { emit(it); delay(REFRESH_MS) }.map { (car, obd) -> read(car, obd.readings) }.distinctUntilChanged()
    }.collectAsState(remember(read) { read(CarData.state.value, ObdApp.snapshot.value.readings) })
    return now
}

private const val REFRESH_MS = 500L

// ---------------------------------------------------------------- the card

/**
 * The [infos] the car gives. How full the battery or the tank is stands large, with its range and energy
 * beside it; the others are under it, or beside it on a low card. [onChoose]: a tap opens the choice of them.
 */
@Composable
internal fun CarInfoCard(infos: List<CarInfo>, modifier: Modifier, onChoose: (() -> Unit)?) = Card(modifier, onClick = onChoose) {
    val all = carReadings(infos)
    if (all.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(cardPadding(16.dp)), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.dash_vehicle_none), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return@Card
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(top = titleRoom()).padding(cardPad(16.dp))) {
        val main = all.firstOrNull { it.main }
        val beside = if (main == null) emptyList() else all.filter { it.info == CarInfo.RANGE || it.info == CarInfo.ENERGY }.take(if (maxWidth >= 320.dp) 2 else 1)
        val rest = all - beside.toSet() - setOfNotNull(main)
        val low = maxHeight < 200.dp
        val split = main != null && rest.isNotEmpty() && maxWidth >= 600.dp && low
        if (split) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Column(Modifier.weight(0.44f).fillMaxHeight(), verticalArrangement = Arrangement.Center) { Main(main, beside) }
            Readings(rest, this@BoxWithConstraints.maxWidth * 0.56f - 28.dp - cornerRoom(), Modifier.weight(0.56f).fillMaxHeight().padding(end = cornerRoom()))
        } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (low) 8.dp else 16.dp, Alignment.CenterVertically)) {
            // A low card, one of several in the row: smaller, so that a whole line of the others is under it.
            if (main != null) Main(main, beside, Modifier.padding(end = cornerRoom()), low && rest.isNotEmpty())
            if (rest.isNotEmpty()) Readings(rest, this@BoxWithConstraints.maxWidth, low = low, modifier = if (main == null) Modifier.weight(1f).padding(end = cornerRoom()) else Modifier.weight(1f, fill = this@BoxWithConstraints.maxHeight < 420.dp))
        }
    }
}

/** How full it is, large, and what that is good for ([beside]). While the car hasn't said it yet, that. */
@Composable
private fun Main(main: CarReading, beside: List<CarReading>, modifier: Modifier = Modifier, small: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        val style = TextStyle(fontSize = if (small) 44.sp else 64.sp, fontWeight = FontWeight.Light, letterSpacing = (-1.5).sp)
        if (main.tone == Tone.AWAITED) Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(main.value, style = style, color = scheme.onSurfaceVariant, maxLines = 1)
            Label(main.label, Modifier.padding(start = 14.dp), lines = 2)
        } else FitText(main.value, style, Modifier.weight(1f), color = toneColor(main.tone) ?: scheme.onSurface, minSize = 30.sp)
        beside.forEach { reading ->
            Column(Modifier.padding(start = 22.dp, bottom = if (small) 4.dp else 9.dp), horizontalAlignment = Alignment.End) {
                Value(reading, if (small) 19 else 22)
                Label(reading.label)
            }
        }
    }
}

/** [readings] in as many columns as [width] has room for; there is more to scroll to where they are many. */
@Composable
private fun Readings(readings: List<CarReading>, width: Dp, modifier: Modifier, low: Boolean = false) {
    val columns = (width / if (low) 134.dp else 168.dp).toInt().coerceIn(1, 4).coerceAtMost(readings.size)
    val scroll = rememberScrollState()
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        Column(Modifier.fadesOut(scroll, row = false, if (low) 10.dp else 28.dp).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            readings.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { Cell(it, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun Cell(reading: CarReading, modifier: Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    ButtonIcon(iconOf(reading), null, tint = toneColor(reading.tone) ?: MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
        Value(reading, 21)
        Label(reading.label)
    }
}

/** The number large, its unit small after it. */
@Composable
private fun Value(reading: CarReading, sp: Int) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Text(buildAnnotatedString {
        append(reading.value)
        if (reading.unit != null) withStyle(SpanStyle(fontSize = (sp * 0.72f).sp, color = quiet)) { append("\u00A0" + reading.unit) }
    }, style = MaterialTheme.typography.titleMedium.copy(fontSize = sp.sp, lineHeight = (sp * 1.25f).sp), color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier, lines: Int = 1) =
    Text(text, modifier, style = MaterialTheme.typography.labelMedium.copy(fontSize = 15.sp, lineHeight = 19.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = lines, overflow = TextOverflow.Ellipsis)

internal fun iconOf(reading: CarReading): ImageVector = if (reading.tone == Tone.WARM && reading.info == CarInfo.BATTERY_TEMPERATURE) WarmCarBattery else reading.info.icon

/** The color of what stands out; null: it doesn't. */
@Composable
internal fun toneColor(tone: Tone): Color? = when (tone) {
    Tone.PLAIN, Tone.AWAITED -> null
    Tone.CHARGING -> batteryColors(BatteryLook.CHARGING, MaterialTheme.colorScheme.onSurface).edge
    Tone.LOW -> batteryColors(BatteryLook.LOW, MaterialTheme.colorScheme.onSurface).edge
    Tone.WARM -> warmColor()
}

// ---------------------------------------------------------------- the choice

/**
 * Chooses what the card shows and its order, in the car and on the phone. Each says what it stands at now, or that this
 * car hasn't sent it: only a connected one can tell. [adapter]: an OBD2 adapter is set up.
 */
@Composable
internal fun CarInfoEditor(chosen: List<CarInfo>, adapter: Boolean, rowHeight: Dp, onChange: (List<CarInfo>) -> Unit) {
    val connected = remember { CarData.state.map { it.connected }.distinctUntilChanged() }.collectAsState(CarData.state.value.connected).value
    val all = remember(adapter) { CarInfo.entries.filter { adapter || !it.adapter } }
    val now = carReadings(all).associateBy { it.info }
    // What this car gives comes first, as it was when this opened: rows that move under the finger get mistaken.
    val sorted = remember(all, connected) { all.sortedBy { it !in now } }
    OrderEditor(null, stringResource(R.string.car_info_hint), chosen, sorted, rowHeight, onChange) { info ->
        val scheme = MaterialTheme.colorScheme
        val reading = now[info]
        ButtonIcon(info.icon, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(stringResource(info.label), style = MaterialTheme.typography.bodyLarge)
            if (reading != null) Text(reading.full, style = MaterialTheme.typography.bodyMedium, color = scheme.primary)
            else if (connected || info.workedOut) Text(stringResource(if (info.workedOut) R.string.car_info_worked_out else R.string.car_info_not_sent), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

/** [infos] by name, for the line that opens their choice. */
@Composable
internal fun carInfoNames(infos: List<CarInfo>): String =
    if (infos.isEmpty()) stringResource(R.string.common_nothing_to_show) else infos.map { stringResource(it.label) }.joinToString(", ")
