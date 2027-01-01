package net.prototux.aare.ui.car

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import net.prototux.aare.R
import net.prototux.aare.car.CarChrome
import net.prototux.aare.car.MobileSignal
import net.prototux.aare.car.MobileSignals

/** The phone's network and battery, as its status bar would show them. */
data class PhoneStatusInfo(
    /** The mobile network and its bars; null until it is known. */
    val mobile: MobileSignal?,
    /** The phone's internet goes through Wi-Fi (not the car's own network, which has none). */
    val wifi: Boolean,
    val battery: Int,
    val charging: Boolean,
) {
    companion object {
        fun read(context: Context): PhoneStatusInfo {
            val bat = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
            val plugged = (bat?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
            return PhoneStatusInfo(
                mobile = MobileSignals.now(context),
                wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
                battery = if (level >= 0) level * 100 / scale else 0,
                charging = plugged,
            )
        }
    }
}

/**
 * The phone's network and battery status, for [PhoneStatusIcons]: the mobile network as it changes, the rest polled every
 * 15 s. The rail calls it once and hands the result to both its battery widget and [NetworkStatusIcons], so one rail
 * runs one poll.
 */
@Composable
internal fun rememberPhoneStatus(): PhoneStatusInfo? {
    val context = LocalContext.current
    var status by remember { mutableStateOf<PhoneStatusInfo?>(null) }
    val mobile by MobileSignals.state.collectAsState()
    DisposableEffect(Unit) {
        val watch = MobileSignals.watch(context)
        onDispose { watch.close() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            status = withContext(Dispatchers.Default) { runCatching { PhoneStatusInfo.read(context) }.getOrNull() }
            delay(15_000)
        }
    }
    return status?.copy(mobile = mobile)
}

/** The bars that aren't lit: fainter than what they report, but still to be seen in the sun (3:1). */
@Composable
internal fun statusOutline(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)

/** How large the status items are drawn: a bar along the bottom has the room to show them larger than a side rail or a strip. */
internal enum class StatusSize(val wifi: Dp, val signal: Dp, val network: Dp, val battery: Dp, val weather: Dp, val bell: Dp, val bellTouch: Dp) {
    SMALL(wifi = 16.dp, signal = 16.dp, network = 13.dp, battery = 16.dp, weather = 18.dp, bell = 22.dp, bellTouch = 40.dp),
    LARGE(wifi = 25.dp, signal = 19.dp, network = 15.dp, battery = 22.dp, weather = 26.dp, bell = 28.dp, bellTouch = 44.dp),
}

/** Signal bars, Wi-Fi and battery, for the rail under the clock: those [shown] asks for. */
@Composable
fun PhoneStatusIcons(shown: CarChrome = CarChrome.ALL) {
    if (!shown.phoneSignal && !shown.battery) return
    val s = rememberPhoneStatus() ?: return
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (shown.phoneSignal) NetworkStatusIcons(s)
        if (shown.battery) BatteryGauge(s.battery, s.charging)
    }
}

/** The mobile network's kind and bars, and Wi-Fi, only (no battery): the rail's network status, shown next to its battery widget. */
@Composable
internal fun NetworkStatusIcons(status: PhoneStatusInfo?, size: StatusSize = StatusSize.SMALL) {
    val s = status ?: return
    val fg = MaterialTheme.colorScheme.onSurface
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (s.wifi) Icon(Icons.Rounded.Wifi, stringResource(R.string.phone_status_wifi), tint = fg, modifier = Modifier.size(size.wifi))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            // Its room stays while there is no service, too; without a SIM there is nothing to name.
            if (s.mobile?.bars != null || s.mobile?.network != null) NetworkLabel(s.mobile.network?.label.orEmpty(), fg, size.network)
            SignalBars(s.mobile?.bars, fg, statusOutline(), size.signal)
        }
    }
}

/**
 * What the network is, beside its bars: E, 4G, 5G+. Always as wide as the widest, and against the bars, so nothing around it
 * moves as the phone goes from one to another on the way.
 */
@Composable
private fun NetworkLabel(label: String, fg: Color, height: Dp) {
    // As large as the bars beside it, not as the phone's font size.
    val letters = with(LocalDensity.current) { height.toSp() }
    val style = MaterialTheme.typography.labelLarge.copy(fontSize = letters, lineHeight = letters, fontWeight = FontWeight.Bold, letterSpacing = 0.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false))
    val measurer = rememberTextMeasurer(cacheSize = 2)
    val widest = remember(style, measurer) { measurer.measure(WIDEST_LABEL, style, maxLines = 1).size.width }
    val says = if (label.isEmpty()) "" else stringResource(R.string.phone_status_mobile, label)
    val width = with(LocalDensity.current) { widest.toDp() }
    Text(label, Modifier.width(width).clearAndSetSemantics { if (says.isNotEmpty()) contentDescription = says }, color = fg, style = style, maxLines = 1, softWrap = false, textAlign = TextAlign.End)
}

private const val WIDEST_LABEL = "4G+"

@Composable
private fun SignalBars(level: Int?, fg: Color, dim: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val bar = this.size.width / 5.5f
        for (i in 0 until 4) {
            val h = this.size.height * (i + 1) / 4
            drawRoundRect(
                color = if (level != null && i < level) fg else dim,
                topLeft = Offset(i * bar * 1.45f, this.size.height - h),
                size = Size(bar, h),
                cornerRadius = CornerRadius(bar / 3),
            )
        }
    }
}

/** What the battery's color says besides how full it is. */
internal enum class BatteryLook { PLAIN, LOW, CHARGING }

internal fun batteryLook(percent: Int, charging: Boolean): BatteryLook = when {
    charging -> BatteryLook.CHARGING
    percent <= 15 -> BatteryLook.LOW
    else -> BatteryLook.PLAIN
}

/** The battery's [fill], and the [edge] around it. */
internal class BatteryColors(val fill: Color, val edge: Color)

/**
 * The colors of a battery whose percent is written in [text] across both its full and its empty part: the fill keeps to the
 * other side of the middle from the text, so the number is one color, and read as a whole, however full it is.
 */
internal fun batteryColors(look: BatteryLook, text: Color): BatteryColors {
    val lightText = text.luminance() > 0.5f
    return when (look) {
        BatteryLook.CHARGING -> if (lightText) BatteryColors(Color(0xFF1E8E3E), Color(0xFF3DDC84)) else BatteryColors(Color(0xFF6BD992), Color(0xFF1F7A35))
        BatteryLook.LOW -> if (lightText) BatteryColors(Color(0xFFC5221F), Color(0xFFFF8A80)) else BatteryColors(Color(0xFFF28B82), Color(0xFFB3261E))
        BatteryLook.PLAIN -> BatteryColors(text.copy(alpha = if (lightText) 0.42f else 0.3f), text.copy(alpha = 0.6f))
    }
}

/**
 * The phone's battery, as full as it is and with its percent inside ([number]; not where that stands beside it already).
 * Green while it charges, all of it, so an almost empty one shows it too; red when it is low.
 */
@Composable
internal fun BatteryGauge(percent: Int, charging: Boolean, height: Dp = StatusSize.SMALL.battery, number: Boolean = true) {
    val level = percent.coerceIn(0, 100)
    val fg = MaterialTheme.colorScheme.onSurface
    val colors = batteryColors(batteryLook(level, charging), fg)
    val says = if (charging) "$level%, " + stringResource(R.string.phone_status_charging) else "$level%"
    // As large as the battery, not as the phone's font size: it has to stay inside.
    val digits = with(LocalDensity.current) { (height * 0.72f).toSp() }
    val style = MaterialTheme.typography.labelLarge.copy(fontSize = digits, lineHeight = digits, fontWeight = FontWeight.Bold, letterSpacing = 0.sp,
        shadow = null, platformStyle = PlatformTextStyle(includeFontPadding = false))
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val text = if (number) remember(level, style, measurer) { measurer.measure("$level", style, maxLines = 1) } else null
    Canvas(Modifier.size(width = height * 2, height = height).semantics { contentDescription = says }) {
        val tip = size.width * 0.06f
        val gap = size.width * 0.02f
        val body = Size(size.width - tip - gap, size.height)
        val round = CornerRadius(size.height * 0.3f)
        val stroke = 1.5.dp.toPx()
        val shape = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, body), round)) }
        drawPath(shape, colors.edge.copy(alpha = 0.16f))
        clipPath(shape) { drawRect(colors.fill, size = Size(body.width * level / 100f, body.height)) }
        drawRoundRect(colors.edge, topLeft = Offset(stroke / 2, stroke / 2), size = Size(body.width - stroke, body.height - stroke),
            cornerRadius = CornerRadius(round.x - stroke / 2), style = Stroke(stroke))
        drawRoundRect(colors.edge, topLeft = Offset(body.width + gap, size.height * 0.32f), size = Size(tip, size.height * 0.36f), cornerRadius = CornerRadius(tip / 2))
        if (text != null) drawText(text, fg, Offset((body.width - text.size.width) / 2, (body.height - text.size.height) / 2))
    }
}
