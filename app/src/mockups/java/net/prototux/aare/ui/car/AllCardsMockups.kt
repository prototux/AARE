package net.prototux.aare.ui.car

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import kotlinx.coroutines.flow.MutableStateFlow
import net.prototux.aare.car.CarData
import net.prototux.aare.faces.FaceSpec
import net.prototux.aare.notify.PhoneGuidance
import net.prototux.aare.obd.ObdReadings
import net.prototux.aare.obdapp.ObdApp
import net.prototux.aare.ui.theme.CarAccents
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.withAccent
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

/** Every card there is over the map, open and minimized, on the F-150 Lightning's upright screen (901 x 934 dp). */
class AllCardsMockups {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1802, screenHeight = 1868, xdpi = 320, ydpi = 320, density = Density.XHIGH,
            orientation = ScreenOrientation.LANDSCAPE, softButtons = false),
        theme = "android:Theme.Material.NoActionBar",
    )

    private val first = listOf(DashCard.WEATHER, DashCard.CALENDAR, DashCard.MEDIA, DashCard.TRIP, DashCard.CLOCK)
    private val second = listOf(DashCard.PHONE, DashCard.SPEED, DashCard.VEHICLE, DashCard.HOME, DashCard.CAR)
    private val third = listOf(DashCard.NOTIFICATION, DashCard.QUEUE, DashCard.VISUALIZER, FaceCard("mine"), DashCard.WEATHER)
    private val every = (first + second + third).distinct()

    @Before fun car() {
        now<CarData.State>(CarData, "_state").value = CarData.State(connected = true,
            speed = timed(CarData.Speed(20f, null, null)), fuel = timed(CarData.Fuel(78, 386, false)), odometer = timed(CarData.Odometer(24_512f, null)),
            environment = timed(CarData.Environment(6f, null, null)), tirePressuresKpa = timed(listOf(290f, 290f, 283f, 283f)), doors = timed(CarData.Doors(false, false, listOf(false))))
        now<ObdApp.Snapshot>(ObdApp, "_snapshot").value = ObdApp.Snapshot(ObdReadings(rpm = 2100f, speed = 72f, coolant = 88f, battery = 14.1f, fuel = 62f, outside = 6f), gear = 4, rangeKm = 410f, gauge = 34f)
    }

    @After fun noCar() {
        now<CarData.State>(CarData, "_state").value = CarData.State()
        now<ObdApp.Snapshot>(ObdApp, "_snapshot").value = ObdApp.Snapshot()
    }

    @Test fun openOne() = shot(first)
    @Test fun openTwo() = shot(second)
    @Test fun openThree() = shot(third)
    @Test fun openAll() = shot(every)
    @Test fun stripsOne() = shot(listOf(DashCard.WEATHER) + (every - DashCard.WEATHER).take(8), folded = every - DashCard.WEATHER)
    @Test fun stripsTwo() = shot(listOf(DashCard.WEATHER) + (every - DashCard.WEATHER).drop(6), folded = every - DashCard.WEATHER)
    @Test fun narrowOne() = shot(first, folded = every)
    @Test fun narrowTwo() = shot(second, folded = every)
    @Test fun narrowThree() = shot(third, folded = every)
    @Test fun narrowAll() = shot(every, folded = every)
    @Test fun rowOne() = shot(first, row = true)
    @Test fun rowTwo() = shot(listOf(DashCard.PHONE, DashCard.SPEED, DashCard.VEHICLE), row = true)
    @Test fun rowThree() = shot(listOf(DashCard.HOME, DashCard.CAR, DashCard.NOTIFICATION), row = true)
    @Test fun rowFour() = shot(listOf(DashCard.QUEUE, DashCard.VISUALIZER, FaceCard("mine")), row = true)
    @Test fun rowTiles() = shot(every, row = true, folded = every - DashCard.WEATHER)
    @Test fun rowTilesMore() = shot(listOf(DashCard.WEATHER) + every.drop(6), row = true, folded = every - DashCard.WEATHER)
    @Test fun rowStrips() = shot(every, row = true, folded = every)
    @Test fun titles() = shot(listOf(DashCard.TRIP, DashCard.VEHICLE), button = MinimizeButton.TITLE)
    @Test fun white() = shot(second, theme = "clear_gradient", accent = "white", night = false)

    private fun shot(cards: List<DashItem>, folded: List<DashItem> = emptyList(), row: Boolean = false, button: MinimizeButton = MinimizeButton.CORNER,
        theme: String = "clear_frost", accent: String? = null, night: Boolean = true) {
        val state = MinimizeMockups.state().apply {
            this.night = night
            this.theme = CarThemes.byId(theme).withAccent(CarAccents.byId(accent))
            layout = if (row) CarLayout.FLOATING_ROW else CarLayout.FLOATING
            minimizeButton = button
            minimizedCards = folded.map { it.id }.toSet()
            dashboardCards = cards
            // The map is a launched app's, as Waze's: it stays while its directions are on a card.
            apps[0] = CarAppEntry(apps[0].id, "com.waze", "Waze", apps[0].icon, CarAppKind.STANDALONE, isNavigation = true)
            launchedMapOnDashboard = true
            phoneGuidance = PhoneGuidance("waze", "com.waze", "Waze", "350 m", "Main Street", "16:42 · 12 km", arrow(), null, "Main Street")
            home = HomeUi(listOf(HomeButton("gate", "Open the gate", confirm = false, onCard = true, running = false), HomeButton("lights", "Lights off", confirm = false, onCard = true, running = false)),
                listOf(HomeTileUi("in", "Living room", "21.5", "°C", false), HomeTileUi("power", "Solar", "3.2", "kW", false)))
            history += CarNotice("n", "Sam", "Are you on your way? We are at the cafe already.", null, message = true)
            mediaQueue = listOf(QueueTrack(1, "Night Drive", "The Synthwaves", true), QueueTrack(2, "Neon Rain", "The Synthwaves", false), QueueTrack(3, "Last Exit", "Mirror City", false), QueueTrack(4, "Harbor", "Mirror City", false))
            faces = mapOf("mine" to FaceSpec.parse(File("src/main/assets/faces/rings.json").readText()))
        }
        paparazzi.snapshot {
            CarTheme(night = night, theme = state.theme) {
                CompositionLocalProvider(LocalDashCardHooks provides DashCardHooks(visualizer = { m, _, _ -> Bars(m) })) {
                    CarShell(state, MinimizeMockups.Companion.Still, appContent = { _, m -> MapStandIn(false, m) }, navMap = { _, m -> MapStandIn(false, m) })
                }
            }
        }
    }

    /** The visualizer's look: the real one needs the phone's sound. */
    @androidx.compose.runtime.Composable
    private fun Bars(modifier: androidx.compose.ui.Modifier) = androidx.compose.foundation.Canvas(modifier) {
        val n = 28
        val step = size.width / n
        repeat(n) { i ->
            val h = size.height * (0.15f + 0.75f * abs(sin(i * 0.7f) * sin(i * 0.23f + 1)))
            drawRect(Color.hsv(200f + i * 4, 0.6f, 1f), Offset(i * step, size.height - h), Size(step * 0.7f, h))
        }
    }

    private fun arrow(): Bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).also {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 12f }
        Canvas(it).drawPath(Path().apply { moveTo(30f, 90f); lineTo(30f, 40f); lineTo(76f, 40f); moveTo(56f, 18f); lineTo(80f, 40f); lineTo(56f, 62f) }, paint)
    }

    private fun <T> timed(value: T) = CarData.Timed(value, System.currentTimeMillis())

    @Suppress("UNCHECKED_CAST")
    private fun <T> now(owner: Any, field: String) = owner.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(owner) as MutableStateFlow<T>
}
