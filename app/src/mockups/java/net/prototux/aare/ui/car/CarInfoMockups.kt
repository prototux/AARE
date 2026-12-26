package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import net.prototux.aare.car.BatteryWarmUp
import net.prototux.aare.car.CarData
import net.prototux.aare.car.EnergyUse
import net.prototux.aare.ui.theme.CarAccents
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.withAccent
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** The car info card with what an electric pickup sends, on the F-150 Lightning's upright screen (901 x 934 dp). All of it made up. */
class CarInfoMockups {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1802, screenHeight = 1868, xdpi = 320, ydpi = 320, density = Density.XHIGH,
            orientation = ScreenOrientation.LANDSCAPE, softButtons = false),
        theme = "android:Theme.Material.NoActionBar",
    )

    @After fun noCar() { car.value = CarData.State() }

    /** What this one sends, and nothing it doesn't: no tyres, doors or odometer. [battery]: its temperature, which it may not send. */
    private fun drive(battery: Float? = null, left: Int = 68_400, watts: Float = 21_600f, done: Int? = null, speed: Float = 20f) = CarData.State(connected = true,
        speed = timed(CarData.Speed(speed, null, null)), gear = timed(if (speed > 0) 100 else 101), parkingBrake = timed(speed == 0f), satellites = timed(CarData.Satellites(14, 19)),
        energyModel = timed(CarData.EnergyModel(left, 92_400, null, 6f, battery, massKg = 3_130, maxChargeW = 150_000, chargeDoneInSeconds = done)),
        energyUse = EnergyUse(watts, 7_600, 31_000f, stepWh = 460), fuelTypes = listOf(10)).let { it.copy(fuel = timed(CarData.Fuel((left / 924f).toInt(), (left / 240f).toInt(), false))) }

    /** Just switched on: it gives its range, and doesn't know its battery's level yet. */
    private val awaited = drive().let { it.copy(energyUse = null, energyModel = timed(CarData.EnergyModel(null, 92_400, null, null, null)), fuel = timed(CarData.Fuel(null, 285, false))) }

    private val more = CarInfo.DEFAULT + listOf(CarInfo.SPEED, CarInfo.GEAR, CarInfo.SATELLITES, CarInfo.WEIGHT, CarInfo.MAX_CHARGING, CarInfo.PARKING_BRAKE)

    @Test fun row() = shot(drive(battery = 18f))
    @Test fun rowPlain() = shot(drive())
    @Test fun rowAwaited() = shot(awaited)
    @Test fun rowAwaitedHalf() = shot(awaited, others = listOf(DashCard.CLOCK), foldOthers = false)
    @Test fun rowAwaitedFolded() = shot(awaited, folded = true)
    @Test fun columnAwaited() = shot(awaited, row = false)
    @Test fun rowMore() = shot(drive(battery = 18f), infos = more)
    @Test fun rowAlone() = shot(drive(battery = 18f), others = emptyList())
    @Test fun rowCharging() = shot(drive(battery = 31f, watts = -142_000f, done = 1_500, speed = 0f), theme = "clear_frost", accent = null)
    /** Two open cards, which share the row. */
    @Test fun rowHalf() = shot(drive(battery = 18f), others = listOf(DashCard.CLOCK), foldOthers = false)
    @Test fun rowFolded() = shot(drive(battery = 18f), folded = true)
    /** Folded between others beside the open player, where it has the least room. */
    @Test fun rowTile() = shot(drive(battery = 18f), folded = true, others = listOf(DashCard.WEATHER, DashCard.CALENDAR, DashCard.MEDIA), open = listOf(DashCard.MEDIA), button = MinimizeButton.HANDLE)
    @Test fun column() = shot(drive(battery = 18f), row = false)
    @Test fun columnMore() = shot(drive(battery = 18f), row = false, infos = more, others = emptyList())
    @Test fun columnFolded() = shot(drive(battery = 18f), row = false, folded = true)
    @Test fun day() = shot(drive(left = 11_000), theme = "clear_gradient", accent = "white", night = false)
    @Test fun rowWarming() {
        val scope = CoroutineScope(Job())
        BatteryWarmUp.current.value = BatteryWarmUp(scope, { }, log = { }).also { it.set(true) }
        try { shot(drive(battery = -2f)) } finally { scope.cancel(); BatteryWarmUp.current.value = null }
    }
    @Test fun choice() {
        car.value = drive(battery = 18f)
        paparazzi.snapshot {
            CarTheme(night = true, theme = CarThemes.byId("color_flow").withAccent(CarAccents.byId("blue"))) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.verticalScroll(rememberScrollState()).padding(32.dp, 24.dp)) { CarInfoEditor(CarInfo.DEFAULT, adapter = false, 76.dp) {} }
                }
            }
        }
    }

    private fun shot(sent: CarData.State, row: Boolean = true, folded: Boolean = false, infos: List<CarInfo> = CarInfo.DEFAULT, others: List<DashItem> = listOf(DashCard.WEATHER, DashCard.CALENDAR),
        theme: String = "color_flow", accent: String? = "blue", night: Boolean = true, foldOthers: Boolean = true, open: List<DashItem> = emptyList(), button: MinimizeButton = MinimizeButton.DEFAULT) {
        car.value = sent
        val state = MinimizeMockups.state().apply {
            this.night = night
            this.theme = CarThemes.byId(theme).withAccent(CarAccents.byId(accent))
            layout = if (row) CarLayout.FLOATING_ROW else CarLayout.FLOATING
            dashboardCards = listOf(DashCard.VEHICLE) + others
            minimizedCards = (others.filter { foldOthers && it !in open }.map { it.id } + listOfNotNull(DashCard.VEHICLE.id.takeIf { folded })).toSet()
            carInfo = infos
            minimizeButton = button
        }
        paparazzi.snapshot {
            CarTheme(night = night, theme = state.theme) {
                CarShell(state, MinimizeMockups.Companion.Still, appContent = { _, m -> Town(night, m) }, navMap = { _, m -> Town(night, m) })
            }
        }
    }

    private fun <T> timed(value: T) = CarData.Timed(value, System.currentTimeMillis())

    @Suppress("UNCHECKED_CAST")
    private val car = CarData.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(CarData) as MutableStateFlow<CarData.State>
}
