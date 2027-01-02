package net.prototux.aare.car

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset

/**
 * `Modifier.padding` in the video frame's pixels: the car's margins are the same pixels whatever
 * density the car UI is drawn at, which a layout of the dashboard can change.
 */
internal fun Modifier.paddingPx(start: Int, top: Int, end: Int, bottom: Int): Modifier = layout { measurable, constraints ->
    val across = start + end
    val down = top + bottom
    val content = measurable.measure(constraints.offset(-across, -down))
    layout(constraints.constrainWidth(content.width + across), constraints.constrainHeight(content.height + down)) {
        content.placeRelative(start, top)
    }
}
