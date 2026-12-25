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
import kotlinx.coroutines.delay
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
    @Test fun compact() = shot(64, charging = true) { compactRail = true }
    @Test fun taskbar() = shot(64, charging = true, theme = "aare") { layout = CarLayout.TASKBAR }
    @Test fun day() = shot(64, charging = true, theme = "aare", night = false) { layout = CarLayout.TASKBAR }
    @Test fun wide() = wide { railBottom = true }
    @Test fun side() = wide { railBottom = false }
    @Test fun dock() = wide { layout = CarLayout.DOCK }

    private fun wide(change: CarUiState.() -> Unit) {
        paparazzi.unsafeUpdateConfig(screen(1280, 720, 160))
        shot(64, charging = true, theme = "aare") { layout = CarLayout.TASKBAR; change() }
    }

    private fun screen(width: Int, height: Int, dpi: Int) =
        DeviceConfig.PIXEL_5.copy(screenWidth = width, screenHeight = height, density = Density.create(dpi), orientation = ScreenOrientation.LANDSCAPE, softButtons = false)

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

    private fun shot(battery: Int, charging: Boolean = false, theme: String = "color_flow", night: Boolean = true, recent: Boolean = false, change: CarUiState.() -> Unit = {}) {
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
