package net.prototux.aare.ui.car

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.prototux.aare.media.Pill

/** What can be done with a notice, one next to the other: icons, or words where there is none, the first of them the solid button. [after] follows any of them. */
@Composable
internal fun NoticeActions(actions: List<NoticeAction>, after: () -> Unit = {}) {
    actions.forEachIndexed { i, action ->
        val run = { action.run(); after() }
        when {
            action.picture != null -> Image(action.picture, null,
                Modifier.clip(MaterialTheme.shapes.medium).carClickable(MaterialTheme.shapes.medium, onClick = run).padding(16.dp).size(32.dp))
            action.icon != null -> RoundIcon(action.icon, action.label, filled = false, onClick = run)
            else -> Pill(action.label, selected = i == 0, onClick = run)
        }
    }
}

/**
 * Swiped off to a side, or [up] as well, this is gone: [onGone]. It goes with the finger, and back to its place from
 * less than far enough. The way it went decides, not its speed: a car's touches can come late and all at once ([swipeStep]).
 */
@Composable
internal fun Modifier.swipesOff(up: Boolean = false, onGone: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val gone by rememberUpdatedState(onGone)
    val (sideways, upwards) = with(LocalDensity.current) { SIDEWAYS.toPx() to UPWARDS.toPx() }
    var x by remember { mutableFloatStateOf(0f) }
    var y by remember { mutableFloatStateOf(0f) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var settling by remember { mutableStateOf<Job?>(null) }
    fun settle() {
        settling?.cancel()
        settling = scope.launch {
            val away = swipedOff(x, y, sideways, upwards)
            val (toX, toY) = when {
                !away -> 0f to 0f
                y != 0f -> 0f to -size.height * 1.5f
                else -> size.width * (if (x > 0) 1f else -1f) to 0f
            }
            val (fromX, fromY) = x to y
            animate(0f, 1f, animationSpec = tween(160)) { t, _ -> x = fromX + (toX - fromX) * t; y = fromY + (toY - fromY) * t }
            if (away) gone()
        }
    }
    val across = draggable(rememberDraggableState { x += it }, Orientation.Horizontal, onDragStarted = { settling?.cancel(); y = 0f }, onDragStopped = { settle() })
    return (if (!up) across else across.draggable(rememberDraggableState { y = (y + it).coerceAtMost(0f) }, Orientation.Vertical,
        onDragStarted = { settling?.cancel(); x = 0f }, onDragStopped = { settle() }))
        .onSizeChanged { size = it }
        .graphicsLayer {
            translationX = x
            translationY = y
            alpha = 1f - maxOf(abs(x) / size.width.coerceAtLeast(1), abs(y) / size.height.coerceAtLeast(1)).coerceAtMost(1f)
        }
}

/** Whether what was moved this far, one way or the other, is to go. */
internal fun swipedOff(x: Float, y: Float, sideways: Float, upwards: Float): Boolean = abs(x) >= sideways || y <= -upwards

private val SIDEWAYS = 96.dp

/** A banner is not much higher than a finger is wide. */
private val UPWARDS = 32.dp
