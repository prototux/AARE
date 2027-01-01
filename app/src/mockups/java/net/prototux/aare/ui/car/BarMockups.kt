package net.prototux.aare.ui.car

import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import net.prototux.aare.Settings
import net.prototux.aare.car.BatteryWarmUp
import net.prototux.aare.car.CarData
import net.prototux.aare.car.MobileNetwork
import net.prototux.aare.car.MobileSignal
import net.prototux.aare.car.MobileSignals
import net.prototux.aare.media.SongRating
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.CarThemes
import org.junit.Rule
import org.junit.Test

/** The bar along the bottom on the F-150 Lightning: its apps and what the phone reports, with a battery that charges or not. */
class BarMockups {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1042, screenHeight = 1080, density = Density.create(185), orientation = ScreenOrientation.PORTRAIT, softButtons = false),
        maxPercentDifference = 0.1,
    )

    @Test fun charging() = shot(64, charging = true)
    @Test fun battery() = shot(64)
    @Test fun low() = shot(9)
    @Test fun recents() = shot(100, charging = true, recent = true)
    @Test fun edge() = shot(100, charging = true, recent = true, network = MobileNetwork.EDGE)
    @Test fun ltePlus() = shot(100, charging = true, recent = true, network = MobileNetwork.LTE_PLUS)
    @Test fun noNetwork() = shot(100, charging = true, recent = true, network = null)
    /** The microphone while it listens: a white disc, as the app that is open has, or red where it is what stops it. */
    @Test fun unseen() = shot(64) { unseen = 3 }
    @Test fun unseenMany() = shot(64) { unseen = 12 }
    @Test fun unseenOnTheLeft() = shot(64) { unseen = 12; driverOnRight = true }
    @Test fun unseenSide() = wide { railBottom = false; unseen = 12 }
    @Test fun unseenClassic() = wide { layout = CarLayout.CLASSIC; unseen = 12 }
    @Test fun listening() = shot(64) { listening = true; assistantStopStyle = Settings.ASSISTANT_STOP_RED_STOP }
    @Test fun listeningStops() = shot(64) { listening = true; assistantStopStyle = Settings.ASSISTANT_STOP_VOICE_BUTTON }
    @Test fun compact() = shot(64, charging = true) { compactRail = true }
    @Test fun taskbar() = shot(64, charging = true, theme = "aare") { layout = CarLayout.TASKBAR }
    @Test fun day() = shot(64, charging = true, theme = "aare", night = false) { layout = CarLayout.TASKBAR }
    @Test fun wide() = wide { railBottom = true }
    @Test fun side() = wide { railBottom = false }
    @Test fun dock() = wide { layout = CarLayout.DOCK }
    @Test fun dockFlow() = shot(64) { layout = CarLayout.DOCK }
    @Test fun dockFlowListening() = shot(64) { layout = CarLayout.DOCK; listening = true; assistantStopStyle = Settings.ASSISTANT_STOP_RED_STOP }

    @Test fun carBattery() = electric(8f)
    @Test fun carBatteryWarming() = electric(8f, warming = true)
    /** A car that doesn't give the temperature: the clock is in its place. */
    @Test fun carBatteryUnknown() = electric(null)
    @Test fun carBatteryUnknownWarming() = electric(null, warming = true)
    @Test fun carBatteryAuto() = electric(8f, warming = true, theme = "android_auto")
    @Test fun carBatteryDay() = electric(8f, warming = true, theme = "aare", night = false) { layout = CarLayout.TASKBAR }
    @Test fun carBatterySide() = electric(8f, warming = true, wide = true, theme = "aare") { layout = CarLayout.TASKBAR; railBottom = false }
    @Test fun carBatteryDock() = electric(8f, warming = true, wide = true, theme = "aare") { layout = CarLayout.DOCK }
    @Test fun carBatteryClassic() = electric(null, warming = true, wide = true, theme = "aare") { layout = CarLayout.CLASSIC }

    /** An electric car, its battery's temperature chosen instead of the clock. */
    private fun electric(celsius: Float?, warming: Boolean = false, wide: Boolean = false, theme: String = "color_flow", night: Boolean = true, change: CarUiState.() -> Unit = {}) {
        val car = CarData.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(CarData) as MutableStateFlow<CarData.State>
        car.value = CarData.State(connected = true, energyModel = CarData.Timed(CarData.EnergyModel(59_000, 92_400, null, -5f, celsius), 0))
        val scope = CoroutineScope(Job())
        BatteryWarmUp.current.value = BatteryWarmUp(scope, { }, log = { }).also { it.set(warming) }
        if (wide) paparazzi.unsafeUpdateConfig(screen(1280, 720, 160))
        try { shot(64, theme = theme, night = night) { railWidgets = listOf(RailWidget.BATTERY, RailWidget.CAR_BATTERY, RailWidget.WEATHER); change() } }
        finally { scope.cancel(); BatteryWarmUp.current.value = null; car.value = CarData.State() }
    }

    /** The choice of what the bar shows. */
    @Test fun choice() = paparazzi.snapshot {
        CarTheme(night = true, theme = CarThemes.byId("aare")) {
            Surface(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(24.dp)) { RailWidgetsEditor(listOf(RailWidget.BATTERY, RailWidget.CAR_BATTERY, RailWidget.WEATHER), 56.dp) { } }
            }
        }
    }

    private fun wide(change: CarUiState.() -> Unit) {
        paparazzi.unsafeUpdateConfig(screen(1280, 720, 160))
        shot(64, charging = true, theme = "aare") { layout = CarLayout.TASKBAR; change() }
    }

    private fun screen(width: Int, height: Int, dpi: Int) =
        DeviceConfig.PIXEL_5.copy(screenWidth = width, screenHeight = height, density = Density.create(dpi), orientation = ScreenOrientation.LANDSCAPE, softButtons = false)

    /** Every kind of network, large and small, on dark and on light. */
    @Test fun networks() = paparazzi.snapshot {
        Column {
            for (night in listOf(true, false)) CarTheme(night = night, theme = CarThemes.byId("aare")) {
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(24.dp), Arrangement.spacedBy(16.dp)) {
                    for (size in StatusSize.entries) for (wifi in listOf(false, true)) Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        for (network in MobileNetwork.entries + null) NetworkStatusIcons(PhoneStatusInfo(MobileSignal(if (network == null) 0 else 3, network), wifi, 64, false), size)
                    }
                }
            }
        }
    }

    /** The bell with no news, with some and with many, large and small, as a button and in the status area. */
    @Test fun bells() = paparazzi.snapshot {
        Column {
            for (night in listOf(true, false)) CarTheme(night = night, theme = CarThemes.byId("aare")) {
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(24.dp), Arrangement.spacedBy(16.dp)) {
                    for (size in StatusSize.entries) Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                        for (onClick in listOf<(() -> Unit)?>(null, { })) for (count in listOf(0, 1, 4, 9, 12)) NotificationBell(CarUiState().apply { unseen = count }, size, onClick)
                    }
                }
            }
        }
    }

    /** Every look of the battery, large and small, on dark and on light. */
    @Test fun batteries() = paparazzi.snapshot {
        Column {
            for (night in listOf(true, false)) CarTheme(night = night, theme = CarThemes.byId("aare")) {
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(24.dp), Arrangement.spacedBy(16.dp)) {
                    for (height in listOf(44.dp, StatusSize.LARGE.battery, StatusSize.SMALL.battery)) for (charging in listOf(false, true))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            for (percent in listOf(0, 5, 15, 38, 50, 64, 87, 100)) BatteryGauge(percent, charging, height)
                        }
                }
            }
        }
    }

    private fun shot(battery: Int, charging: Boolean = false, theme: String = "color_flow", night: Boolean = true, recent: Boolean = false,
        network: MobileNetwork? = MobileNetwork.LTE, change: CarUiState.() -> Unit = {}) {
        (MobileSignals.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(MobileSignals) as MutableStateFlow<MobileSignal?>).value = MobileSignal(3, network)
        val state = MinimizeMockups.state().apply {
            this.night = night
            this.theme = CarThemes.byId(theme)
            layout = CarLayout.FLOATING_ROW
            minimizedCards = setOf("calendar", "weather")
            minimizeButton = MinimizeButton.HANDLE
            nowPlaying = nowPlaying?.let { NowPlaying(it.appId, it.title, it.subtitle, it.art, true, it.positionMs, it.durationMs, 0, SongRating.LIKED) }
            if (recent) for (app in apps.take(2)) CarAppEntry(app.id + "-2", app.packageName + ".two", app.label, app.icon, app.kind).let { apps += it; recentAppIds += it.id }
            change()
        }
        // A few frames: the phone's status is read beside the first one. The last has it.
        paparazzi.gif(ComposeView(paparazzi.context).apply {
            setContent {
                CompositionLocalProvider(LocalContext provides Charged(LocalContext.current, battery, charging)) {
                    // Nothing in focus, as on a car's touchscreen.
                    val focus = LocalFocusManager.current
                    LaunchedEffect(Unit) { delay(300); focus.clearFocus(force = true) }
                    CarTheme(night = night, theme = state.theme) {
                        CarShell(state, MinimizeMockups.Companion.Still, appContent = { _, m -> Town(night, m) }, navMap = { _, m -> Town(night, m) })
                    }
                }
            }
        }, end = 1_000, fps = 5)
    }

    internal class Charged(base: Context, private val percent: Int, private val charging: Boolean) : ContextWrapper(base) {
        override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter?): Intent =
            Intent().putExtra(BatteryManager.EXTRA_LEVEL, percent).putExtra(BatteryManager.EXTRA_SCALE, 100).putExtra(BatteryManager.EXTRA_PLUGGED, if (charging) 1 else 0)
    }
}
