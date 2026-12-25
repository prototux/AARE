package net.prototux.aare.ui.car

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import net.prototux.aare.R
import net.prototux.aare.car.BatteryWarmUp
import net.prototux.aare.car.CarData
import net.prototux.aare.car.usesFahrenheit

/** The temperature of an electric car's battery, in the phone's unit; null as long as the car gives none. */
@Composable
internal fun carBatteryTemperature(): String? {
    // Only what is shown of it: the car's sensors report many times a second.
    fun CarData.State.shown() = energyModel?.value?.batteryTemperatureC?.let { temperatureLabel(it, usesFahrenheit()) }
    return remember { CarData.state.map { it.shown() }.distinctUntilChanged() }.collectAsState(CarData.state.value.shown()).value
}

/** The user has the battery warmed for fast charging now ([BatteryWarmUp]). */
@Composable
internal fun batteryWarmingUp(): Boolean = BatteryWarmUp.current.collectAsState().value?.on?.collectAsState()?.value == true

/**
 * The car battery's temperature for the rail. While the battery is warmed up it is a warm badge, also
 * without a temperature: the warming takes energy and goes on for a while, so it has to be seen that it is
 * on. It glows a few times as it starts and then stands still, so that it costs the picture nothing.
 */
@Composable
internal fun CarBatteryChip(temperature: String?, warmingUp: Boolean, size: StatusSize) {
    val glow = remember { Animatable(0f) }
    LaunchedEffect(warmingUp) {
        if (warmingUp) repeat(3) { glow.animateTo(1f, tween(450)); glow.animateTo(0f, tween(650)) } else glow.snapTo(0f)
    }
    val shape = MaterialTheme.shapes.small
    val ink = if (warmingUp) WARM_INK else MaterialTheme.colorScheme.onSurface
    val badge = if (!warmingUp) Modifier else Modifier.drawBehind {
        val out = 6.dp.toPx() * glow.value
        val round = CornerRadius(shape.topStart.toPx(this.size, this) + out)
        if (out > 0f) drawRoundRect(WARM.copy(alpha = 0.4f), Offset(-out, -out), Size(this.size.width + 2 * out, this.size.height + 2 * out), round)
    }.background(WARM, shape).padding(horizontal = 8.dp, vertical = 3.dp)
    Row(badge, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (warmingUp) WarmCarBattery else CarBattery, stringResource(if (warmingUp) R.string.battery_warm_up_step else R.string.rail_widget_car_battery),
            Modifier.size(size.weather), ink)
        if (temperature != null) Text(temperature, style = MaterialTheme.typography.labelLarge.let { if (warmingUp) it.copy(shadow = null) else it }, color = ink, maxLines = 1)
    }
}

/** [CarBatteryChip] while the battery is warmed up, and else nothing: for the layouts whose status items aren't the user's choice. */
@Composable
internal fun WarmUpSign(modifier: Modifier = Modifier) {
    if (batteryWarmingUp()) Box(modifier) { CarBatteryChip(carBatteryTemperature(), warmingUp = true, StatusSize.SMALL) }
}

/** Amber with dark on it: read by day and by night, and neither the green of charging nor the red of a low battery. */
private val WARM = Color(0xFFFFB74D)
private val WARM_INK = Color(0xFF2B1700)

/** The same as a line or an icon on the theme's own ground, darker where that is light. */
@Composable
internal fun warmColor(): Color = if (MaterialTheme.colorScheme.onSurface.luminance() > 0.5f) WARM else Color(0xFF9A5B00)

/** A car's battery: a box with two poles, not to be taken for the phone's. */
internal val CarBattery: ImageVector by lazy {
    drawn("CarBattery", "M5 8H19A2 2 0 0 1 21 10V17A2 2 0 0 1 19 19H5A2 2 0 0 1 3 17V10A2 2 0 0 1 5 8ZM6 8V5H9V8M15 8V5H18V8M6.5 13.5H9.5M14.5 13.5H17.5M16 12V15")
}

/** The same with warmth rising from it. */
internal val WarmCarBattery: ImageVector by lazy {
    drawn("WarmCarBattery", "M5 12H19A2 2 0 0 1 21 14V19A2 2 0 0 1 19 21H5A2 2 0 0 1 3 19V14A2 2 0 0 1 5 12ZM6.5 16.5H9.5M14.5 16.5H17.5M16 15V18" +
        "M7 8.5C5.4 6.6 8.6 4.9 7 3M12 8.5C10.4 6.6 13.6 4.9 12 3M17 8.5C15.4 6.6 18.6 4.9 17 3")
}

private fun drawn(name: String, lines: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes(lines), stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
