package net.prototux.aare.ui.layout

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import net.prototux.aare.R
import net.prototux.aare.ui.car.DASH_CORNER_MAX
import net.prototux.aare.ui.car.DASH_DENSITY_MAX
import net.prototux.aare.ui.car.DASH_DENSITY_MIN
import net.prototux.aare.ui.car.DASH_DENSITY_STEP
import net.prototux.aare.ui.car.DASH_GAP_MAX
import net.prototux.aare.ui.car.DEFAULT_GUTTER_DP
import net.prototux.aare.ui.car.cornerLabel
import net.prototux.aare.ui.car.snapToTheme
import net.prototux.aare.ui.theme.CarDimens

/** Half the width of a Material slider's thumb. */
private val SLIDER_THUMB_HALF = 2.dp

/** A layout's corners, 0 to [DASH_CORNER_MAX] dp, the theme's marked ([ThemedSlider]). */
@Composable
internal fun LayoutCornerSlider(cornerDp: Int?, onChange: (Int?) -> Unit) = ThemedSlider(
    R.string.dash_layout_corners_title, R.string.dash_layout_corners_hint, cornerDp, LocalThemeCorner.current, DASH_CORNER_MAX,
    label = { cornerLabel(it, R.string.dash_layout_corners_theme) }, onChange,
)

/** A layout's gap between cards or its outer margin, 0 to [DASH_GAP_MAX] dp, the theme's marked ([ThemedSlider]). */
@Composable
internal fun SpacingSlider(title: Int, hint: Int, dp: Int?, onChange: (Int?) -> Unit) = ThemedSlider(
    title, hint, dp, DEFAULT_GUTTER_DP, DASH_GAP_MAX, label = { stringResource(R.string.dash_layout_spacing_value, it) }, onChange,
)

/**
 * A layout's screen density: Auto (the car's own) at the far left, then [DASH_DENSITY_MIN] to
 * [DASH_DENSITY_MAX] dpi in steps of [DASH_DENSITY_STEP]. Saved when the thumb is let go.
 */
@Composable
internal fun DensitySlider(densityDpi: Int?, carDensityDpi: Int, onChange: (Int?) -> Unit) {
    val steps = (DASH_DENSITY_MAX - DASH_DENSITY_MIN) / DASH_DENSITY_STEP + 1 // positions after Auto
    fun toPos(dpi: Int?) = if (dpi == null) 0f else ((dpi - DASH_DENSITY_MIN) / DASH_DENSITY_STEP + 1).toFloat()
    fun toDpi(pos: Float): Int? = Math.round(pos).let { p -> if (p <= 0) null else DASH_DENSITY_MIN + (p - 1) * DASH_DENSITY_STEP }
    var pos by remember(densityDpi) { mutableFloatStateOf(toPos(densityDpi)) }
    val shown = toDpi(pos)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dash_layout_density_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                shown?.let { stringResource(R.string.dash_layout_density_value, it) }
                    ?: if (carDensityDpi > 0) stringResource(R.string.dash_layout_density_auto_long, carDensityDpi) else stringResource(R.string.dash_layout_density_auto_unknown),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { val dpi = toDpi(pos); if (dpi != densityDpi) onChange(dpi) },
            valueRange = 0f..steps.toFloat(),
            steps = steps - 1,
        )
        Text(stringResource(R.string.dash_layout_density_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A size of a layout's from 0 to [max] dp ([dp]; null: the theme's, [themeDp]). The theme's own, the
 * default, has a mark on the slider, where the thumb sticks ([snapToTheme]). Saved when it's let go.
 */
@Composable
private fun ThemedSlider(title: Int, hint: Int, dp: Int?, themeDp: Float, max: Int, label: @Composable (Int) -> String, onChange: (Int?) -> Unit) {
    var pos by remember(dp, themeDp) { mutableFloatStateOf(dp?.toFloat() ?: themeDp) }
    val shown = snapToTheme(pos, themeDp, max)
    val haptics = LocalHapticFeedback.current
    val mark = MaterialTheme.colorScheme.primary
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                shown?.let { label(it) } ?: stringResource(R.string.dash_layout_spacing_theme, themeDp.roundToInt()),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = pos,
            onValueChange = { raw ->
                val v = snapToTheme(raw, themeDp, max)
                if (v == null && pos != themeDp) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                pos = v?.toFloat() ?: themeDp
            },
            onValueChangeFinished = { val v = snapToTheme(pos, themeDp, max); if (v != dp) onChange(v) },
            valueRange = 0f..max.toFloat(),
            modifier = Modifier.drawBehind {
                // The theme's: a tick under the track, which starts and ends half a thumb in.
                val inset = SLIDER_THUMB_HALF.toPx()
                val along = inset + (size.width - 2 * inset) * themeDp / max
                val x = if (rtl) size.width - along else along
                drawLine(mark, Offset(x, size.height - 6.dp.toPx()), Offset(x, size.height), strokeWidth = 2.dp.toPx())
            },
        )
        Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The corners of the car's theme, in dp: a layout's unless set, and where a card's own start. */
internal val LocalThemeCorner = staticCompositionLocalOf { CarDimens().cardRadius.value }

/**
 * A thin bar on the right edge while [state]'s content is taller than its box, so it's clear there is
 * more below. Goes before [verticalScroll] in the chain, so it's drawn over the box, not the content.
 */
@Composable
internal fun Modifier.scrollbar(state: ScrollState): Modifier {
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    return drawWithContent {
        drawContent()
        val max = state.maxValue
        if (max <= 0 || max == Int.MAX_VALUE) return@drawWithContent
        val view = size.height
        val thumb = (view * view / (view + max)).coerceIn(minOf(32.dp.toPx(), view), view)
        val top = (view - thumb) * state.value / max
        val w = 4.dp.toPx()
        // On the end edge, where the callers leave room for it.
        val x = if (layoutDirection == LayoutDirection.Rtl) 0f else size.width - w
        drawRoundRect(color, Offset(x, top), Size(w, thumb), CornerRadius(w / 2))
    }
}
