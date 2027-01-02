package net.prototux.aare.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.BarForm
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin

/** The side bar's sizes: the theme's, or tighter with the compact rail setting; and its [bar]'s form. */
@Immutable
internal class RailLook(
    val touch: Dp,
    val iconSize: Dp,
    val logoSize: Dp,
    /** An app's icon with the theme's frame around it. */
    val frameSize: Dp,
    val railSize: Dp,
    val appSpacing: Dp,
    val appGap: Dp,
    val bar: BarShape,
) {
    val edge: BarEdge get() = bar.edge
    val onShelf: Boolean get() = bar.form == BarForm.SHELF
}

@Composable
internal fun railLook(state: CarUiState, horizontal: Boolean, area: DpSize): RailLook {
    val d = LocalCarDimens.current
    // The compact rail setting: smaller icons and tighter gaps, so it shows the same things in less
    // room. The touch target never shrinks: 76 dp is the car-safety floor (glance and tap while
    // driving), so only what is drawn inside it, the gaps and the rail's margin around it get smaller.
    val compact = state.compactRail
    val scale = if (compact) 0.78f else 1f
    val railSize = if (compact) minOf(d.railWidth, d.touchTarget + 4.dp) else d.railWidth
    val edge = when { horizontal -> BarEdge.BOTTOM; state.railOnRight -> BarEdge.END; else -> BarEdge.START }
    val bar = barShape(
        LocalCarSkin.current.bar.form, edge, if (horizontal) area.width else area.height, railSize, d.touchTarget,
        strip = if (compact) 10.dp else 16.dp, counted = RAIL_PADDING,
    )
    return RailLook(
        touch = d.touchTarget,
        iconSize = d.iconSize * scale,
        logoSize = (if (bar.form == BarForm.PILL) 56.dp else 48.dp) * scale,
        frameSize = d.touchTarget * 0.84f * scale,
        railSize = railSize,
        appSpacing = if (compact) 6.dp else 8.dp,
        appGap = (state.railSpacing ?: railGapDp(compact, horizontal)).dp,
        bar = bar,
    )
}

/** What the rules for what fits a rail ([sideRailFit]) take off its length for the padding of a strip. */
internal val RAIL_PADDING = 32.dp
