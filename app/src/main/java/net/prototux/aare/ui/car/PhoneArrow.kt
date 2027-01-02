package net.prototux.aare.ui.car

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import net.prototux.aare.notify.PhoneGuidance

/** The phone app's turn arrow: in [tint], or in its own colours when it comes with a background. Nothing without one. */
@Composable
internal fun PhoneArrow(guidance: PhoneGuidance, tint: Color, modifier: Modifier = Modifier, bare: Modifier = modifier) {
    val arrow = guidance.arrow ?: return
    val isBare = guidance.arrowIsBare
    Image(arrow.asImageBitmap(), null, if (isBare) bare else modifier,
        colorFilter = if (isBare) ColorFilter.tint(tint, BlendMode.SrcIn) else null)
}
