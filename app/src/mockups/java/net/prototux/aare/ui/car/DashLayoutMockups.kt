package net.prototux.aare.ui.car

import android.graphics.Bitmap
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import net.prototux.aare.car.NextEvent
import net.prototux.aare.car.Weather
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.CarThemes
import org.junit.Rule
import org.junit.Test

/**
 * The dashboard's layouts on a wide car screen (a Mazda's 1700x640 dp): automatic, a saved layout
 * and the layout editor. Run `./gradlew :app:recordPaparazziDebug -Pmockups --no-configuration-cache
 * --tests '*DashLayoutMockups*'`; the images land in app/src/test/snapshots/images.
 */
class DashLayoutMockups {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(
            screenWidth = 1700,
            screenHeight = 640,
            xdpi = 160,
            ydpi = 160,
            density = Density.MEDIUM,
            orientation = ScreenOrientation.LANDSCAPE,
            softButtons = false,
        ),
        theme = "android:Theme.Material.NoActionBar",
    )

    private val car = HeadUnitKey("Mazda", 1700, 640)

    /** Music in the big space, the map and the next event stacked beside it, the weather at the end. */
    private val musicFirst = DashNode.Split(
        SplitAxis.HORIZONTAL,
        listOf(
            DashNode.Leaf("media", "media"),
            DashNode.Split(SplitAxis.VERTICAL, listOf(DashNode.Leaf("map", "map"), DashNode.Leaf("calendar", "calendar")), listOf(0.62f, 0.38f)),
            DashNode.Leaf("weather", "weather"),
        ),
        listOf(0.45f, 0.35f, 0.2f),
    )

    @Test fun automatic() = shot()
    @Test fun saved() = shot(layout = musicFirst)
    @Test fun editorAutomatic() = shot(editing = true)
    @Test fun editorSaved() = shot(layout = musicFirst, editing = true)

    private fun shot(layout: DashNode? = null, editing: Boolean = false) {
        val state = CarUiState().apply {
            night = true
            theme = CarThemes.byId("aare")
            headUnitName = car.headUnitName
            screenWidthDp = car.widthDp
            screenHeightDp = car.heightDp
            val maps = CarAppEntry("maps", "mock.maps", "Maps", icon(), CarAppKind.NAVIGATION)
            val music = CarAppEntry("music", "mock.music", "Music", icon(), CarAppKind.MEDIA)
            apps += listOf(maps, music, CarAppEntry("settings", "mock.settings", "Settings", icon(), CarAppKind.SETTINGS))
            activeNavAppId = maps.id
            activeMediaAppId = music.id
            nowPlaying = NowPlaying(music.id, "Night Drive", "The Synthwaves", null, playing = true, positionMs = 95_000, durationMs = 240_000, updatedAtMs = 0)
            weather = Weather(18, "°C", 1, day = false)
            nextEvents = listOf(NextEvent("Coffee with Sam", startMs = System.currentTimeMillis() + 45 * 60_000, allDay = false, location = "Bern"))
            dashboardCards = DashCard.DEFAULT + DashCard.WEATHER
            if (layout != null) { dashLayouts = DashLayoutStore().saveLayout(car, NamedDashLayout("l1", "Music first", layout)); dashboardCustom = true }
            editingLayout = editing
        }
        paparazzi.snapshot {
            CarTheme(night = true, theme = state.theme) {
                CarShell(state, NoActions, appContent = { _, m -> MapStandIn(true, m) }, navMap = { _, m -> MapStandIn(true, m) })
            }
        }
    }

    private fun icon(): Bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF607D8B.toInt()) }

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
}
