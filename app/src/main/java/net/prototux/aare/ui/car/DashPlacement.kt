package net.prototux.aare.ui.car

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Lays a card out at [rect] (dp) on whole pixels: each edge is rounded once, so a card's right edge
 * is the next one's left edge. With offset and size rounded apart, two cards with no gap can leave
 * a pixel between them, or overlap by one.
 */
internal fun Modifier.snapTo(rect: DashRect): Modifier = layout { measurable, _ ->
    val (l, w) = snapSpan(rect.left, rect.width, density)
    val (t, h) = snapSpan(rect.top, rect.height, density)
    val placeable = measurable.measure(Constraints.fixed(w.coerceAtLeast(0), h.coerceAtLeast(0)))
    layout(placeable.width, placeable.height) { placeable.placeRelative(l, t) } // mirrored in right-to-left, as offset was
}

/** A span of [lengthDp] from [startDp], in whole pixels: (start, length), each edge rounded once. */
internal fun snapSpan(startDp: Float, lengthDp: Float, density: Float): Pair<Int, Int> {
    val start = (startDp * density).roundToInt()
    return start to ((startDp + lengthDp) * density).roundToInt() - start
}

/** A card's move into a new layout: it's laid out at once at [rect], and drawn sliding and scaling there from its old place. */
private class CardMorph(appears: Boolean) {
    var last: DashRect? = null
    var from: DashRect? = null
    var target: DashRect? by mutableStateOf(null)
    val t = Animatable(1f)
    val appear = Animatable(if (appears) 0f else 1f)
}

/** Moves a card to [rect] from where it was, or fades a new one in, when that comes with a switch of layouts ([switching]). */
@Composable
internal fun Modifier.morphFrom(rect: DashRect, switching: Boolean): Modifier {
    val m = remember { CardMorph(appears = switching) }
    if (m.last != rect) { m.from = if (switching) m.last else null; m.last = rect }
    LaunchedEffect(Unit) { if (m.appear.value < 1f) m.appear.animateTo(1f, tween(LAYOUT_MORPH_MS)) }
    LaunchedEffect(rect) {
        if (m.from == null) { m.target = rect; return@LaunchedEffect }
        m.t.snapTo(0f)
        m.target = rect
        m.t.animateTo(1f, tween(LAYOUT_MORPH_MS, easing = FastOutSlowInEasing))
        m.from = null
    }
    return graphicsLayer {
        val a = m.appear.value
        alpha = a
        val f = m.from
        // Until the move starts (the first frame at the new place), still drawn at the old one.
        val t = if (f == null) 1f else if (m.target == rect) m.t.value else 0f
        transformOrigin = TransformOrigin(0f, 0f)
        val grow = 0.94f + 0.06f * a
        if (f == null || t >= 1f || rect.width <= 0f || rect.height <= 0f) { scaleX = grow; scaleY = grow; return@graphicsLayer }
        scaleX = (f.width / rect.width + (1f - f.width / rect.width) * t) * grow
        scaleY = (f.height / rect.height + (1f - f.height / rect.height) * t) * grow
        translationX = ((f.left - rect.left) * (1f - t)).dp.toPx()
        translationY = ((f.top - rect.top) * (1f - t)).dp.toPx()
    }
}
