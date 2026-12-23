package net.prototux.aare.ui.car

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import net.prototux.aare.ui.theme.CarAccents
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.withAccent
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** A phone app with the map and the cards: big, on a card, and with the screen to itself. On the F-150 Lightning's screen and a wide one. */
@RunWith(Parameterized::class)
class SharedScreenMockups(private val screen: String) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}") fun screens() = listOf("tall", "wide")
    }

    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = if (screen == "tall") DeviceConfig.PIXEL_5.copy(screenWidth = 1042, screenHeight = 1080, density = Density.create(185), orientation = ScreenOrientation.PORTRAIT, softButtons = false)
            else DeviceConfig.PIXEL_5.copy(screenWidth = 1280, screenHeight = 720, density = Density.MEDIUM, orientation = ScreenOrientation.LANDSCAPE, softButtons = false),
        maxPercentDifference = 0.1,
    )

    @Test fun videoOnCard() = shot(shares = true, big = false)
    @Test fun videoOnCardRow() = shot(shares = true, big = false, layout = CarLayout.FLOATING_ROW)
    @Test fun videoBig() = shot(shares = true, big = true)
    @Test fun videoBigCorners() = shot(shares = true, big = true, theme = "aare")
    @Test fun videoOnCardCorners() = shot(shares = true, big = false, theme = "aare")
    @Test fun videoBigFolded() = shot(shares = true, big = true, folded = setOf("calendar"))
    @Test fun videoBigTwoFolded() = shot(shares = true, big = true, folded = setOf("calendar", "weather"))
    @Test fun videoWholeScreen() = shot(shares = false, big = true)

    private fun shot(shares: Boolean, big: Boolean, layout: CarLayout = CarLayout.FLOATING, theme: String = "color_flow", folded: Set<String> = emptySet()) {
        val video = CarAppEntry("video", "mock.video", "Video", Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888), CarAppKind.STANDALONE)
        val state = MinimizeMockups.state().apply {
            night = true
            this.theme = CarThemes.byId(theme).withAccent(CarAccents.byId(null))
            this.layout = layout
            apps += video
            sharesScreen = shares
            minimizedCards = folded
            sharingAppId = video.id
            screen = if (big) CarScreen.App(video.id) else CarScreen.Dashboard
        }
        paparazzi.snapshot {
            CarTheme(night = true, theme = state.theme) {
                CarShell(state, MinimizeMockups.Companion.Still, appContent = { _, m -> Film(m) }, navMap = { _, m -> MapStandIn(false, m) }, appOnCard = { app, m -> if (app.isNavigation) MapStandIn(false, m) else Film(m) })
            }
        }
    }
}

/** A film in a player: 16:9, black around it, with the player's line at its lower edge. */
@Composable
private fun Film(modifier: Modifier) = Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).background(Brush.linearGradient(listOf(Color(0xFF0B486B), Color(0xFFF56217)))), contentAlignment = Alignment.BottomStart) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.4f)))
        Box(Modifier.fillMaxWidth(0.4f).height(3.dp).background(Color.Red))
    }
}
