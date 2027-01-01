package net.prototux.aare.ui.car

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import net.prototux.aare.car.NextEvent
import net.prototux.aare.car.Weather
import net.prototux.aare.car.WeatherHour
import net.prototux.aare.ui.theme.CarAccents
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.withAccent
import net.prototux.aare.ui.theme.withOnePane
import org.junit.Rule
import org.junit.Test

/** The cards over the map with each button to minimize them, on the F-150 Lightning's upright screen (901 x 934 dp). */
class MinimizeMockups {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1802, screenHeight = 1868, xdpi = 320, ydpi = 320, density = Density.XHIGH,
            orientation = ScreenOrientation.LANDSCAPE, softButtons = false),
        theme = "android:Theme.Material.NoActionBar",
    )

    private val all = setOf("weather", "calendar", "media")

    @Test fun cornerNone() = shot(MinimizeButton.CORNER, emptySet())
    @Test fun titleNone() = shot(MinimizeButton.TITLE, emptySet())
    @Test fun handleNone() = shot(MinimizeButton.HANDLE, emptySet())
    @Test fun cornerWeather() = shot(MinimizeButton.CORNER, setOf("weather"))
    @Test fun titleWeather() = shot(MinimizeButton.TITLE, setOf("weather"))
    @Test fun handleWeather() = shot(MinimizeButton.HANDLE, setOf("weather"))
    @Test fun onlyWeather() = shot(MinimizeButton.CORNER, all - "weather")
    @Test fun onlyCalendar() = shot(MinimizeButton.TITLE, all - "calendar")
    @Test fun onlyMedia() = shot(MinimizeButton.HANDLE, all - "media")
    @Test fun cornerAll() = shot(MinimizeButton.CORNER, all)
    @Test fun handleAll() = shot(MinimizeButton.HANDLE, all)
    @Test fun rowNone() = shot(MinimizeButton.CORNER, emptySet(), CarLayout.FLOATING_ROW)
    @Test fun rowHandle() = shot(MinimizeButton.HANDLE, setOf("calendar"), CarLayout.FLOATING_ROW)
    @Test fun rowOne() = shot(MinimizeButton.CORNER, all - "weather", CarLayout.FLOATING_ROW)
    @Test fun rowAll() = shot(MinimizeButton.CORNER, all, CarLayout.FLOATING_ROW)

    @Test fun frostBlue() = shot(theme = "clear_frost", accent = "blue")
    @Test fun frostPurple() = shot(theme = "clear_frost", accent = "purple")
    @Test fun frostWhite() = shot(theme = "clear_frost", accent = "white", night = false)
    @Test fun frostWhiteNight() = shot(theme = "clear_frost", accent = "white")
    @Test fun gradientBlue() = shot(theme = "clear_gradient", accent = "blue")
    @Test fun gradientPurple() = shot(theme = "clear_gradient", accent = "purple")
    @Test fun gradientWhite() = shot(theme = "clear_gradient", accent = "white", night = false)
    @Test fun gradientWhiteNight() = shot(theme = "clear_gradient", accent = "white")

    @Test fun flow() = shot(theme = "color_flow")
    @Test fun flowRed() = shot(theme = "color_flow", accent = "red")
    @Test fun flowBlue() = shot(theme = "color_flow", accent = "blue")
    @Test fun flowPurple() = shot(theme = "color_flow", accent = "purple")
    @Test fun flowAmber() = shot(theme = "color_flow", accent = "amber")
    @Test fun flowCyan() = shot(theme = "color_flow", accent = "cyan")
    @Test fun flowGreen() = shot(theme = "color_flow", accent = "green")
    @Test fun flowWhite() = shot(theme = "color_flow", accent = "white")
    @Test fun flowAll() = shot(theme = "color_flow", minimized = all)
    @Test fun flowRow() = shot(theme = "color_flow", layout = CarLayout.FLOATING_ROW)
    @Test fun flowApart() = shot(theme = "color_flow", onePane = false)
    @Test fun flowTaskbar() = shot(theme = "color_flow", layout = CarLayout.TASKBAR, cards = listOf(DashCard.MAP, DashCard.WEATHER, DashCard.MEDIA))

    @Test fun apartFrost() = shot(onePane = false)
    @Test fun apartGradient() = shot(theme = "clear_gradient", onePane = false)
    @Test fun apartRow() = shot(layout = CarLayout.FLOATING_ROW, onePane = false)
    @Test fun darkGlass() = shot(theme = "dark_glass")
    @Test fun darkGlassOnePane() = shot(theme = "dark_glass", onePane = true)
    @Test fun gradientRow() = shot(layout = CarLayout.FLOATING_ROW, theme = "clear_gradient")
    @Test fun taskbar() = shot(layout = CarLayout.TASKBAR, cards = listOf(DashCard.MAP, DashCard.WEATHER, DashCard.MEDIA))
    @Test fun taskbarGradient() = shot(layout = CarLayout.TASKBAR, theme = "clear_gradient", cards = listOf(DashCard.MAP, DashCard.WEATHER, DashCard.MEDIA))

    /** Themes that are no glass: plain cards, on the map. */
    @Test fun plainAare() = shot(theme = "aare", night = false, layout = CarLayout.FLOATING_ROW, minimized = setOf("weather"))
    @Test fun plainAuto() = shot(theme = "android_auto", layout = CarLayout.FLOATING_ROW, minimized = setOf("weather"))
    @Test fun plainCarplay() = shot(theme = "carplay", night = false, layout = CarLayout.FLOATING_ROW, minimized = setOf("weather"))
    @Test fun plainDarkBar() = shot(theme = "carplay", night = false, layout = CarLayout.FLOATING_ROW, minimized = setOf("weather"), darkBar = true)
    @Test fun plainYou() = shot(theme = "material_you", night = false, minimized = setOf("weather"))
    @Test fun plainFrosted() = shot(theme = "frosted_glass", night = false, minimized = setOf("weather"))
    @Test fun plainDark() = shot(theme = "dark_glass", minimized = setOf("weather"))

    @Test fun oneCard() = shot(cards = listOf(DashCard.CALENDAR))
    @Test fun twoCards() = shot(cards = listOf(DashCard.WEATHER, DashCard.MEDIA))

    private fun shot(button: MinimizeButton = MinimizeButton.CORNER, minimized: Set<String> = emptySet(), layout: CarLayout = CarLayout.FLOATING,
        theme: String = "clear_frost", accent: String? = null, night: Boolean = true, onePane: Boolean? = null, cards: List<DashItem>? = null, darkBar: Boolean = false) {
        val state = state().apply {
            this.night = night
            this.theme = CarThemes.byId(theme).withAccent(CarAccents.byId(accent)).withOnePane(onePane)
            if (cards != null) dashboardCards = cards
            this.layout = layout
            minimizeButton = button
            this.darkBar = darkBar
            minimizedCards = minimized
        }
        paparazzi.snapshot {
            CarTheme(night = night, theme = state.theme) {
                CarShell(state, Still, appContent = { _, m -> Town(night, m) }, navMap = { _, m -> Town(night, m) })
            }
        }
    }

    internal companion object {
    fun state() = CarUiState().apply {
        // A phone's navigation app, launched on the car's screen: its picture can be blurred, a hosted one's can't.
        val maps = app("maps", "Maps", CarAppKind.STANDALONE, 0xFF34A853.toInt(), isNavigation = true)
        launchedMapOnDashboard = true
        val music = app("music", "Music", CarAppKind.MEDIA, 0xFFE8453C.toInt())
        apps += listOf(maps, music, app("phone", "Phone", CarAppKind.PHONE, 0xFF0F9D58.toInt()), app("settings", "Settings", CarAppKind.SETTINGS, 0xFF607D8B.toInt()))
        activeNavAppId = maps.id
        activeMediaAppId = music.id
        dashboardCards = DashCard.defaultFor("clear_frost", CarLayout.FLOATING)
        nowPlaying = NowPlaying(music.id, "Night Drive", "The Synthwaves", art(), playing = true, positionMs = 95_000, durationMs = 240_000, updatedAtMs = 0)
        val hour = 3_600_000L
        val now = System.currentTimeMillis()
        weather = Weather(7, "°", 3, day = true, high = 9, low = 2, hours = List(14) { i ->
            WeatherHour((now / hour + 1 + i) * hour, 7 - i / 2, listOf(3, 3, 61, 61, 2, 2, 45, 0)[i % 8], day = i < 3, rainChance = if (i in 2..4) 40 + 10 * i else 0)
        })
        nextEvents = listOf(
            NextEvent("Coffee with Sam", now + 45 * 60_000, allDay = false, location = "Bern"),
            NextEvent("Team stand-up", now + 20 * hour, allDay = false, location = ""),
            NextEvent("Dentist", now + 24 * hour, allDay = false, location = ""),
        )
    }

    private fun app(id: String, label: String, kind: CarAppKind, color: Int, isNavigation: Boolean = false): CarAppEntry {
        val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Canvas(b).apply {
            drawCircle(48f, 48f, 48f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
            drawText(label.take(1), 48f, 66f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = android.graphics.Color.WHITE; textSize = 52f; textAlign = Paint.Align.CENTER })
        }
        return CarAppEntry(id, "mock.$id", label, b, kind, isNavigation)
    }

    private fun art(): Bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawRect(0f, 0f, 256f, 256f, Paint().apply { shader = LinearGradient(0f, 0f, 256f, 256f, 0xFFFF7E5F.toInt(), 0xFF6A3093.toInt(), Shader.TileMode.CLAMP) })
    }

    object Still : CarActions {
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
}
