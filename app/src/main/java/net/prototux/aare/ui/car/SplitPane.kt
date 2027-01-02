package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import net.prototux.aare.R

/**
 * [primary] and [secondary] side by side with a draggable divider, [secondary] one of the kinds
 * [canOpenBeside] allows there. The pane touched last, or holding the knob's focus, gets Back.
 *
 * The divider is [carAdjustable] too: a knob or D-pad steps it from rest point to rest point.
 *
 * Dragging the divider only moves a handle drawn over the fixed layout; the panes themselves keep
 * [CarUiState.splitRatio] until the drag ends, so a hosted app's map surface resizes once (not on
 * every drag frame, which would otherwise tear it down and rebuild it dozens of times a second).
 */
@Composable
internal fun SplitPane(
    primary: CarAppEntry,
    secondary: CarAppEntry,
    state: CarUiState,
    actions: CarActions,
    appContent: @Composable (CarAppEntry, Modifier) -> Unit,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier) {
        // Too narrow for two usable panes (a rotation, a smaller mirrored display): show the
        // primary alone. The secondary stays remembered and returns once there's room again.
        if (!splitScreenFits(maxWidth)) { appContent(primary, Modifier.fillMaxSize()); return@BoxWithConstraints }
        val density = LocalDensity.current
        val totalWidth = maxWidth
        val restRatio = state.splitRatio
        // Where the finger has dragged the divider to (0..1), unclamped: the handle drawn on screen
        // stops at the minimum pane width, but releasing it near an edge must still close that pane
        // on any screen width, so the release is judged on the finger, not the clamped handle.
        var dragRatio by remember(totalWidth) { mutableStateOf<Float?>(null) }
        val handleRatio = dragRatio?.let { clampDragRatio(totalWidth, it) } ?: restRatio
        Row(Modifier.fillMaxSize()) {
            Box(
                Modifier.weight(restRatio).fillMaxHeight().focusGroup()
                    .onFocusChanged { if (it.hasFocus) actions.focusPane(CarPane.PRIMARY) }
                    .onTouched { actions.focusPane(CarPane.PRIMARY) },
            ) { CompositionLocalProvider(LocalInSplitPane provides true) { appContent(primary, Modifier.fillMaxSize()) } }
            Spacer(Modifier.width(SPLIT_DIVIDER_WIDTH))
            Box(
                Modifier.weight(1f - restRatio).fillMaxHeight().focusGroup()
                    .onFocusChanged { if (it.hasFocus) actions.focusPane(CarPane.SECONDARY) }
                    .onTouched { actions.focusPane(CarPane.SECONDARY) },
            ) {
                CompositionLocalProvider(LocalInSplitPane provides true) { appContent(secondary, Modifier.fillMaxSize()) }
                if (hasCloseButton(secondary.kind)) Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                    RoundIcon(Icons.Rounded.Close, stringResource(R.string.car_split_close), filled = false) { actions.closeSplit() }
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(((totalWidth - SPLIT_DIVIDER_WIDTH) * handleRatio).roundToPx(), 0) }
                .width(SPLIT_DIVIDER_WIDTH).fillMaxHeight()
                // The knob path: each step moves to the next rest point, committed like a drag.
                .carAdjustable(RoundedCornerShape(8.dp)) { step -> actions.commitSplitRatio(stepSplitRatio(restRatio, step)) }
                .pointerInput(totalWidth) {
                    detectDragGestures(
                        onDragStart = { dragRatio = restRatio },
                        onDrag = { _, drag ->
                            val usablePx = with(density) { (totalWidth - SPLIT_DIVIDER_WIDTH).toPx() }
                            dragRatio = ((dragRatio ?: restRatio) + drag.x / usablePx).coerceIn(0f, 1f)
                        },
                        onDragEnd = { dragRatio?.let(actions::commitSplitRatio); dragRatio = null },
                        onDragCancel = { dragRatio = null },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.width(3.dp).fillMaxHeight(0.4f).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.outlineVariant))
        }
    }
}

/** Calls [onTouch] for every finger put down here, before the content gets it and without taking it. */
internal fun Modifier.onTouched(onTouch: () -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) if (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.changedToDown() }) onTouch()
    }
}
