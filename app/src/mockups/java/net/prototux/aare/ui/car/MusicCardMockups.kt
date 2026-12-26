package net.prototux.aare.ui.car

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import net.prototux.aare.media.SongRating
import net.prototux.aare.ui.theme.CarAccents
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.withAccent
import org.junit.Rule
import org.junit.Test

/** The music card at the heights it gets beside the map on the F-150 Lightning, with a film's cover and long words, or a record's. */
class MusicCardMockups {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1042, screenHeight = 1080, density = Density.create(185), orientation = ScreenOrientation.PORTRAIT, softButtons = false),
        maxPercentDifference = 0.1,
    )

    @Test fun film() = shot(folded = setOf("calendar"))
    @Test fun record() = shot(folded = setOf("calendar"), film = false)
    @Test fun filmAlone() = shot(folded = setOf("calendar", "weather"))
    @Test fun recordAlone() = shot(folded = setOf("calendar", "weather"), film = false)
    @Test fun filmAllOpen() = shot(folded = emptySet())
    @Test fun nothing() = shot(folded = setOf("calendar"), playing = false)
    @Test fun filmApart() = shot(folded = setOf("calendar"), theme = "aare")
    @Test fun filmRow() = shot(folded = setOf("calendar"), layout = CarLayout.FLOATING_ROW)
    @Test fun rowRecord() = shot(folded = setOf("calendar", "weather"), film = false, layout = CarLayout.FLOATING_ROW)
    @Test fun rowLiked() = shot(folded = setOf("calendar", "weather"), film = false, layout = CarLayout.FLOATING_ROW, rating = SongRating.LIKED)
    @Test fun rowFilm() = shot(folded = setOf("calendar", "weather"), layout = CarLayout.FLOATING_ROW)
    @Test fun rowTwoOpen() = shot(folded = setOf("weather"), film = false, layout = CarLayout.FLOATING_ROW)
    @Test fun rowAllOpen() = shot(folded = emptySet(), film = false, layout = CarLayout.FLOATING_ROW)
    @Test fun rowNothing() = shot(folded = setOf("calendar", "weather"), playing = false, layout = CarLayout.FLOATING_ROW)
    @Test fun rowApart() = shot(folded = setOf("calendar", "weather"), film = false, theme = "aare", layout = CarLayout.FLOATING_ROW)
    @Test fun rowCorner() = shot(folded = setOf("calendar", "weather"), film = false, layout = CarLayout.FLOATING_ROW, button = MinimizeButton.CORNER)
    @Test fun rowTitle() = shot(folded = setOf("calendar", "weather"), film = false, layout = CarLayout.FLOATING_ROW, button = MinimizeButton.TITLE)

    private fun shot(folded: Set<String>, film: Boolean = true, playing: Boolean = true, theme: String = "color_flow", layout: CarLayout = CarLayout.FLOATING,
        rating: SongRating = SongRating.NONE, button: MinimizeButton = MinimizeButton.HANDLE) {
        val state = MinimizeMockups.state().apply {
            night = true
            this.theme = CarThemes.byId(theme).withAccent(CarAccents.byId(null))
            this.layout = layout
            minimizedCards = folded
            minimizeButton = button
            val np = nowPlaying!!
            nowPlaying = if (!playing) null else if (!film) NowPlaying(np.appId, np.title, np.subtitle, np.art, true, 95_000, 240_000, 0, rating)
                else NowPlaying(np.appId, "ТРАНСКОНТИНЕНТАЛЬНА. Що буде, якщо їхати три дні", "Подорожі", withoutBars(filmCover()), true, 95_000, 240_000, 0, rating)
        }
        paparazzi.snapshot {
            CarTheme(night = true, theme = state.theme) {
                CarShell(state, MinimizeMockups.Companion.Still, appContent = { _, m -> Town(true, m) }, navMap = { _, m -> Town(true, m) })
            }
        }
    }

    /** As YouTube has them: 4:3, the film between two black bars, with words up to its edges. */
    private fun filmCover(): Bitmap = Bitmap.createBitmap(480, 360, Bitmap.Config.ARGB_8888).also {
        Canvas(it).apply {
            drawColor(Color.BLACK)
            drawRect(0f, 45f, 480f, 315f, Paint().apply { shader = LinearGradient(0f, 45f, 480f, 315f, 0xFF0B486B.toInt(), 0xFFF56217.toInt(), Shader.TileMode.CLAMP) })
            drawText("9 000 KM", 14f, 130f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 84f; isFakeBoldText = true })
        }
    }
}
