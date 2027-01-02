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

    /** The newer cards: the trip, a clock, the phone, the speed, car health and the OBD card. */
    private val newCards = DashNode.Split(
        SplitAxis.HORIZONTAL,
        listOf(
            DashNode.Split(SplitAxis.VERTICAL, listOf(DashNode.Leaf("trip", "trip"), DashNode.Leaf("car", "car")), listOf(0.65f, 0.35f)),
            DashNode.Split(SplitAxis.VERTICAL, listOf(DashNode.Leaf("clock", "clock"), DashNode.Leaf("phone", "phone")), listOf(0.5f, 0.5f)),
            DashNode.Split(SplitAxis.VERTICAL, listOf(DashNode.Leaf("speed", "speed"), DashNode.Leaf("vehicle", "vehicle")), listOf(0.45f, 0.55f)),
            DashNode.Leaf("queue", "queue"),
        ),
        listOf(0.32f, 0.22f, 0.22f, 0.24f),
    )

    @Test fun cards() = shot(layout = newCards, guide = true)
    /** The user's "Layout 1" corner: a short, wide trip card beside the speed, the map below. */
    @Test fun tripSmall() = shot(layout = DashNode.Split(
        SplitAxis.HORIZONTAL,
        listOf(
            DashNode.Split(SplitAxis.VERTICAL, listOf(
                DashNode.Split(SplitAxis.HORIZONTAL, listOf(DashNode.Leaf("trip", "trip"), DashNode.Leaf("speed", "speed")), listOf(0.667f, 0.333f)),
                DashNode.Leaf("map", "map"),
            ), listOf(0.268f, 0.732f)),
            DashNode.Leaf("media", "media"),
            DashNode.Leaf("queue", "queue"),
        ),
        listOf(0.277f, 0.5f, 0.223f),
    ), guide = true)
    /** The phone card set to shrink when empty, between calls: one line, the clock above takes the space. */
    @Test fun phoneShrunk() = shot(layout = setHideWhenEmpty(newCards, "phone", true), guide = true)
    /** The user's car-test layout ("test 1"): fourteen cards, several of them narrow. */
    @Test fun demo() = shot(layout = DashLayoutStore.fromJson(DEMO).forHeadUnit(car).activeLayout!!.root, guide = true)
    @Test fun crowded() = shot(layout = DashLayoutStore.fromJson(CROWDED).forHeadUnit(car).activeLayout!!.root, guide = true)
    @Test fun automatic() = shot()
    /** The quick switch: a layout is saved and the picker is open (Home on the dashboard). */
    @Test fun quickSwitch() = shot(layout = musicFirst, picker = true)
    @Test fun saved() = shot(layout = musicFirst)
    @Test fun editorAutomatic() = shot(editing = true)
    @Test fun editorSaved() = shot(layout = musicFirst, editing = true)
    /** Corners: the layout's at 6 dp, the speed and clock cards Round (a circle, a pill). */
    @Test fun corners() = shot(layout = setLeafCorner(setLeafCorner(newCards, "speed", DASH_CORNER_ROUND), "clock", DASH_CORNER_ROUND), corner = 6, guide = true)
    /** A row of round cards on top (a pill turn card, clock, weather, speed) over music and the queue. */
    @Test fun roundTop() = shot(layout = listOf("trip", "clock", "weather", "speed").fold(roundTopLayout as DashNode) { l, id -> setLeafCorner(l, id, DASH_CORNER_ROUND) }, corner = 6, guide = true)
    private val roundTopLayout = DashNode.Split(SplitAxis.VERTICAL, listOf(
        DashNode.Split(SplitAxis.HORIZONTAL, listOf(DashNode.Leaf("trip", "trip"), DashNode.Leaf("clock", "clock"),
            DashNode.Leaf("weather", "weather"), DashNode.Leaf("speed", "speed")), listOf(0.36f, 0.24f, 0.2f, 0.2f)),
        DashNode.Split(SplitAxis.HORIZONTAL, listOf(DashNode.Leaf("media", "media"), DashNode.Leaf("queue", "queue")), listOf(0.6f, 0.4f)),
    ), listOf(0.28f, 0.72f))
    @Test fun editorCorners() = shot(layout = setLeafCorner(newCards, "speed", DASH_CORNER_ROUND), corner = 6, editing = true)

    /** The editor's dialogs: a card pressed, the layout's name, the Layout button. */
    @Test fun editorCardDialog() = shot(layout = setLeafCorner(newCards, "speed", DASH_CORNER_ROUND), corner = 6, editing = true, mode = EditMode.Card("queue"))
    @Test fun editorLayoutsDialog() = shot(layout = musicFirst, editing = true, mode = EditMode.Layouts)
    @Test fun editorSettingsDialog() = shot(layout = musicFirst, editing = true, mode = EditMode.Settings)

    private fun shot(layout: DashNode? = null, editing: Boolean = false, guide: Boolean = false, picker: Boolean = false, corner: Int? = null, mode: EditMode = EditMode.None) {
        editorStartMode = mode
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
            mediaQueue = listOf("Night Drive" to "The Synthwaves", "Neon Rain" to "The Synthwaves", "Overdrive" to "Midnight Run",
                "Coastline" to "Midnight Run", "Afterglow" to "Lumen").mapIndexed { i, (t, a) -> QueueTrack(i.toLong(), t, a, current = i == 0) }
            weather = Weather(18, "°C", 1, day = false)
            nextEvents = listOf(NextEvent("Coffee with Sam", startMs = System.currentTimeMillis() + 45 * 60_000, allDay = false, location = "Bern"))
            dashboardCards = DashCard.DEFAULT + DashCard.WEATHER
            if (layout != null) { dashLayouts = DashLayoutStore().saveLayout(car, NamedDashLayout("l1", "Music first", layout, cornerDp = corner)); dashboardCustom = true }
            editingLayout = editing
            layoutPickerOpen = picker
            if (guide) trip = androidx.car.app.navigation.model.Trip.Builder()
                .addStep(
                    androidx.car.app.navigation.model.Step.Builder("Turn right onto Main St")
                        .setManeuver(androidx.car.app.navigation.model.Maneuver.Builder(androidx.car.app.navigation.model.Maneuver.TYPE_TURN_NORMAL_RIGHT).build())
                        .setRoad("Main St").build(),
                    androidx.car.app.navigation.model.TravelEstimate.Builder(androidx.car.app.model.Distance.create(500.0, androidx.car.app.model.Distance.UNIT_FEET),
                        androidx.car.app.model.DateTimeWithZone.create(System.currentTimeMillis() + 60_000, java.util.TimeZone.getDefault())).build(),
                )
                .addDestination(
                    androidx.car.app.navigation.model.Destination.Builder().setName("Home").build(),
                    androidx.car.app.navigation.model.TravelEstimate.Builder(androidx.car.app.model.Distance.create(12.4, androidx.car.app.model.Distance.UNIT_MILES_P1),
                        androidx.car.app.model.DateTimeWithZone.create(System.currentTimeMillis() + 23 * 60_000, java.util.TimeZone.getDefault()))
                        .setRemainingTimeSeconds(23 * 60L).build(),
                )
                .build()
        }
        paparazzi.snapshot {
            CarTheme(night = true, theme = state.theme) {
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalDashCardHooks provides DashCardHooks(),
                ) { CarShell(state, NoActions, appContent = { _, m -> MapStandIn(true, m) }, navMap = { _, m -> MapStandIn(true, m) }) }
            }
        }
    }

    private val DEMO = """{"v":1,"hus":[{"hu":"Mazda","w":1700,"h":640,"layouts":[{"id":"demo","name":"Demo!","root":{"t":"h","w":[0.24,0.26,0.15,0.18,0.17],"c":[{"t":"v","w":[0.6,0.4],"c":[{"t":"l","id":"map","c":"map"},{"t":"l","id":"trip","c":"trip"}]},{"t":"v","w":[0.55,0.45],"c":[{"t":"l","id":"media","c":"media"},{"t":"h","w":[0.45,0.55],"c":[{"t":"l","id":"car","c":"car"},{"t":"l","id":"home","c":"home"}]}]},{"t":"l","id":"queue","c":"queue"},{"t":"v","w":[0.28,0.4,0.32],"c":[{"t":"l","id":"clock","c":"clock"},{"t":"l","id":"calendar","c":"calendar"},{"t":"l","id":"notification","c":"notification"}]},{"t":"v","w":[0.22,0.26,0.22,0.3],"c":[{"t":"l","id":"weather","c":"weather"},{"t":"l","id":"phone","c":"phone"},{"t":"l","id":"speed","c":"speed"},{"t":"l","id":"vehicle","c":"vehicle"}]}]}}],"active":"demo"}]}"""
    private val CROWDED = """{"v":1,"hus":[{"hu":"Mazda","w":1700,"h":640,"layouts":[{"id":"l1","name":"test 1","root":{"t":"h","w":[0.33333,0.14389,0.27278,0.25],"c":[{"t":"v","w":[0.5,0.5],"c":[{"t":"l","id":"map","c":"map"},{"t":"l","id":"car","c":"car"}]},{"t":"v","w":[0.5,0.5],"c":[{"t":"l","id":"trip","c":"trip"},{"t":"l","id":"vehicle","c":"vehicle"}]},{"t":"v","w":[0.71192,0.28808],"c":[{"t":"h","w":[0.5,0.5],"c":[{"t":"l","id":"media","c":"media"},{"t":"l","id":"queue","c":"queue"}]},{"t":"h","w":[0.5,0.5],"c":[{"t":"l","id":"map-2","c":"home"},{"t":"l","id":"clock-2","c":"clock"}]}]},{"t":"v","w":[0.27298,0.72702],"c":[{"t":"h","w":[0.56556,0.43444],"c":[{"t":"l","id":"calendar","c":"weather"},{"t":"l","id":"clock","c":"clock"}]},{"t":"h","w":[0.5,0.5],"c":[{"t":"l","id":"calendar-2","c":"calendar"},{"t":"v","w":[0.53392,0.46608],"c":[{"t":"l","id":"phone","c":"phone"},{"t":"l","id":"speed","c":"speed"}]}]}]}]}}],"active":"l1"}]}"""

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
