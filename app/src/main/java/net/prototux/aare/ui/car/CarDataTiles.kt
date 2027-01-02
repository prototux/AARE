package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import net.prototux.aare.ui.theme.GaugeLook
import net.prototux.aare.ui.theme.LocalCarSkin
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import net.prototux.aare.R
import net.prototux.aare.car.CarData
import net.prototux.aare.obd.ObdReadings

/** The car's values that make sense at a glance, the most useful first. The adapter's ([ObdReadings]) fill in for the car's. */
internal data class GlanceValues(
    val speedKmh: Float? = null,
    val gear: String? = null,
    val fuelPercent: Int? = null,
    val rangeKm: Float? = null,
    val fuelLow: Boolean = false,
    val batteryPercent: Float? = null,
    val outsideC: Float? = null,
    val climateC: Float? = null,
    val tyresKpa: List<Float> = emptyList(),
    val rpm: Float? = null,
    val coolantC: Float? = null,
    val odometerKm: Float? = null,
)

internal fun glanceValues(car: CarData.State, obd: ObdReadings?): GlanceValues = GlanceValues(
    speedKmh = car.speed?.value?.metersPerSecond?.let { it * 3.6f } ?: obd?.speed,
    gear = car.gearName,
    fuelPercent = car.fuel?.value?.levelPercent ?: obd?.fuel?.toInt(),
    rangeKm = car.fuel?.value?.rangeKm?.toFloat(),
    fuelLow = car.fuel?.value?.low == true,
    batteryPercent = car.energyModel?.value?.batteryPercent?.toFloat(),
    outsideC = car.environment?.value?.temperatureC ?: obd?.outside,
    climateC = car.hvac?.value?.let { it.targetC ?: it.currentC },
    tyresKpa = car.tirePressuresKpa?.value.orEmpty(),
    rpm = car.rpm?.value ?: obd?.rpm,
    coolantC = obd?.coolant,
    odometerKm = car.odometer?.value?.km,
)

internal enum class GlanceTile { SPEED, FUEL, BATTERY, OUTSIDE, TYRES, RPM, COOLANT, ODOMETER }

/** Up to four tiles: the first ones the car has a value for. */
internal fun glanceTiles(v: GlanceValues): List<GlanceTile> = GlanceTile.entries.filter {
    when (it) {
        GlanceTile.SPEED -> v.speedKmh != null
        GlanceTile.FUEL -> v.fuelPercent != null || v.rangeKm != null
        GlanceTile.BATTERY -> v.batteryPercent != null
        GlanceTile.OUTSIDE -> v.outsideC != null
        GlanceTile.TYRES -> v.tyresKpa.isNotEmpty()
        GlanceTile.RPM -> v.rpm != null
        GlanceTile.COOLANT -> v.coolantC != null
        GlanceTile.ODOMETER -> v.odometerKm != null
    }
}.take(4)

/** Car data while driving: four large values in place of the long list, which comes back when parked. */
@Composable
internal fun CarDataGlance(v: GlanceValues, modifier: Modifier) {
    val tiles = glanceTiles(v)
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (tiles.isEmpty()) Text(stringResource(R.string.dash_vehicle_none), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (line in tiles.chunked(2)) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            for (tile in line) Tile(tile, v, Modifier.weight(1f).fillMaxHeight())
        }
        SettingsNote(Icons.Rounded.Lock, stringResource(R.string.car_data_full_list_parked))
    }
}

@Composable
private fun Tile(tile: GlanceTile, v: GlanceValues, modifier: Modifier) {
    val miles = usesMiles()
    fun n(x: Float) = "%.0f".format(x)
    val km = stringResource(if (miles) R.string.unit_mi else R.string.unit_km)
    val degrees = stringResource(if (miles) R.string.unit_fahrenheit else R.string.unit_celsius)
    fun dist(x: Float) = n(if (miles) x * 0.621371f else x)
    fun temp(x: Float) = n(if (miles) x * 9 / 5 + 32 else x)
    fun pressure(x: Float) = n(if (miles) x * 0.145038f else x)
    val range = v.rangeKm?.let { "${dist(it)} $km" }
    val low = if (v.fuelLow) stringResource(R.string.car_data_low) else null
    when (tile) {
        GlanceTile.SPEED -> {
            val speed = v.speedKmh!! * if (miles) 0.621371f else 1f
            Tile(R.string.car_data_speed, n(speed), stringResource(if (miles) R.string.dash_speed_mph else R.string.dash_speed_kmh), v.gear, modifier,
                gauge = speed to speedScale(miles, speed))
        }
        GlanceTile.FUEL ->
            if (v.fuelPercent != null) Tile(R.string.car_data_fuel, "${v.fuelPercent}", "%", listOfNotNull(range, low).joinToString(" · "), modifier, warn = v.fuelLow,
                gauge = v.fuelPercent.toFloat() to fuelScale())
            else Tile(R.string.car_data_fuel, dist(v.rangeKm!!), km, low, modifier, warn = v.fuelLow)
        GlanceTile.BATTERY -> Tile(R.string.dash_vehicle_battery, n(v.batteryPercent!!), "%", null, modifier, gauge = v.batteryPercent to fuelScale())
        GlanceTile.OUTSIDE -> Tile(R.string.car_data_environment, temp(v.outsideC!!), degrees,
            v.climateC?.let { "${stringResource(R.string.car_data_climate)} ${temp(it)} $degrees" }, modifier)
        // The lowest one large, all of them under it.
        GlanceTile.TYRES -> Tile(R.string.car_data_tyres, pressure(v.tyresKpa.min()), stringResource(if (miles) R.string.unit_psi else R.string.unit_kpa),
            v.tyresKpa.joinToString(" · ", transform = ::pressure), modifier)
        // The car says no red line: the scale has none.
        GlanceTile.RPM -> Tile(R.string.car_data_rpm, n(v.rpm!!), stringResource(R.string.unit_rpm), null, modifier, gauge = v.rpm to revScale(8000f, null))
        GlanceTile.COOLANT -> {
            val shown = if (miles) v.coolantC!! * 9 / 5 + 32 else v.coolantC!!
            Tile(R.string.obd_coolant, temp(v.coolantC), degrees, null, modifier, gauge = shown to coolantScale(miles))
        }
        GlanceTile.ODOMETER -> Tile(R.string.car_data_odometer, dist(v.odometerKm!!), km, null, modifier)
    }
}

@Composable
private fun Tile(
    label: Int, value: String, unit: String, note: String?, modifier: Modifier, warn: Boolean = false,
    /** What the theme's gauge shows, for values that have a scale. */
    gauge: Pair<Float, GaugeScale>? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val skin = LocalCarSkin.current
    val shape = MaterialTheme.shapes.large
    val fill = cardFill(null)
    Column(modifier.clip(shape).background(fill).cardTexture(fill).cardEdge(shape).padding(horizontal = 26.dp, vertical = 16.dp)) {
        Text(skinCase(stringResource(label)), style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
            if (gauge != null && skin.gauge != GaugeLook.PLAIN) {
                SkinGauge(GaugeValue(gauge.first, gauge.second, value, unit), null, Modifier.fillMaxSize())
                return@Box
            }
            if (inSegments(skin.numbers, value)) {
                SegmentText("$value\u00A0$unit", MaterialTheme.typography.displayLarge, unitColor = scheme.onSurfaceVariant, minSize = 24.sp, maxSize = 72.sp)
                return@Box
            }
            // One text, so the number and its unit shrink together on a small screen.
            Text(
                buildAnnotatedString {
                    append(value)
                    withStyle(SpanStyle(fontSize = 0.4.em, color = scheme.onSurfaceVariant)) { append("\u00A0" + unit) }
                },
                style = MaterialTheme.typography.displayLarge.copy(lineHeight = TextUnit.Unspecified, fontWeight = FontWeight.Medium),
                maxLines = 1, softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = 72.sp, stepSize = 2.sp),
            )
        }
        if (!note.isNullOrEmpty()) Text(note, style = MaterialTheme.typography.bodyLarge, color = if (warn) scheme.error else scheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
