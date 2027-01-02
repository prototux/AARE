package net.prototux.aare.host.templates

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import net.prototux.aare.ui.theme.LocalCarDimens
import kotlin.math.roundToInt

/**
 * What is free of a map that lies under the car's bar and cards, in px from the map's own top left corner.
 * [controls]: where a template's buttons and panels go, clear of everything with a margin. [visible]: what the app is
 * told is seen of its map, out to the screen's edge. [covers]: cards that lie in that part all the same (a message).
 */
internal data class MapRoom(val controls: Rect, val visible: Rect, val covers: List<Rect> = emptyList())

/** Set where a map has the whole screen (see `StageMap`); null for a map in a place of its own. */
internal val LocalMapRoom = compositionLocalOf<MapRoom?> { null }

/** The room a map template has for its buttons and panels: its place without a margin, or what the bar and the cards leave. */
@Composable
internal fun Modifier.controlsRoom(): Modifier {
    val room = LocalMapRoom.current ?: return padding(LocalCarDimens.current.gutter)
    return placedIn(room.controls)
}

/**
 * For what a car app shows where its map would be, without one (a list, a message, an alert): the part of the screen the
 * bar and the cards leave. Its whole place where the map has one of its own.
 */
@Composable
internal fun Modifier.clearOfCards(): Modifier = LocalMapRoom.current?.let { placedIn(it.controls) } ?: this

private fun Modifier.placedIn(rect: Rect): Modifier = layout { measurable, constraints ->
    val left = rect.left.roundToInt()
    val top = rect.top.roundToInt()
    val placeable = measurable.measure(Constraints.fixed((rect.right.roundToInt() - left).coerceAtLeast(0), (rect.bottom.roundToInt() - top).coerceAtLeast(0)))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(left, top) }
}
