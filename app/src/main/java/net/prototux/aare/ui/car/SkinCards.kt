package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import net.prototux.aare.ui.theme.GaugeLook
import net.prototux.aare.ui.theme.LocalCarSkin

/** One value as the theme's gauge draws it: [reading] on [scale], [digits] and [unit] as shown. */
internal class GaugeValue(val reading: Float?, val scale: GaugeScale, val digits: String, val unit: String)

/**
 * [v] under its [name] (null: none) as a dial, as blocks under the number, or, where the theme wants
 * no gauge or there is no room for one, as the number alone.
 */
@Composable
internal fun SkinGauge(v: GaugeValue, name: String?, modifier: Modifier = Modifier) {
    val look = LocalCarSkin.current.gauge
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        if (look == GaugeLook.NEEDLE && dialFits(maxWidth, maxHeight)) {
            NeedleDial(v.reading, v.scale, v.digits, listOfNotNull(name, v.unit).joinToString(", "), Modifier.fillMaxSize())
            return@BoxWithConstraints
        }
        val height = maxHeight
        val blocks = look == GaugeLook.BLOCKS && blocksFit(maxWidth, height)
        val size = min(height * if (blocks) 0.42f else 0.6f, maxWidth * 0.3f)
        // Grows with the number, never below the theme's label.
        val label = MaterialTheme.typography.labelMedium.fontSize
        val unit = with(LocalDensity.current) { (size * 0.26f).toSp() }.let { if (it.value > label.value) it else label }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            if (name != null && height >= 70.dp) Text(skinCase(name), style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            GaugeDigits(v.digits, size)
            Text(v.unit, style = MaterialTheme.typography.labelMedium, fontSize = unit, lineHeight = unit * 1.3f, color = muted, maxLines = 1)
            if (blocks) BlockGauge(v.reading, v.scale, Modifier.fillMaxWidth().height(height * 0.3f).padding(top = 4.dp))
        }
    }
}
