package net.prototux.aare.ui.car

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * How much farther than its new size a launched app's picture still reaches, to the right and down, while the
 * cards there glide to their new place; less than nothing when it gets more room. Null: nothing glides.
 */
internal val LocalPictureReach = staticCompositionLocalOf<State<DpSize>?> { null }

/**
 * A launched app's picture as it was before its size changed, kept over the live one until the app has drawn
 * itself anew. That takes several steps, each of them seen as a flicker: the old picture stretched to the new
 * size, then Android's display at that size with the app still laid out for the old one, its lowest buttons cut
 * off, then Android's own fade between the two. In two drives all of it was over 180 to 300 ms after the change.
 *
 * Main thread.
 */
internal class HeldPicture(private val scope: CoroutineScope) {
    private var image by mutableStateOf<ImageBitmap?>(null)
    private var alpha by mutableFloatStateOf(1f)
    private var letsGo: Job? = null

    /** Whether it hides all of the live picture. */
    val holds: Boolean get() = image != null && alpha == 1f

    /** The picture's size is about to change: [take] gives it as it is. One that is held already stays, as the live one isn't ready. */
    fun hold(take: () -> ImageBitmap?) {
        if (!holds) image = take()
        alpha = 1f
        letsGo?.cancel()
        letsGo = if (image == null) null else scope.launch {
            delay(HOLD_MS)
            animate(1f, 0f, animationSpec = tween(FADE_MS, easing = LinearEasing)) { value, _ -> alpha = value }
            image = null
        }
    }

    /** Draws it over the content, as far as the cards' edge is now ([reach]). */
    fun over(modifier: Modifier, reach: State<DpSize>?): Modifier = modifier.drawWithContent {
        drawContent()
        val held = image ?: return@drawWithContent
        val more = reach?.value ?: DpSize.Zero
        val to = IntSize((size.width + more.width.toPx()).roundToInt(), (size.height + more.height.toPx()).roundToInt())
        if (to.width <= 0 || to.height <= 0) return@drawWithContent
        if (stretches(IntSize(held.width, held.height), size)) drawImage(held, dstSize = to, alpha = alpha)
        else clipRect(right = to.width.toFloat(), bottom = to.height.toFloat()) {
            drawImage(held, alpha = alpha)
            // Beside and below it the app is still at work.
            drawRect(Color.Black, Offset(held.width.toFloat(), 0f), Size(to.width.toFloat(), held.height.toFloat()), alpha)
            drawRect(Color.Black, Offset(0f, held.height.toFloat()), Size(to.width.toFloat(), to.height.toFloat()), alpha)
        }
    }

    companion object {
        /** From the change of size until the app and Android are done with it, a little more than the longest seen. */
        const val HOLD_MS = 350L
        private const val FADE_MS = 180
        /** A picture stretched more than this looks wrong even for a moment: it is cut off instead, or black around it. */
        private const val MOST = 1.5f

        /** Whether a picture of size [from] goes along to [to] by stretching: what is at an edge of it, as a map's buttons, stays there. */
        fun stretches(from: IntSize, to: Size): Boolean =
            to.width / from.width in 1 / MOST..MOST && to.height / from.height in 1 / MOST..MOST
    }
}
