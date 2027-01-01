package net.prototux.aare.ui.car

import android.content.res.Resources
import android.os.LocaleList
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import net.prototux.aare.host.templates.CarKeyboard
import net.prototux.aare.host.templates.CarTextField
import net.prototux.aare.host.templates.KeyboardMode
import net.prototux.aare.host.templates.KeyboardSink
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.OverMap
import org.junit.After
import org.junit.Rule
import org.junit.Test

/** The car's keyboard over an app that is searched, in the languages of the phone and on screens of every size. */
class KeyboardMockups {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = screen(1042, 1080, 185))
    /** The languages from before: the next class of mockups may run in this process too. */
    private var before: LocaleList? = null

    @After fun restore() { before?.let(::languages) }

    @Test fun english() = shot("en,uk", "Coffee")
    @Test fun ukrainian() = shot("uk,en", "Кава")
    @Test fun german() = shot("de,en", "Bäckerei", "android_auto")
    @Test fun small() = shot("en,uk", "Coffee", size = screen(800, 480, 160))
    @Test fun wide() = shot("en,uk", "Coffee", size = screen(1920, 720, 160))
    @Test fun phoneNumber() = shot("en", "044 123", "android_auto", mode = KeyboardMode.Phone)

    private fun languages(list: LocaleList) = Resources.getSystem().configuration.setLocales(list)

    private fun shot(languages: String, typed: String, theme: String = "color_flow", mode: KeyboardMode = KeyboardMode.Text, size: DeviceConfig? = null) {
        size?.let { paparazzi.unsafeUpdateConfig(it) }
        before = Resources.getSystem().configuration.locales
        languages(LocaleList.forLanguageTags(languages))
        val state = MinimizeMockups.state().apply {
            night = true
            this.theme = CarThemes.byId(theme)
            layout = CarLayout.FLOATING_ROW
            screen = CarScreen.App("maps")
        }
        // A few frames: the bar knows after the first one that a page ends with buttons, and keeps its shade off them.
        paparazzi.gif(ComposeView(paparazzi.context).apply {
            setContent {
                CompositionLocalProvider(LocalContext provides BarMockups.Charged(LocalContext.current, 64, charging = true)) {
                    CarTheme(night = true, theme = state.theme) {
                        CarShell(state, MinimizeMockups.Companion.Still, navMap = { _, m -> Town(true, m) }, appContent = { _, m ->
                            Box(m) {
                                Town(true, Modifier.fillMaxSize())
                                Surface(Modifier.padding(16.dp).fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                                    CarTextField(typed, "", editing = true, onFocus = {}, onClear = {})
                                }
                                OverMap { CarKeyboard(mode, Nowhere, Icons.Rounded.Search, Modifier.align(Alignment.BottomCenter), floor = LocalMapRoom.current?.bottom ?: 0.dp) }
                            }
                        })
                    }
                }
            }
        }, end = 1_000, fps = 5)
    }

    private object Nowhere : KeyboardSink {
        override fun type(text: String) = Unit
        override fun backspace() = Unit
        override fun submit() = Unit
        override fun hide() = Unit
    }

    private fun screen(width: Int, height: Int, dpi: Int) = DeviceConfig.PIXEL_5.copy(screenWidth = width, screenHeight = height, density = Density.create(dpi),
        orientation = if (width > height) ScreenOrientation.LANDSCAPE else ScreenOrientation.PORTRAIT, softButtons = false)
}
