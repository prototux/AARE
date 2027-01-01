package net.prototux.aare.ui.car

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Text that shrinks to fit the card: from [maxSize] (the style's size by default) down to [minSize], then
 * ellipsized. Cards change size with the layout, so their text follows the space instead of wrapping or
 * cutting off.
 */
@Composable
internal fun FitText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    minSize: TextUnit = 11.sp,
    maxSize: TextUnit = style.fontSize,
    maxLines: Int = 1,
    textAlign: TextAlign? = null,
) {
    val max = if (maxSize.value < minSize.value) minSize else maxSize
    Text(text, modifier, color = color, style = style.copy(lineHeight = TextUnit.Unspecified), maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        textAlign = textAlign, autoSize = TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = max, stepSize = 1.sp))
}

/**
 * Text in one of the cards from before the layout editor: on a saved layout it fits the card
 * ([FitText]); on the automatic layout it's plain text, cut with an ellipsis ([ellipsis]) as it
 * always was there.
 */
@Composable
internal fun CardText(
    text: String,
    style: TextStyle,
    color: Color = Color.Unspecified,
    minSize: TextUnit = 11.sp,
    maxLines: Int = 1,
    ellipsis: Boolean = true,
) {
    if (LocalDashFit.current) FitText(text, style, color = color, minSize = minSize, maxLines = maxLines)
    else if (ellipsis) Text(text, color = color, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    else Text(text, color = color, style = style)
}

/** A size that grows with the card: [base] at a [refW] x [refH] card, scaled by the tighter side within [lo]..[hi]. */
internal fun cardScale(w: Dp, h: Dp, refW: Float, refH: Float, lo: Float = 0.6f, hi: Float = 1.8f): Float =
    minOf(w.value / refW, h.value / refH).coerceIn(lo, hi)
