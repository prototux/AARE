package net.prototux.aare.host

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.DiagLog
import net.prototux.aare.Settings
import net.prototux.aare.car.DashboardInfo
import net.prototux.aare.car.LightSensorFeed
import net.prototux.aare.car.SunNight
import net.prototux.aare.faces.FaceStore
import net.prototux.aare.link.CarChrome
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.car.CarLayout
import net.prototux.aare.ui.car.barHideable
import net.prototux.aare.ui.car.layoutDensityDpi
import net.prototux.aare.ui.car.resolveCarDensity

/** How the car screen looks and behaves: the user's settings, the car's signals (day or night, driving) and its density. */
internal class CarScreenSettings(shared: RuntimeShared, private val hosted: HostedApps) : RuntimePart(shared) {
    /** The driving restrictions came on or went off (the car's signal, or the passenger-mode setting). */
    var onDrivingRestricted: (() -> Unit)? = null

    var screenWidthDp by mutableIntStateOf(1280)

    var screenHeightDp by mutableIntStateOf(720)

    var densityDpi by mutableIntStateOf(160)

    /** A vehicles.json dpi for this car (it wins over a layout's), set by the session with [showCarScreen]. */
    private var vehicleDensityDpi: Int? = null

    /** The car's own density and the screen's logical size in px, as the session last laid it out (0: not yet). */
    private var carDensityDpi = 0

    private var logicalWidthPx = 0

    private var logicalHeightPx = 0

    /**
     * The session laid the car screen out: its logical size, the car's own density and any
     * vehicles.json one. The density drawn at then follows the shown layout (see [applyDensity]).
     */
    fun showCarScreen(logicalWidth: Int, logicalHeight: Int, carDpi: Int, vehicleDpi: Int?) {
        logicalWidthPx = logicalWidth
        logicalHeightPx = logicalHeight
        carDensityDpi = carDpi
        vehicleDensityDpi = vehicleDpi
        // The layouts are found by the screen's size at the car's own density, so a layout's density can't move it.
        val base = vehicleDpi ?: carDpi
        ui.carDensityDpi = base
        ui.screenWidthDp = logicalWidth * 160 / base
        ui.screenHeightDp = logicalHeight * 160 / base
        applyDensity(force = true)
    }

    /**
     * The car screen's density from the shown layout (resolveCarDensity), live: the car UI follows
     * at once (Root), car apps get the new configuration and their map surface again (MapSurface).
     */
    private fun applyDensity(force: Boolean = false) {
        if (carDensityDpi <= 0) return
        val dpi = resolveCarDensity(vehicleDensityDpi, ui.layoutDensityDpi, carDensityDpi)
        if (!force && dpi == densityDpi) return
        val changed = dpi != densityDpi
        densityDpi = dpi
        ui.densityDpi = dpi
        screenWidthDp = logicalWidthPx * 160 / dpi
        screenHeightDp = logicalHeightPx * 160 / dpi
        if (changed && !force) {
            Log.i(TAG, "car screen density $dpi dpi (the layout's)")
            hosted.configurationChanged()
        }
    }

    init {
        // A switch to a layout with another density (or an edit of the shown one's) applies it.
        scope.launch { snapshotFlow { ui.layoutDensityDpi }.collect { applyDensity() } }
    }

    /** The car's own day/night signal, if it sent one. */
    private var carNight: Boolean? = null

    /** Where night mode comes from in this car, null for what every car has ([LookPrefs.nightSource]). */
    var carNightSource: String? = null
        set(v) { if (field != v) { field = v; apply() } }

    /** Where it comes from now; null with colours that don't follow day and night. */
    private val nightSource: String?
        get() = if (settings.look.carTheme == LookPrefs.THEME_AUTO) carNightSource ?: settings.look.nightSource else null

    /** The phone's light sensor's night/day reading, while [nightSource] asks for it. */
    private var lightNight: Boolean? = null

    private var lightSensor: LightSensorFeed? = null

    /** Whether the sun is down, while [nightSource] asks for it. */
    private var sunNight: Boolean? = null

    private var sunWatch: Job? = null

    /** The head unit's driver position. */
    var rightHandDrive = false
        set(v) { field = v; apply() }

    /** The status items the head unit draws itself: the bar leaves them out unless a setting says otherwise. */
    var headUnitChrome = CarChrome.NONE
        set(v) { field = v; apply() }

    /** The car's driving signal (parked or not), before the passenger-mode setting. */
    private var carDriving = false

    /** The car says it's moving (true) or parked. */
    fun carDriving(driving: Boolean) {
        carDriving = driving
        apply()
    }

    /** The car is moving by its speed, whatever it says itself: see [net.prototux.aare.car.MovingBySpeed]. */
    private var carMoving = false

    fun carMoving(moving: Boolean) {
        carMoving = moving
        apply()
    }

    /** Whether a speed would change anything: the limits aren't on already, nor lifted by passenger mode. */
    val speedDecidesLimits: Boolean get() = !carDriving && !settings.driving.ignoreDriving

    /** The car's day/night signal changed. */
    fun carNightMode(night: Boolean) {
        carNight = night
        apply()
    }

    /** Applies the theme and bar position settings (also when they change during a drive). */
    fun apply() {
        updateLightSensor()
        updateSun()
        ui.assistantStopStyle = settings.assistant.assistantStopStyle
        val night = when (settings.look.carTheme) {
            LookPrefs.THEME_DARK -> true
            LookPrefs.THEME_LIGHT -> false
            else -> nightFrom(nightSource, carNight, lightNight, sunNight)
        }
        if (ui.night != night) {
            ui.night = night
            hosted.configurationChanged()
        }
        // Passenger mode lifts the driving restrictions (keyboard, list lengths, phone screen).
        val restricted = (carDriving || carMoving) && !settings.driving.ignoreDriving
        val changed = ui.drivingRestricted != restricted
        ui.drivingRestricted = restricted
        // A phone assistant shown through the launcher is parked only, like other launched apps.
        if (ui.drivingRestricted) ui.assistantStandalonePkg = null
        // The Cockpit's track pages (timed runs, lap timer, dyno) are parked only too.
        net.prototux.aare.obdapp.ObdApp.trackAllowed = !ui.drivingRestricted
        if (changed) onDrivingRestricted?.invoke()
        ui.applyLook(settings, context, rightHandDrive, headUnitChrome)
        // Shown again for good (setting off, or driving): the next time it hides, it starts hidden.
        if (!ui.barHideable) ui.barRevealed = false
        applyClockFace(settings.dashboard.clockFace)
        // Driving without Passenger mode: no layout editing.
        // The classic style has no dashboard to edit.
        if (ui.drivingRestricted || ui.layout == CarLayout.CLASSIC) ui.editingLayout = false
        applyBackground()
        ui.splitScreenSetting = settings.look.splitScreen
        // Turned off (or switched to a layout split doesn't support): close an active split rather
        // than leave a pane the setting no longer allows opening another one into.
        if (!ui.splitScreenSetting || ui.layout != CarLayout.TASKBAR) ui.secondaryAppId = null
    }

    /** What [applyBackground] loaded last. */
    private var background: CarBackground? = null

    /** The picture behind the dashboard: the user's own, or the theme's, which may have another one by night. */
    private fun applyBackground() {
        val wanted = ui.behindDashboard(settings, context)
        if (wanted == background && wanted.wallpaper == ui.wallpaper && (wanted.picture == null || ui.wallpaperImage != null)) return
        background = wanted
        ui.wallpaper = wanted.wallpaper
        ui.wallpaperImage = null
        if (wanted.picture != null) scope.launch {
            val image = withContext(Dispatchers.IO) { wanted.read() }
            // Another one may have been chosen meanwhile.
            if (wanted == background) ui.wallpaperImage = image
        }
    }

    private var clockFaceId: String? = null

    private var clockFaceJob: Job? = null

    /** The clock card's style, its design file read off the main thread. */
    private fun applyClockFace(id: String) {
        if (id == clockFaceId) return
        clockFaceId = id
        clockFaceJob?.cancel()
        clockFaceJob = scope.launch { ui.clockFace = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { FaceStore.clock(context, id) } }
    }

    /**
     * Starts or stops the phone's light sensor: on only while the colours follow day/night
     * ([LookPrefs.THEME_AUTO]) and [nightSource] is the light sensor, so a fixed dark or
     * light theme never keeps the sensor awake.
     */
    private fun updateLightSensor() {
        val wanted = !stopped && nightSource == LookPrefs.NIGHT_SOURCE_LIGHT_SENSOR
        if (wanted && lightSensor == null) {
            // Called on the main thread, and never after the feed's stop() (it drops queued callbacks).
            val feed = LightSensorFeed(context) { night -> lightNight = night; apply() }
            // No light sensor on this phone: nothing to start: carNight (or "always dark") still applies.
            if (feed.available) { feed.start(); lightSensor = feed }
        } else if (!wanted && lightSensor != null) {
            lightSensor?.stop()
            lightSensor = null
            lightNight = null
        }
    }

    /** Looks at the sun now and every minute while [nightSource] asks for it. */
    private fun updateSun() {
        if (stopped || nightSource != LookPrefs.NIGHT_SOURCE_SUNSET) {
            sunWatch?.cancel()
            sunWatch = null
            sunNight = null
        } else if (sunWatch == null) {
            sunNight = sunIsDown()
            sunWatch = scope.launch {
                while (true) {
                    delay(SUN_EVERY_MS)
                    val night = sunIsDown()
                    if (night != sunNight) { sunNight = night; apply() }
                }
            }
        }
    }

    /** By the last position known, the car's or the phone's; without one by the clock. The position stays out of the log. */
    private fun sunIsDown(): Boolean {
        val here = car.carLocation ?: DashboardInfo.phoneLocation(context)
        if (sunByClock != (here == null)) {
            sunByClock = here == null
            DiagLog.add("night mode: by sunset" + if (here == null) ", but no position is known: night from 19:00 to 7:00" else "")
        }
        return if (here != null) SunNight.isNight(here.latitude, here.longitude, System.currentTimeMillis())
            else SunNight.isNight(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
    }

    /** What [sunIsDown] last went by, for the log: null before the first time. */
    private var sunByClock: Boolean? = null

    /** The end of the runtime: the light sensor is let go. */
    fun stop() {
        lightSensor?.stop()
        lightSensor = null
        sunWatch?.cancel()
        sunWatch = null
    }
}

private const val SUN_EVERY_MS = 60_000L

/**
 * Whether the car screen shows its night colours, by its [source] of night mode. What that source doesn't say (a light
 * sensor that hasn't reported yet, or isn't there) is the car's own signal, and night for a car that sends none.
 */
internal fun nightFrom(source: String?, car: Boolean?, light: Boolean?, sun: Boolean?): Boolean = when (source) {
    LookPrefs.NIGHT_SOURCE_LIGHT_SENSOR -> light
    LookPrefs.NIGHT_SOURCE_SUNSET -> sun
    else -> null
} ?: car ?: true
