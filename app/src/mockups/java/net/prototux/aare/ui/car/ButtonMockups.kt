package net.prototux.aare.ui.car

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.text.SpannableString
import androidx.car.app.OnDoneCallback
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.IconCompat
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import net.prototux.aare.host.templates.CarKeyboard
import net.prototux.aare.host.templates.CarTextField
import net.prototux.aare.host.templates.KeyboardMode
import net.prototux.aare.host.templates.KeyboardSink
import net.prototux.aare.host.templates.RenderTemplate
import net.prototux.aare.host.templates.TemplateHost
import net.prototux.aare.media.CircleButton
import net.prototux.aare.media.Pill
import net.prototux.aare.ui.car.obd.ObdButton
import net.prototux.aare.ui.theme.CarAccents
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.carBackdrop
import net.prototux.aare.ui.theme.withAccent
import org.junit.Rule
import org.junit.Test

/** Every kind of button there is, in a theme with buttons of its own (Color flow) and in one without. */
class ButtonMockups {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1802, screenHeight = 1868, xdpi = 320, ydpi = 320, density = Density.XHIGH,
            orientation = ScreenOrientation.LANDSCAPE, softButtons = false),
        theme = "android:Theme.Material.NoActionBar",
    )

    @Test fun flowKinds() = shot { Kinds() }
    @Test fun flowKindsRed() = shot(accent = "red") { Kinds() }
    @Test fun frostKinds() = shot("clear_frost") { Kinds() }
    @Test fun aareKinds() = shot("aare") { Kinds() }
    @Test fun flowMap() = shot { Map() }
    @Test fun frostMap() = shot("clear_frost") { Map() }
    @Test fun flowMessage() = shot { RenderTemplate(message(), Host, Modifier.fillMaxSize()) }
    @Test fun frostMessage() = shot("clear_frost") { RenderTemplate(message(), Host, Modifier.fillMaxSize()) }
    @Test fun flowNotifications() = shot { NotificationsScreen(notified(), MinimizeMockups.Companion.Still, panelTiles(), Modifier.fillMaxSize()) { } }

    private fun shot(theme: String = "color_flow", accent: String? = null, content: @Composable () -> Unit) = paparazzi.snapshot {
        CarTheme(night = true, theme = CarThemes.byId(theme).withAccent(CarAccents.byId(accent))) {
            Surface(Modifier.fillMaxSize().carBackdrop(), color = MaterialTheme.colorScheme.background, content = content)
        }
    }

    @Composable
    private fun Kinds() = Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val gap = Arrangement.spacedBy(10.dp)
        Row(horizontalArrangement = gap) { listOf("Off", "Over map: side", "Over map: bottom", "Мапа збоку").forEachIndexed { i, t -> Pill(t, selected = i == 1, onClick = {}) } }
        Row(horizontalArrangement = gap) {
            Pill("Read aloud", selected = true, onClick = {}, icon = Icons.Rounded.RecordVoiceOver)
            Pill("Sound", selected = false, onClick = {}, icon = Icons.Rounded.GraphicEq)
            Pill("Clear all", selected = false, single = true, onClick = {})
        }
        Row(horizontalArrangement = gap, verticalAlignment = Alignment.CenterVertically) {
            CircleButton(Icons.AutoMirrored.Rounded.ArrowBack, "", {})
            CircleButton(Icons.Rounded.SkipPrevious, "", {})
            CircleButton(Icons.Rounded.Pause, "", {}, filled = true)
            CircleButton(Icons.Rounded.SkipNext, "", {})
            CircleButton(Icons.Rounded.Remove, "", {}, enabled = false)
            CircleButton(Icons.Rounded.Add, "", {})
            MicButton(listening = false) {}
            MicButton(listening = true) {}
            MicButton(listening = true, stop = true) {}
        }
        Row(horizontalArrangement = gap, verticalAlignment = Alignment.CenterVertically) {
            ObdButton("Arm", primary = true) {}
            ObdButton("Reset") {}
            Switch(true, {})
            Switch(false, {})
            Text("Text beside", style = MaterialTheme.typography.titleMedium)
        }
        CarTextField("Pizza", "Search", editing = true, onFocus = {}, onClear = {}, Modifier.fillMaxWidth())
        Spacer(Modifier.weight(1f))
        val sink = object : KeyboardSink {
            override fun type(text: String) = Unit
            override fun backspace() = Unit
            override fun submit() = Unit
            override fun hide() = Unit
        }
        CarKeyboard(KeyboardMode.Text, sink, Icons.Rounded.Search)
    }

    @Composable
    private fun Map() {
        RenderTemplate(
            NavigationTemplate.Builder()
                .setActionStrip(ActionStrip.Builder().addAction(action(null, glyph("S"))).addAction(action("Stop", null)).build())
                .setMapActionStrip(ActionStrip.Builder().addAction(action(null, glyph("+"))).addAction(action(null, glyph("−", CarColor.GREEN))).addAction(action(null, glyph("W", CarColor.createCustom(-1, -1)))).build())
                .build(),
            Host, Modifier.fillMaxSize(),
        )
    }

    private fun message(): Template = MessageTemplate.Builder("A faster route is there: 12 min less.").setTitle("New route").setHeaderAction(Action.BACK)
        .addAction(Action.Builder().setTitle("Take it").setFlags(Action.FLAG_PRIMARY).setOnClickListener {}.build())
        .addAction(Action.Builder().setTitle(SpannableString("Not now")).setOnClickListener {}.build())
        .setActionStrip(ActionStrip.Builder().addAction(action("Settings", null)).build()).build()

    private fun action(title: String?, icon: CarIcon?) = Action.Builder().apply { title?.let(::setTitle); icon?.let(::setIcon) }.setOnClickListener {}.build()

    /** An app's own drawing: white, as they make them for a dark screen. */
    private fun glyph(letter: String, tint: CarColor? = null): CarIcon {
        val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        Canvas(b).drawText(letter.take(1), 48f, 74f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; textSize = 76f; textAlign = Paint.Align.CENTER })
        return CarIcon.Builder(IconCompat.createWithBitmap(b)).apply { tint?.let(::setTint) }.build()
    }

    private fun notified() = MinimizeMockups.state().apply {
        history += CarNotice("1", "Sam", "Running ten minutes late", null, listOf(NoticeAction("Read aloud", Icons.Rounded.RecordVoiceOver) {}, NoticeAction("Mark as read", Icons.Rounded.DoneAll) {}))
        history += CarNotice("2", "Calendar", "Dentist at 8:30", null)
    }

    private object Host : TemplateHost {
        override val driving = false
        override val night = true
        override val appLabel = "Maps"
        override fun contentLimit(type: Int) = 6
        override val done = object : OnDoneCallback {}
        override fun back() = Unit
        override fun loadIcon(icon: CarIcon, sizePx: Int): ImageBitmap? = icon.icon?.bitmap?.asImageBitmap()
        override fun showParkedOnlyMessage() = Unit
        @Composable override fun MapSurface(modifier: Modifier) = MapStandIn(false, modifier)
        override fun setVisibleArea(left: Int, top: Int, right: Int, bottom: Int) = Unit
        override fun setStableArea(left: Int, top: Int, right: Int, bottom: Int) = Unit
        override fun mapScroll(dx: Float, dy: Float) = Unit
        override fun mapFling(vx: Float, vy: Float) = Unit
        override fun mapScale(focusX: Float, focusY: Float, factor: Float) = Unit
        override fun mapClick(x: Float, y: Float) = Unit
    }
}
