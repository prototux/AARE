package net.prototux.aare.ui.car

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.ui.theme.LocalCarDimens
import kotlin.math.roundToInt
import net.prototux.aare.ui.theme.buttonColors

/** How long the hidden bar stays once brought back, after the last touch in it. */
private const val BAR_REVEAL_MS = 4_000L

/**
 * A shell's bar while Settings.hideBar tucks it away ([CarUiState.barHideable]): a small button
 * over the content until it's pressed, then [bar] over the content at [barAlignment], for
 * [BAR_REVEAL_MS]. Every touch in the bar starts that wait again, and while the knob's focus is in
 * it the bar stays ([barHidesAgain]): it only hides once the driver has left it alone.
 *
 * The button sits at the top of the screen at [defaultX] (next to where the bar was) until the user
 * drags it elsewhere (a long press, then a drag), which [CarActions.moveBarButton] keeps.
 */
@Composable
internal fun BoxScope.HiddenBar(
    state: CarUiState,
    actions: CarActions,
    area: DpSize,
    defaultX: Float,
    barAlignment: Alignment,
    bar: @Composable () -> Unit,
) {
    var touches by remember { mutableIntStateOf(0) }
    var focusInBar by remember { mutableStateOf(false) }
    // The knob's focus, not a focus left behind in the bar after the driver went back to touching.
    val knobInBar = focusInBar && CarFocusVisibility.keyInput
    val barEntry = remember { FocusRequester() }
    LaunchedEffect(state.barRevealed, knobInBar, touches) {
        if (!barHidesAgain(state.barRevealed, knobInBar)) return@LaunchedEffect
        delay(BAR_REVEAL_MS)
        state.barRevealed = false
    }
    if (state.barRevealed) {
        // Brought back with the knob: its focus goes into the bar, since the button it pressed is gone.
        LaunchedEffect(Unit) { if (CarFocusVisibility.keyInput) runCatching { barEntry.requestFocus() } }
        Box(
            Modifier.align(barAlignment).focusRequester(barEntry).onFocusChanged { focusInBar = it.hasFocus }.focusGroup()
                .onTouched { touches++ },
        ) { bar() }
    } else {
        BarRevealButton(state.barButtonPosition, defaultX, area, actions::moveBarButton, Modifier.align(Alignment.TopStart)) {
            state.barRevealed = true
        }
    }
}

/**
 * The round button that brings the hidden bar back: a full car touch target, reachable and
 * pressable with the knob (its own floating knob area, like the call strip). Half see-through, so
 * it hides little of the screen under it.
 *
 * [position] is where the user dragged it, as fractions of the room it moves in (null: [defaultX]
 * across the top). Dragging only moves it, a touch convenience with no knob equivalent: the button
 * works the same from its default spot.
 */
@Composable
private fun BarRevealButton(
    position: Pair<Float, Float>?,
    defaultX: Float,
    area: DpSize,
    onMoved: (Float, Float) -> Unit,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val d = LocalCarDimens.current
    val density = LocalDensity.current
    val label = stringResource(R.string.bar_reveal)
    // Where it is while a drag is going on; saved once the drag ends.
    var dragged by remember { mutableStateOf<Offset?>(null) }
    val shown = dragged ?: position?.let { Offset(it.first, it.second) } ?: Offset(defaultX, 0f)
    // The drag handler outlives a move (its keys are the room only): it reads the place it starts from here.
    val current by rememberUpdatedState(shown)
    val marginPx = with(density) { 16.dp.toPx() }
    val buttonPx = with(density) { d.touchTarget.toPx() }
    val travelX = (with(density) { area.width.toPx() } - buttonPx - marginPx * 2).coerceAtLeast(0f)
    val travelY = (with(density) { area.height.toPx() } - buttonPx - marginPx * 2).coerceAtLeast(0f)
    val scale by animateFloatAsState(if (dragged != null) 1.1f else 1f, tween(120), label = "bar button scale")
    val opacity = if (dragged != null) 0.9f else 0.6f
    val (fill, ink) = buttonColors(solid = true, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
    Box(
        modifier
            .offset { IntOffset((marginPx + shown.x * travelX).roundToInt(), (marginPx + shown.y * travelY).roundToInt()) }
            .size(d.touchTarget)
            // Floats over the screen: a knob tilt reaches it by its centre, see rotaryArea.
            .rotaryArea(floating = true)
            .pointerInput(travelX, travelY) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { dragged = current },
                    onDrag = { change, drag ->
                        change.consume()
                        val from = dragged ?: current
                        dragged = Offset(
                            if (travelX > 0f) ((from.x * travelX + drag.x) / travelX).coerceIn(0f, 1f) else from.x,
                            if (travelY > 0f) ((from.y * travelY + drag.y) / travelY).coerceIn(0f, 1f) else from.y,
                        )
                    },
                    onDragEnd = { dragged?.let { onMoved(it.x, it.y) }; dragged = null },
                    onDragCancel = { dragged = null },
                )
            }
            .clip(CircleShape)
            .carClickable(CircleShape, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        // One flat circle drawn by hand: some head units' renderers facet or clip a translucent
        // elevated surface, and its shadow looks uneven on low-density screens.
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(fill.copy(alpha = opacity), radius = (size.minDimension - 8.dp.toPx()) / 2f)
        }
        // A panel beside a screen: the bar folded away.
        Canvas(Modifier.size(d.touchTarget * 0.56f).graphicsLayer { scaleX = scale; scaleY = scale }) {
            val color = ink.copy(alpha = opacity)
            val unit = size.minDimension / 40f
            val stroke = 3f * unit
            drawRoundRect(color, topLeft = Offset(5.5f * unit, 8f * unit), size = Size(29f * unit, 24f * unit),
                cornerRadius = CornerRadius(4f * unit), style = Stroke(width = stroke))
            drawLine(color, start = Offset(15f * unit, 9.5f * unit), end = Offset(15f * unit, 30.5f * unit), strokeWidth = stroke)
            listOf(14f, 20f, 26f).forEach { y -> drawCircle(color, radius = 1.8f * unit, center = Offset(10.2f * unit, y * unit)) }
        }
    }
}
