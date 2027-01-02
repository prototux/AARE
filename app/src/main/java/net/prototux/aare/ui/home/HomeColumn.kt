package net.prototux.aare.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The home screen's column, which fits the phone: everything is there without scrolling. What has a [Modifier.roomy]
 * height gives way first, then the tiles ([content]'s `tight`). It scrolls only when that isn't enough, with very large
 * text or the phone on its side.
 */
@Composable
internal fun HomeColumn(content: @Composable ColumnScope.(tight: Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
        val room = maxHeight
        val tight = isTight(room, LocalDensity.current.fontScale)
        val gap = if (tight) 10.dp else 14.dp
        Column(
            // As high as the screen, or as what can't give way any further.
            Modifier.verticalScroll(rememberScrollState()).heightIn(min = room).height(IntrinsicSize.Min)
                .padding(start = 18.dp, end = 18.dp, top = gap, bottom = if (tight) 12.dp else 26.dp),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) { content(tight) }
    }
}

/** Larger text needs more room for the same words. */
internal fun isTight(room: Dp, fontScale: Float): Boolean = room < TIGHT * fontScale.coerceAtLeast(1f)

/**
 * As high as there is room for, from [min] to [max]. It answers for its content when asked how high that would be: a
 * picture drawn to the room it gets can't tell.
 */
internal fun Modifier.roomy(min: Dp, max: Dp): Modifier = then(Roomy(min, max))

private data class Roomy(val min: Dp, val max: Dp) : LayoutModifier {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val height = roomyHeight(min.roundToPx(), max.roundToPx(), constraints.maxHeight)
        val content = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
        return layout(content.width, height) { content.place(0, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int = min.roundToPx()
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int = max.roundToPx()
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int = 0
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int = 0
}

/** [room] is [Constraints.Infinity] in something that scrolls. */
internal fun roomyHeight(min: Int, max: Int, room: Int): Int = room.coerceIn(min, maxOf(min, max))

private val TIGHT = 740.dp
