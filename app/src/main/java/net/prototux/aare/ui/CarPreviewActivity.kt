package net.prototux.aare.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowManager
import android.util.DisplayMetrics
import kotlin.math.roundToInt
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.layoutDensityDpi
import net.prototux.aare.ui.theme.PhoneTheme
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import net.prototux.aare.Settings
import net.prototux.aare.audio.MicRouter
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.media.MediaHub
import net.prototux.aare.ui.car.CarScreen

/**
 * The car screen on the phone itself, without a car: to try apps, check the layout, or use
 * the phone as a car display. Hosted apps get the phone's microphone.
 *
 * As a car it knows (a pick, with the phone's own screen as the other choice): laid out at that car's screen size in dp,
 * with that car's layouts, then drawn smaller to fit the phone, so cards and text wrap as they do
 * in the car. Fits any window, so it works in a pop-up or split-screen window too.
 */
class CarPreviewActivity : ComponentActivity() {
    private lateinit var runtime: CarRuntime
    private val mic = MicRouter({ null }, {})

    /** The car screen is running (after the pick, when there is one to make). */
    private var started by mutableStateOf(false)
    /** The car it previews as; null: the phone's own screen. */
    private var car by mutableStateOf<HeadUnitKey?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val settings = Settings(this)
        runtime = CarRuntime(this, lifecycleScope, settings, MediaHub(this, lifecycleScope), primary = false)
        runtime.ui.preview = true
        runtime.microphone = { sink, stopped -> mic.open(sink, stopped) }
        val cars = DashLayoutStore.fromJson(settings.dashboard.dashboardLayouts).knownHeadUnits()
        val asked = cars.firstOrNull { it.displayKey() == intent.getStringExtra(EXTRA_CAR) }
        // No car known: the phone's own size, as before. Else ask first (one car too: using the phone
        // as a screen of its own is the other choice), so nothing (a hosted map) starts at a size it
        // then has to leave.
        if (cars.isEmpty() || asked != null) begin(asked)
        setContent {
            Box(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding(), contentAlignment = Alignment.Center) {
                val target = car
                if (!started) Unit
                else if (target == null) runtime.Root(Modifier.fillMaxSize())
                else {
                    // A layout with a density of its own shows more (or less) of the car's screen, as in the car.
                    val carDpi = runtime.ui.dashLayouts.forHeadUnit(target).carDensityDpi.takeIf { it > 0 } ?: DisplayMetrics.DENSITY_DEFAULT
                    val drawDpi = runtime.ui.layoutDensityDpi ?: carDpi
                    CarSized(target.widthDp * carDpi / drawDpi, target.heightDp * carDpi / drawDpi) { Box(it) { runtime.Root() } }
                }
            }
            if (!started) {
                PhoneTheme(dark = isSystemInDarkTheme()) {
                    PreviewAsDialog(cars, onPick = ::begin, onPhone = { begin(null) }, onDismiss = ::finish)
                }
            }
        }
        // Through the dispatcher: with predictive back (targetSdk 36+ on Android 16) onBackPressed
        // is no longer called. Back walks the car screen back to the dashboard, then leaves.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!started || runtime.backAtHome) finish() else runtime.back()
            }
        })
    }

    /** Starts the car screen as [car] (its name and size, so its layouts apply), or as the phone. */
    private fun begin(car: HeadUnitKey?) {
        if (started) return
        this.car = car
        val dm = resources.displayMetrics
        if (car == null) {
            runtime.densityDpi = dm.densityDpi
            runtime.screenWidthDp = (dm.widthPixels / dm.density).toInt()
            runtime.screenHeightDp = (dm.heightPixels / dm.density).toInt()
        } else {
            runtime.ui.headUnitName = car.headUnitName
            runtime.screenWidthDp = car.widthDp
            runtime.screenHeightDp = car.heightDp
            runtime.ui.screenWidthDp = car.widthDp
            runtime.ui.screenHeightDp = car.heightDp
            // Hosted apps get the density they're drawn at: the car's dp over the pixels it fits in.
            runtime.densityDpi = previewDpi(dm.widthPixels, dm.heightPixels, car.widthDp, car.heightDp)
        }
        runtime.start()
        // The car's own density as last seen there (its layouts are loaded now): the editor steps a layout's density from it.
        if (car != null) runtime.ui.carDensityDpi = runtime.ui.dashLayouts.forHeadUnit(car).carDensityDpi
        started = true
    }

    override fun onDestroy() {
        mic.shutdown()
        if (started) runtime.stop()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_CAR = "car"

        /** Opens the preview as [car] right away; null: it asks which one. */
        internal fun intent(context: Context, car: HeadUnitKey?) =
            Intent(context, CarPreviewActivity::class.java).putExtra(EXTRA_CAR, car?.displayKey())
    }
}

/**
 * [content] laid out at the car's screen size in dp ([widthDp] x [heightDp]), then drawn as large as fits here: a density
 * scaled by the fit, so every dp, text size included, shrinks alike and wraps as on the car.
 */
@Composable
private fun CarSized(widthDp: Int, heightDp: Int, content: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val fit = previewScale(maxWidth.value, maxHeight.value, widthDp, heightDp)
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density * fit, d.fontScale)) {
            content(Modifier.size(widthDp.dp, heightDp.dp))
        }
    }
}

/** The density a [carW] x [carH] dp screen has when fitted into [wPx] x [hPx] pixels (at least 120). */
internal fun previewDpi(wPx: Int, hPx: Int, carW: Int, carH: Int): Int {
    if (carW <= 0 || carH <= 0 || wPx <= 0 || hPx <= 0) return DisplayMetrics.DENSITY_DEFAULT
    return (minOf(wPx.toFloat() / carW, hPx.toFloat() / carH) * DisplayMetrics.DENSITY_DEFAULT).roundToInt().coerceAtLeast(120)
}

/** How much smaller (or larger) a [carW] x [carH] dp screen draws to fit [availW] x [availH] dp. */
internal fun previewScale(availW: Float, availH: Float, carW: Int, carH: Int): Float =
    if (carW <= 0 || carH <= 0 || availW <= 0f || availH <= 0f) 1f else minOf(availW / carW, availH / carH)

@Composable
private fun PreviewAsDialog(cars: List<HeadUnitKey>, onPick: (HeadUnitKey) -> Unit, onPhone: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        // Back (or a tap outside) leaves the preview without starting it.
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.car_preview_as_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (car in cars) {
                    Text(stringResource(R.string.car_preview_as_car, car.headUnitName.trim(), car.widthDp, car.heightDp),
                        Modifier.fillMaxWidth().clickable { onPick(car) }.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
                }
                Text(stringResource(R.string.car_preview_as_phone),
                    Modifier.fillMaxWidth().clickable(onClick = onPhone).padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
            }
        },
        confirmButton = {},
    )
}
