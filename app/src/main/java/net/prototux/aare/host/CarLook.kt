package net.prototux.aare.host

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import net.prototux.aare.Settings
import net.prototux.aare.car.shown
import net.prototux.aare.link.CarChrome
import net.prototux.aare.settings.BarPrefs
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.car.AppListLook
import net.prototux.aare.ui.car.AppListStyle
import net.prototux.aare.ui.car.CarStyle
import net.prototux.aare.ui.car.CarUiState
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.RailEndButton
import net.prototux.aare.ui.car.RailWidget
import net.prototux.aare.ui.car.styleIn
import net.prototux.aare.ui.theme.CarControlSize
import net.prototux.aare.ui.theme.CarTextSize
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.ThemeStore

/**
 * How the car screen looks, from the user's settings: shared by the car's own screen ([CarScreenSettings]) and its
 * small picture on the phone's home screen, so that the picture is what the car shows.
 */
internal fun CarUiState.applyLook(
    settings: Settings, context: Context, rightHandDrive: Boolean, headUnitChrome: CarChrome,
    /** Another theme than the one in use in this car, for a picture of it. */
    style: CarStyle = settings.look.styleIn(headUnitName),
) {
    ThemeStore.load(context)
    theme = CarThemes.drawn(style.themeId, settings.look.carAccent, context)
    layout = style.layout
    if (style.themeId == settings.look.styleIn(headUnitName).themeId) ThemeStore.shown(settings, style.themeId, inCar = !preview)
    textScale = CarTextSize.byId(settings.look.carTextSize).fontScale
    controlScale = CarControlSize.byId(settings.look.carControlSize).scale
    darkBar = settings.bar.darkBar
    hideBar = settings.bar.hideBar
    barButtonPosition = settings.bar.barButtonPosition
    dashboardCards = DashCard.parse(settings.dashboard.dashboardCards)
    dashboardMapBig = settings.dashboard.dashboardMapBig
    appListStyle = AppListStyle.byId(settings.apps.appListStyle)
    appListLook = AppListLook.parse(settings.apps.appListLook)
    dashLayouts = DashLayoutStore.fromJson(settings.dashboard.dashboardLayouts)
    dashboardCustom = settings.dashboard.dashboardCustom
    dashboardLayoutPreview = settings.dashboard.dashboardLayoutPreview
    dashTakeTurns = settings.dashboard.dashboardTakeTurns
    dashRotateSeconds = settings.dashboard.dashboardRotateSeconds
    mediaCardButtonsSink = settings.dashboard.mediaCardButtonsSink
    weatherInBar = settings.look.showWeather
    chrome = CarChrome.shown(settings.look.carChrome, headUnitChrome)
    railWidgets = RailWidget.parse(settings.bar.railWidgets)
    railButtons = RailEndButton.parse(settings.bar.railButtons)
    railApps = settings.bar.railApps
    compactRail = settings.bar.compactRail
    railSpacing = settings.bar.railSpacing
    railBottom = settings.bar.railPosition == BarPrefs.RAIL_BOTTOM
    driverOnRight = rightHandDrive
    railOnRight = when (settings.bar.railPosition) {
        BarPrefs.RAIL_LEFT -> false
        BarPrefs.RAIL_RIGHT -> true
        else -> rightHandDrive
    }
}

/**
 * What is behind the dashboard: [wallpaper], a name of [LookPrefs.wallpaper], and the [picture] to read for
 * [LookPrefs.WALLPAPER_CUSTOM].
 */
internal data class CarBackground(val wallpaper: String, val picture: File? = null) {
    /** Null when it can't be read; [smaller] times smaller for a small picture of the screen. Reads a file. */
    fun read(smaller: Int = 1): Bitmap? =
        picture?.let { runCatching { BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inSampleSize = smaller }) }.getOrNull() }
}

/** The user's own choice for every theme, or else the picture this state's theme brings, by day or by night. */
internal fun CarUiState.behindDashboard(settings: Settings, context: Context): CarBackground {
    val chosen = settings.look.wallpaper
    val picture = when (chosen) {
        LookPrefs.WALLPAPER_CUSTOM -> File(context.filesDir, LookPrefs.WALLPAPER_FILE)
        LookPrefs.WALLPAPER_NONE -> ThemeStore.picture(context, theme.id, night)
        else -> null
    }
    return if (picture == null) CarBackground(chosen) else CarBackground(LookPrefs.WALLPAPER_CUSTOM, picture)
}

/** The user's own wallpaper, if that's the chosen one. Reads a file. */
internal fun customWallpaper(context: Context, settings: Settings): Bitmap? =
    if (settings.look.wallpaper != LookPrefs.WALLPAPER_CUSTOM) null
    else runCatching { BitmapFactory.decodeFile(File(context.filesDir, LookPrefs.WALLPAPER_FILE).path) }.getOrNull()
