package net.prototux.aare.ui.car

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.Canvas as Drawing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as Tone
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.media.DefaultMediaHub
import net.prototux.aare.media.NowPlayingView
import net.prototux.aare.media.Pill
import net.prototux.aare.media.PlaybackInfo
import net.prototux.aare.media.PlaybackSource
import net.prototux.aare.media.QueueEntry
import net.prototux.aare.media.SongRating
import net.prototux.aare.media.SourceState
import net.prototux.aare.ui.theme.CarAccents
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.withAccent
import net.prototux.aare.ui.theme.withOnePane
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Pages and messages over the glass, and what a phone app does to it: on the F-150 Lightning's screen and a wide one. */
@RunWith(Parameterized::class)
class CarPagesMockups(private val screen: String) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}") fun screens() = listOf("tall", "wide")
    }

    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = if (screen == "tall") DeviceConfig.PIXEL_5.copy(screenWidth = 1802, screenHeight = 1868, xdpi = 320, ydpi = 320, density = Density.XHIGH, orientation = ScreenOrientation.PORTRAIT, softButtons = false)
            else DeviceConfig.PIXEL_5.copy(screenWidth = 1920, screenHeight = 1080, density = Density.HIGH, orientation = ScreenOrientation.LANDSCAPE, softButtons = false),
        theme = "android:Theme.Material.NoActionBar",
        maxPercentDifference = 0.1,
        useDeviceResolution = true,
    )

    @Test fun column() = shot()
    @Test fun columnFolded() = shot(folded = ALL)
    @Test fun row() = shot(layout = CarLayout.FLOATING_ROW, folded = setOf("weather"))
    @Test fun rowFolded() = shot(layout = CarLayout.FLOATING_ROW, folded = ALL)
    @Test fun noMap() = shot { launchedMapOnDashboard = false }
    @Test fun noMapFrost() = shot { launchedMapOnDashboard = false; theme = CarThemes.byId("clear_frost").withAccent(CarAccents.byId(null)) }
    @Test fun noMapGradient() = shot(layout = CarLayout.FLOATING_ROW, folded = ALL - "weather") { launchedMapOnDashboard = false; theme = CarThemes.byId("clear_gradient").withAccent(CarAccents.byId(null)) }
    @Test fun noMapApart() = shot { launchedMapOnDashboard = false; theme = CarThemes.byId("color_flow").withAccent(CarAccents.byId(null)).withOnePane(false) }
    @Test fun nowPlaying() = shot(page = "music", app = { Music(it) })
    @Test fun phoneApp() = shot(page = "video", folded = ALL - "weather", app = { VideoApp(it) })
    @Test fun message() = shot { notices += message("sam", "Sam", "Running ten minutes late, can you order for me? A flat white, and one of those cinnamon rolls", 0) }
    @Test fun notifications() = shot(page = "notifications") { messages() }
    @Test fun panel() = shot(layout = CarLayout.FLOATING_ROW, folded = setOf("weather")) { messages(); unseen = 3; panelOpen = true }
    @Test fun panelNotifications() = shot(layout = CarLayout.FLOATING_ROW, folded = setOf("weather")) { messages(); panelOpen = true; panelTab = PanelTab.NOTIFICATIONS }
    @Test fun panelNoNotifications() = shot(layout = CarLayout.FLOATING_ROW, folded = setOf("weather")) { panelOpen = true; panelTab = PanelTab.NOTIFICATIONS }
    @Test fun panelQuiet() = shot(layout = CarLayout.FLOATING_ROW, folded = setOf("weather")) { panelOpen = true }
    @Test fun panelAuto() = shot(layout = CarLayout.FLOATING_ROW, folded = setOf("weather")) { messages(); panelOpen = true; theme = CarThemes.byId("android_auto").withAccent(CarAccents.byId(null)) }
    @Test fun panelFrost() = shot(layout = CarLayout.FLOATING_ROW, folded = setOf("weather")) { messages(); panelOpen = true; theme = CarThemes.byId("clear_frost").withAccent(CarAccents.byId(null)) }
    @Test fun panelChoice() = shot(layout = CarLayout.FLOATING_ROW, folded = setOf("weather"), choosing = true) { panelOpen = true }

    /** Up from the bar and down again, and from one tab to the other: nothing is seen through the panel, and nothing lies on the bar. */
    @Test fun panelMoves() = panelFilm({ }, { panelOpen = true }, { panelOpen = false })
    @Test fun panelTabMoves() = panelFilm({ messages(); unseen = 3; panelOpen = true }, { panelTab = PanelTab.NOTIFICATIONS }, { panelTab = PanelTab.CONTROLS })

    private fun CarUiState.messages() {
        history += message("sam", "Sam", "Running ten minutes late, can you order for me? A flat white, and one of those cinnamon rolls", 2)
        history += message("mia", "Mia Keller", "The parcel is at the neighbours'", 14)
        history += message("climbing", "Climbing group", "Leo: who drives on Saturday?", 47)
    }

    private fun shot(layout: CarLayout = CarLayout.FLOATING, folded: Set<String> = emptySet(), page: String? = null, app: (@Composable (Modifier) -> Unit)? = null, choosing: Boolean = false, more: CarUiState.() -> Unit = { }) {
        val state = state(layout, folded, page).apply(more)
        paparazzi.snapshot { Screen(state, app, choosing) }
    }

    /** Every picture of the panel from what it was [before] over the [first] change, and half a second later the [second] one. */
    private fun panelFilm(before: CarUiState.() -> Unit, first: CarUiState.() -> Unit, second: CarUiState.() -> Unit) {
        val state = state(CarLayout.FLOATING_ROW, setOf("weather"), null).apply(before)
        paparazzi.gif(ComposeView(paparazzi.context).apply {
            setContent {
                LaunchedEffect(Unit) { delay(100); state.first(); delay(500); state.second() }
                Screen(state)
            }
        }, end = 1_000, fps = 30)
    }

    private fun state(layout: CarLayout, folded: Set<String>, page: String?) = MinimizeMockups.state().apply {
        night = true
        theme = CarThemes.byId("color_flow").withAccent(CarAccents.byId(null))
        this.layout = layout
        minimizeButton = MinimizeButton.HANDLE
        minimizedCards = folded
        apps += CarAppEntry("video", "mock.video", "Video", Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), CarAppKind.STANDALONE)
        apps += CarAppEntry("notifications", "mock.notifications", "Notifications", Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), CarAppKind.NOTIFICATIONS)
        nowPlaying = nowPlaying!!.let { NowPlaying(it.appId, "Night Drive", "The Synthwaves", COVER, true, 95_000, 240_000, 0) }
        if (page == "video") { sharesScreen = true; sharingAppId = page }
        if (page != null) screen = CarScreen.App(page)
    }

    @Composable
    private fun Screen(state: CarUiState, app: (@Composable (Modifier) -> Unit)? = null, choosing: Boolean = false) {
        CompositionLocalProvider(LocalContext provides BarMockups.Charged(LocalContext.current, 64, false)) { CarTheme(night = true, theme = state.theme) {
            val actions = MinimizeMockups.Companion.Still
            CarShell(state, actions, appContent = { _, m -> if (app != null) app(m) else NotificationsPage(state, m) },
                navMap = { _, m -> Town(true, m) }, appOnCard = { a, m -> if (a.isNavigation) Town(true, m) else VideoApp(m) },
                overlay = { m -> ControlPanel(state, m) { if (choosing) Choice(it) else PanelContent(state, actions, panelTiles(), it) { } } })
        } }
    }
}

private val ALL = setOf("weather", "calendar", "media")

/** A sun over the sea, with lines and a shape to see whether they are sharp. */
private val COVER: Bitmap by lazy {
    Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).also {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(it).apply {
            drawRect(0f, 0f, 512f, 330f, paint.apply { shader = LinearGradient(0f, 0f, 0f, 330f, 0xFF2B1055.toInt(), 0xFFFF7E5F.toInt(), Shader.TileMode.CLAMP) })
            drawCircle(256f, 250f, 110f, paint.apply { shader = RadialGradient(256f, 210f, 170f, 0xFFFFE29A.toInt(), 0xFFFF5F6D.toInt(), Shader.TileMode.CLAMP) })
            drawRect(0f, 330f, 512f, 512f, paint.apply { shader = LinearGradient(0f, 330f, 0f, 512f, 0xFF3A1C71.toInt(), 0xFF0B1030.toInt(), Shader.TileMode.CLAMP) })
            paint.shader = null
            for (i in 0..7) drawRect(150f + i * 9, 344f + i * 20, 362f - i * 9, 351f + i * 20, paint.apply { color = Color.argb(220 - i * 22, 255, 170, 120) })
            drawText("NIGHT DRIVE", 256f, 80f, paint.apply { color = Color.WHITE; textSize = 46f; textAlign = Paint.Align.CENTER; letterSpacing = 0.18f })
        }
    }
}

private fun face(name: String): Bitmap = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888).also {
    Canvas(it).apply {
        drawColor(listOf(0xFF00897B, 0xFF8E24AA, 0xFFF4511E)[name.length % 3].toInt())
        drawText(name.take(1), 56f, 76f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 58f; textAlign = Paint.Align.CENTER })
    }
}

private fun message(key: String, from: String, text: String, minutesAgo: Int) = CarNotice(key, from, text, face(from),
    listOf(NoticeAction("Read aloud", Icons.Rounded.RecordVoiceOver) { }, NoticeAction("Mark as read", Icons.Rounded.DoneAll) { }),
    timeMs = System.currentTimeMillis() - minutesAgo * 60_000L, message = true)

/** The control panel's usual buttons and a home's action, in an electric car whose battery is being warmed. */
@Composable
internal fun panelTiles(): List<PanelTile> = PanelButton.DEFAULT.map { b ->
    val on = when (b) {
        PanelButton.WARM_UP, PanelButton.RINGER, PanelButton.BANNERS -> true
        PanelButton.DO_NOT_DISTURB, PanelButton.READ_ALOUD -> false
        else -> null
    }
    PanelTile(b.id, stringResource(b.label), b.icon, on, when (b) { PanelButton.WARM_UP -> "8°"; PanelButton.COLORS -> stringResource(R.string.setup_choice_colors_auto); else -> null }) { }
} + PanelTile(HOME_BUTTON + "garage", "Garage door", Icons.Rounded.Home) { }

/** The panel while its buttons are chosen. */
@Composable
private fun Choice(modifier: Modifier) = Column(modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
    val home = listOf(HomeButton("garage", "Garage door", confirm = true, onCard = true, running = false))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.panel_edit), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        Pill(stringResource(R.string.dash_layout_done), selected = false, single = true, onClick = { })
    }
    PanelButtonsEditor(panelOrder(null, home), home, LocalCarDimens.current.touchTarget, { null }) { }
}

/** The player's page with a track of its own. */
@Composable
private fun Music(modifier: Modifier) = Column(modifier.background(MaterialTheme.colorScheme.background)) {
    val context = LocalContext.current
    val hub = remember { hubOf(Settings(context)) }
    Row(Modifier.fillMaxWidth().height(92.dp).padding(horizontal = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(32.dp))
        Text("Music", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
    }
    val info = PlaybackInfo("mock.music", "Night Drive (Extended Version)", "The Synthwaves", "Neon Coast", COVER, false, 95_000, 240_000, 0)
    val state = SourceState(info, canPrevious = true, canNext = true, canSeek = true, queue = listOf(QueueEntry(1, "Night Drive", "The Synthwaves", true)))
    NowPlayingView(hub, Track(state), state, driving = true) { }
}

/** The page asks its hub for settings alone; a whole one needs the phone's media sessions, which there are none of here. */
private fun hubOf(settings: Settings): DefaultMediaHub {
    val unsafe = Class.forName("sun.misc.Unsafe").run { getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) to getMethod("allocateInstance", Class::class.java) }
    val hub = unsafe.second.invoke(unsafe.first, DefaultMediaHub::class.java) as DefaultMediaHub
    fun set(field: String, value: Any) = DefaultMediaHub::class.java.getDeclaredField(field).apply { isAccessible = true }.set(hub, value)
    set("settings", settings)
    set("visualSettings\$delegate", mutableIntStateOf(0))
    set("visualFullScreen\$delegate", mutableStateOf(false))
    return hub
}

private class Track(now: SourceState) : PlaybackSource {
    override val key = "mock"
    override val packageName = "mock.music"
    override val isConnection = false
    override val state = MutableStateFlow(now)
    override fun playPause() = Unit
    override fun pause() = Unit
    override fun next() = Unit
    override fun previous() = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun skipTo(entry: QueueEntry) = Unit
    override fun rate(rating: SongRating) = Unit
}

/** A navigation app's map: a town that doesn't exist, with streets, a park, a river and a route. */
@Composable
internal fun Town(night: Boolean, modifier: Modifier) {
    fun tone(dark: Long, light: Long) = if (night) dark else light
    val words = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tone(0xFFDDE3EA, 0xFF3C4043).toInt(); typeface = android.graphics.Typeface.DEFAULT_BOLD } }
    Drawing(modifier.background(Tone(tone(0xFF252C38, 0xFFE8EAED))).clipToBounds()) {
        val u = 1.dp.toPx() * 1.25f
        fun line(color: Long, wide: Float, vararg points: Pair<Int, Int>) = drawPath(Path().apply {
            points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * u, y * u) else lineTo(x * u, y * u) }
        }, Tone(color), style = Stroke(wide * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(Path().apply { moveTo(430 * u, 60 * u); lineTo(720 * u, 20 * u); lineTo(1100 * u, 90 * u); lineTo(1100 * u, 250 * u); lineTo(600 * u, 200 * u); close() }, Tone(tone(0xFF16472F, 0xFFBFE3C4)))
        line(tone(0xFF1F4B8E, 0xFF9CC9F5), 16f, -20 to 210, 120 to 180, 260 to 250, 420 to 330, 640 to 300, 1100 to 380)
        val streets = tone(0xFF43566D, 0xFFFFFFFF)
        for (y in intArrayOf(40, 120, 300, 390, 470, 560, 650, 740)) line(streets, if (y == 390) 9f else 4f, -20 to y + 30, 200 to y + 8, 520 to y, 1100 to y - 34)
        for (x in intArrayOf(60, 170, 300, 520, 640, 760, 880, 1000)) line(streets, if (x == 520) 9f else 4f, x to -20, x + 14 to 300, x + 40 to 900)
        line(tone(0xFFB9A02B, 0xFF4285F4), 12f, 352 to 900, 356 to 560, 330 to 440, 420 to 360, 610 to 345, 1100 to 318)
        words.textSize = 13 * u
        for ((name, at) in listOf("Lindenweg" to (70 to 132), "Aarstrasse" to (210 to 402), "Mühlegasse" to (366 to 480), "Seeblick" to (590 to 566), "Bahnhofplatz" to (90 to 566), "Kirchweg" to (560 to 128), "Hafenstrasse" to (500 to 660)))
            drawContext.canvas.nativeCanvas.drawText(name, at.first * u, at.second * u, words)
        val car = Offset(355 * u, 590 * u)
        drawCircle(Tone(0x3333CCFF), 44 * u, car)
        drawPath(Path().apply { moveTo(car.x, car.y - 17 * u); lineTo(car.x + 13 * u, car.y + 14 * u); lineTo(car.x, car.y + 7 * u); lineTo(car.x - 13 * u, car.y + 14 * u); close() }, Tone(tone(0xFFFFFFFF, 0xFF1A56C4)))
    }
}

/** A phone app with films in two columns and its buttons along the lower edge. */
@Composable
private fun VideoApp(modifier: Modifier) = Column(modifier.background(Tone(0xFF0F0F0F))) {
    val films = listOf(0xFF0B486B to 0xFFF56217, 0xFF134E5E to 0xFF71B280, 0xFF41295A to 0xFF2F0743, 0xFF870000 to 0xFF190A05)
    Column(Modifier.weight(1f).padding(horizontal = 16.dp).padding(top = 16.dp).clipToBounds(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        films.chunked(2).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                line.forEach { (a, b) -> Box(Modifier.weight(1f).aspectRatio(16f / 9).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Tone(a), Tone(b))))) }
            }
        }
    }
    Row(Modifier.fillMaxWidth().background(Tone(0xFF0F0F0F)).padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceAround) {
        for (icon in listOf(Icons.Rounded.Home, Icons.Rounded.PlayCircle, Icons.Rounded.AddCircleOutline, Icons.Rounded.Person)) Icon(icon, null, Modifier.size(28.dp), tint = Tone.White)
    }
}
