package net.prototux.aare.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.util.DisplayMetrics
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.host.CarAppCatalog
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.host.applyLook
import net.prototux.aare.host.behindDashboard
import net.prototux.aare.host.customWallpaper
import net.prototux.aare.link.CarChrome
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.car.CarActions
import net.prototux.aare.ui.car.CarAppEntry
import net.prototux.aare.ui.car.CarAppKind
import net.prototux.aare.ui.car.CarPane
import net.prototux.aare.ui.car.CarNotice
import net.prototux.aare.ui.car.CarShell
import net.prototux.aare.ui.car.CarStyle
import net.prototux.aare.ui.car.CarUiState
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.drawnDensity
import net.prototux.aare.ui.car.layoutDensityDpi
import net.prototux.aare.ui.car.orderKey
import net.prototux.aare.ui.car.styleIn
import net.prototux.aare.ui.previewScale
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.LocalCarControlScale
import net.prototux.aare.ui.theme.LocalCarTouchScale
import net.prototux.aare.ui.theme.ThemeStore
import net.prototux.aare.ui.theme.carTouchScale

/**
 * A car's screen in small: its real dashboard, with the user's theme, bar and layout for that car, at its shape.
 * Only a picture: no app runs for it, the map is a drawing, and nothing in it can be touched, focused or read out.
 */
@Composable
internal fun CarPicture(
    car: HomeCar, settings: Settings, refresh: Int, height: Dp, modifier: Modifier = Modifier,
    parts: PictureParts? = rememberPictureParts(settings, refresh),
    /** In this theme instead of the one in use in this car, by [night] or by day. */
    style: CarStyle? = null,
    night: Boolean? = null,
    /** Frames to wait first: a page full of pictures draws them one after the other. */
    turn: Int = 0,
) {
    val ctx = LocalContext.current
    val dark = isSystemInDarkTheme()
    val key = car.key ?: HeadUnitKey(car.name, DEFAULT_WIDTH_DP, DEFAULT_HEIGHT_DP)
    // Apps and icons are read off the main thread: the frame stands there first, then its screen.
    val own by ThemeStore.own.collectAsState()
    val ui by produceState<CarUiState?>(null, key, dark, refresh, parts, style, night, own) {
        if (value == null) repeat(turn) { withFrameNanos { } }
        value = parts?.let { pictureOf(key, settings, ctx, it, night ?: nightFor(settings, dark), style ?: settings.look.styleIn(car.name)) }
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val fit = previewScale(maxWidth.value - FRAME.value * 2, height.value - FRAME.value * 2, key.widthDp, key.heightDp)
        val shape = RoundedCornerShape(12.dp)
        Box(
            Modifier.shadow(10.dp, shape).clip(shape).background(FRAME_COLOR).border(FRAME, FRAME_COLOR, shape)
                .size((key.widthDp * fit).dp + FRAME * 2, (key.heightDp * fit).dp + FRAME * 2),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size((key.widthDp * fit).dp, (key.heightDp * fit).dp).clip(RoundedCornerShape(8.dp))) {
                ui?.let { SmallCarScreen(it, fit) }
            }
        }
    }
}

/** [CarShell] drawn [fit] times its size, as the preview does: a smaller density, so text wraps as in the car. */
@Composable
private fun SmallCarScreen(ui: CarUiState, fit: Float) {
    val base = LocalDensity.current
    val small = base.density * fit
    CompositionLocalProvider(
        LocalDensity provides Density(drawnDensity(small, ui.carDensityDpi, ui.layoutDensityDpi ?: 0), ui.textScale),
        LocalCarControlScale provides ui.controlScale,
        LocalCarTouchScale provides carTouchScale(ui.carDensityDpi, ui.layoutDensityDpi ?: 0),
    ) {
        Box(Modifier.fillMaxSize().clearAndSetSemantics {}.focusProperties { canFocus = false; onEnter = { cancelFocusChange() } }.focusGroup()) {
            CarTheme(night = ui.night, theme = ui.theme) {
                CarShell(ui, NoActions, appContent = { _, _ -> }, navMap = { _, m -> DrawnMap(m) })
            }
        }
    }
}

/** What the pictures need from the phone: read once for all that are on a page. */
internal class PictureParts(val apps: List<CarAppEntry>, val wallpaper: Bitmap?)

/** Null until they are read. */
@Composable
internal fun rememberPictureParts(settings: Settings, refresh: Int): PictureParts? {
    val ctx = LocalContext.current
    val parts by produceState<PictureParts?>(null, refresh) {
        value = withContext(Dispatchers.IO) { PictureParts(pictureApps(ctx, settings), customWallpaper(ctx, settings)) }
    }
    return parts
}

/** Whether the pictures are drawn by night, where the car's own day and night isn't known. */
internal fun nightFor(settings: Settings, phoneDark: Boolean): Boolean = when (settings.look.carTheme) {
    LookPrefs.THEME_DARK -> true
    LookPrefs.THEME_LIGHT -> false
    else -> phoneDark
}

/** The state of the car's screen at rest: the user's settings, the apps on its bar, nothing playing. */
private suspend fun pictureOf(key: HeadUnitKey, settings: Settings, context: Context, parts: PictureParts, dark: Boolean, style: CarStyle): CarUiState {
    val apps = parts.apps
    val state = CarUiState().apply {
        preview = true
        night = dark
        headUnitName = key.headUnitName
        screenWidthDp = key.widthDp
        screenHeightDp = key.heightDp
        applyLook(settings, context, rightHandDrive = false, headUnitChrome = CarChrome.NONE, style)
        carDensityDpi = dashLayouts.forHeadUnit(key).carDensityDpi.takeIf { it > 0 } ?: DisplayMetrics.DENSITY_DEFAULT
        // It would wait behind a button that can't be pressed here.
        hideBar = false
        this.apps.addAll(apps)
        launcherHidden = CarRuntime.launcherHiddenIds(settings.apps.hiddenApps)
        val nav = apps.filter { it.isNavigation }
        activeNavAppId = (nav.firstOrNull { it.packageName == settings.apps.lastNavApp } ?: nav.firstOrNull())?.id
        activeMediaAppId = apps.firstOrNull { it.kind == CarAppKind.MEDIA }?.id
    }
    val background = state.behindDashboard(settings, context)
    state.wallpaper = background.wallpaper
    // The user's own is the same in every picture; a theme's is read for its own.
    state.wallpaperImage = if (settings.look.wallpaper == LookPrefs.WALLPAPER_CUSTOM) parts.wallpaper
        else withContext(Dispatchers.IO) { background.read(smaller = 4) }
    return state
}

/** The apps its bar and cards name: the car apps, the last music app, and AARE's own. The car itself has more. */
private fun pictureApps(context: Context, settings: Settings): List<CarAppEntry> {
    val hidden = settings.apps.hiddenApps
    fun own(id: String, name: Int, icon: Int, kind: CarAppKind) =
        CarAppEntry(id, context.packageName, context.getString(name), ContextCompat.getDrawable(context, icon)?.toBitmap(ICON_PX, ICON_PX), kind)
    val entries = CarAppCatalog.query(context, ICON_PX).filter { it.packageName !in hidden }.mapTo(ArrayList()) { app ->
        CarAppEntry(CarRuntime.carId(app), app.packageName, app.label, app.icon, if (app.isNavigation) CarAppKind.NAVIGATION else CarAppKind.TEMPLATED)
    }
    settings.apps.lastMediaApp?.takeIf { it !in hidden }?.let { pkg ->
        runCatching {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(pkg, 0)
            entries += CarAppEntry(CarRuntime.mediaId(pkg), pkg, info.loadLabel(pm).toString(), info.loadIcon(pm).toBitmap(ICON_PX, ICON_PX), CarAppKind.MEDIA)
        }
    }
    entries += own(CarRuntime.PHONE_ID, R.string.setup_app_entry_phone, R.drawable.ic_car_phone, CarAppKind.PHONE)
    entries += own(CarRuntime.SETTINGS_ID, R.string.setup_app_entry_settings, R.drawable.ic_car_settings, CarAppKind.SETTINGS)
    entries += own(CarRuntime.NOTIFICATIONS_ID, R.string.setup_app_entry_notifications, R.drawable.ic_car_notifications, CarAppKind.NOTIFICATIONS)
    val order = settings.apps.appOrder.withIndex().associate { (i, k) -> k to i }
    return entries.sortedWith(compareBy({ order[it.orderKey(context.packageName)] ?: Int.MAX_VALUE }, { it.label.lowercase() }))
}

/** Stands for the navigation app's map: some roads, a route, and where you are, in the theme's colors. */
@Composable
private fun DrawnMap(modifier: Modifier) {
    val land = MaterialTheme.colorScheme.surfaceContainer
    val road = MaterialTheme.colorScheme.outlineVariant
    val route = MaterialTheme.colorScheme.primary
    val here = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.fillMaxSize().background(land)) {
        val k = maxOf(size.width / MAP.width, size.height / MAP.height)
        clipRect {
            translate((size.width - MAP.width * k) / 2, (size.height - MAP.height * k) / 2) {
                scale(k, k, Offset.Zero) {
                    for (r in ROADS) drawPath(line(r), road, style = Stroke(7f))
                    drawPath(line(ROUTE), route, style = Stroke(6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(line(ARROW).apply { close() }, here)
                }
            }
        }
    }
}

private fun line(points: FloatArray) = Path().apply {
    moveTo(points[0], points[1])
    for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
}

private val MAP = Size(150f, 130f)
private val ROADS = listOf(
    floatArrayOf(-20f, 104f, 52f, 82f, 86f, 110f, 170f, 66f),
    floatArrayOf(40f, -10f, 70f, 150f),
    floatArrayOf(118f, -10f, 92f, 150f),
    floatArrayOf(-10f, 34f, 170f, 52f),
)
private val ROUTE = floatArrayOf(30f, 140f, 50f, 78f, 96f, 84f, 108f, 38f)
private val ARROW = floatArrayOf(108f, 24f, 117f, 44f, 108f, 39f, 99f, 44f)

private val FRAME = 4.dp
private val FRAME_COLOR = Color(0xFF05070C)
private const val ICON_PX = 96

/** The screen of a car AARE has met but not drawn a dashboard on: the most common one. */
private const val DEFAULT_WIDTH_DP = 800
private const val DEFAULT_HEIGHT_DP = 480

/** The picture can't be used: a tap on it opens the real preview. */
private object NoActions : CarActions {
    override fun openApp(app: CarAppEntry) = Unit
    override fun goHome() = Unit
    override fun openLauncher() = Unit
    override fun assistant() = Unit
    override fun mediaPlayPause() = Unit
    override fun mediaNext() = Unit
    override fun mediaPrevious() = Unit
    override fun dismissNotice(notice: CarNotice) = Unit
    override fun answerCall() = Unit
    override fun endCall() = Unit
    override fun navigateTo(place: String) = Unit
    override fun openBeside(app: CarAppEntry) = Unit
    override fun closeSplit() = Unit
    override fun commitSplitRatio(raw: Float) = Unit
    override fun focusPane(pane: CarPane) = Unit
    override fun runHomeAction(id: String) = Unit
}
