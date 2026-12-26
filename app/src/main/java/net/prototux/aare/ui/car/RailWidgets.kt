package net.prototux.aare.ui.car

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import net.prototux.aare.R
import net.prototux.aare.car.CarData
import net.prototux.aare.car.Weather
import net.prototux.aare.car.usesFahrenheit
import kotlin.math.roundToInt
import net.prototux.aare.ui.theme.ButtonIcon

/** A status item the rail or taskbar can show, chosen and ordered on the phone. */
enum class RailWidget(
    /** Stored in the settings: never change it once released. */
    val id: String,
) {
    CLOCK("clock"),
    TEMPERATURE("temperature"),
    BATTERY("battery"),
    WEATHER("weather"),
    CAR_BATTERY("car_battery");

    companion object {
        /** The widgets of a saved list of ids, in order: unknown ids dropped, each widget once. */
        fun parse(ids: List<String>): List<RailWidget> = ids.mapNotNull { id -> entries.firstOrNull { it.id == id } }.distinct()

        /** Before the rail was configurable: the clock, the phone's battery and the weather (Settings.railWidgets' own default). */
        val DEFAULT = listOf(CLOCK, BATTERY, WEATHER)
    }
}

/** This order with [item] shown (added at the end) or hidden. */
internal fun <T> List<T>.with(item: T, shown: Boolean): List<T> = when {
    shown -> if (item in this) this else this + item
    else -> this - item
}

/**
 * The widgets actually drawn. Without a car temperature sensor the temperature widget falls back
 * to the fetched weather, so when the weather widget is chosen too it would show the same chip
 * twice: then the temperature widget gives way.
 */
internal fun List<RailWidget>.forDisplay(carHasTemperature: Boolean): List<RailWidget> =
    if (!carHasTemperature && RailWidget.WEATHER in this) this - RailWidget.TEMPERATURE else this

/**
 * This with the car battery's place filled: an electric car may not give its battery's temperature
 * ([given]), and then the clock is there, once. A battery that is being warmed up ([warming]) always shows.
 */
internal fun List<RailWidget>.withCarBattery(given: Boolean, warming: Boolean): List<RailWidget> {
    val shown = when {
        given || RailWidget.CAR_BATTERY !in this -> this
        RailWidget.CLOCK in this -> this - RailWidget.CAR_BATTERY
        else -> map { if (it == RailWidget.CAR_BATTERY) RailWidget.CLOCK else it }
    }
    return if (warming && RailWidget.CAR_BATTERY !in shown) listOf(RailWidget.CAR_BATTERY) + shown else shown
}

/**
 * A temperature the car gives, for the rail, in the unit the dashboard's weather uses: the car
 * reports Celsius (AAP's sensors carry no display unit), so it follows the phone's
 * locale like the fetched weather does ([usesFahrenheit]), and matches its "°" / "°F" style.
 */
internal fun temperatureLabel(celsius: Float, fahrenheit: Boolean): String =
    if (fahrenheit) "${(celsius * 9 / 5 + 32).roundToInt()}°F" else "${celsius.roundToInt()}°"

/**
 * The rail's chosen status widgets, laid out for the layout they're in: stacked vertically on a
 * side rail, in a row on a bottom bar (horizontal), each [spacing] apart. [phone] is the rail's
 * one polled phone status (rememberPhoneStatus), shared with its network icons.
 */
@Composable
internal fun RailWidgets(widgets: List<RailWidget>, weather: Weather?, phone: PhoneStatusInfo?, horizontal: Boolean, spacing: Dp, size: StatusSize = StatusSize.SMALL) {
    // Only the temperature: the car's other sensors report many times a second.
    val carTemperature by remember { CarData.state.map { it.environment?.value?.temperatureC }.distinctUntilChanged() }
        .collectAsState(CarData.state.value.environment?.value?.temperatureC)
    val content: @Composable () -> Unit = {
        widgets.forDisplay(carHasTemperature = carTemperature != null).forEach { widget ->
            when (widget) {
                RailWidget.CLOCK -> Clock()
                RailWidget.TEMPERATURE -> OutsideTemperatureWidget(carTemperature, weather, size)
                RailWidget.BATTERY -> phone?.let { BatteryGauge(it.battery, it.charging, size.battery) }
                RailWidget.WEATHER -> WeatherChip(weather, size)
                RailWidget.CAR_BATTERY -> CarBatteryChip(carBatteryTemperature(), batteryWarmingUp(), size)
            }
        }
    }
    if (horizontal) Row(horizontalArrangement = Arrangement.spacedBy(spacing), verticalAlignment = Alignment.CenterVertically) { content() }
    else Column(verticalArrangement = Arrangement.spacedBy(spacing), horizontalAlignment = Alignment.CenterHorizontally) { content() }
}

/**
 * The temperature outside, from the car's own sensor when it reports one; else the weather the
 * dashboard already fetches (same source as the weather widget, with its icon too).
 */
@Composable
internal fun OutsideTemperatureWidget(carTemperature: Float?, weather: Weather?, size: StatusSize = StatusSize.SMALL) {
    if (carTemperature != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Thermostat, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(size.weather))
            Text(temperatureLabel(carTemperature, usesFahrenheit()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    } else {
        WeatherChip(weather, size)
    }
}

/** The rail's status widgets, for the car's and the phone's settings. */
@Composable
internal fun RailWidgetsEditor(order: List<RailWidget>, rowHeight: Dp, onChange: (List<RailWidget>) -> Unit) =
    OrderEditor(stringResource(R.string.rail_widgets_title), stringResource(R.string.rail_widgets_hint), order, RailWidget.entries, rowHeight, onChange) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(it.label), style = MaterialTheme.typography.bodyLarge)
            if (it == RailWidget.CAR_BATTERY) Text(stringResource(R.string.rail_widget_car_battery_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

/**
 * [all] there is, each shown or hidden, and the shown ones, which come first, moved up or down in their
 * [order]. Mirrors DashboardCardsEditor, for the dashboard's own cards.
 */
@Composable
internal fun <T> OrderEditor(title: String?, hint: String, order: List<T>, all: List<T>, rowHeight: Dp, onChange: (List<T>) -> Unit, name: @Composable RowScope.(T) -> Unit) {
    Column {
        if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        (order + all.filter { it !in order }).forEach { item ->
            val i = order.indexOf(item)
            val shown = i >= 0
            Row(Modifier.fillMaxWidth().heightIn(min = rowHeight), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = rowHeight).carClickable(RectangleShape) { onChange(order.with(item, !shown)) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = shown, onCheckedChange = null)
                    Spacer(Modifier.width(12.dp))
                    name(item)
                }
                if (shown) {
                    IconButton(onClick = { onChange(order.movedBy(i, -1)) }, enabled = i > 0, modifier = Modifier.size(rowHeight)) {
                        ButtonIcon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.common_up), tint = LocalContentColor.current)
                    }
                    IconButton(onClick = { onChange(order.movedBy(i, 1)) }, enabled = i < order.lastIndex, modifier = Modifier.size(rowHeight)) {
                        ButtonIcon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.common_down), tint = LocalContentColor.current)
                    }
                }
            }
        }
    }
}

private val RailWidget.label: Int
    get() = when (this) {
        RailWidget.CLOCK -> R.string.rail_widget_clock
        RailWidget.TEMPERATURE -> R.string.rail_widget_temperature
        RailWidget.BATTERY -> R.string.rail_widget_battery
        RailWidget.WEATHER -> R.string.rail_widget_weather
        RailWidget.CAR_BATTERY -> R.string.rail_widget_car_battery
    }
