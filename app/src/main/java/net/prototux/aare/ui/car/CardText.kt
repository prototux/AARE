package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Text that shrinks to fit the card: from [maxSize] (the style's size by default) down to [minSize], then
 * ellipsized. Cards change size with the layout, so their text follows the space instead of wrapping or
 * cutting off. With more [maxLines] than one, a line never ends inside a word if a smaller size prevents it.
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
        textAlign = textAlign, autoSize = if (maxLines > 1) WholeWords(minSize, max) else TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = max, stepSize = 1.sp))
}

/** As many of [parts], from the first on, as fit whole into [maxLines]: of the next one, cut off after its first digit, nobody can tell a thing. */
@Composable
internal fun WholeParts(parts: List<String>, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified, minSize: TextUnit = style.fontSize, maxLines: Int = 1, textAlign: TextAlign? = null) {
    BoxWithConstraints(modifier, contentAlignment = if (textAlign == TextAlign.Center) Alignment.Center else Alignment.CenterStart) {
        val measurer = rememberTextMeasurer()
        val room = parts.map(::widest)
        val count = remember(room, constraints.maxWidth, style, minSize, maxLines) {
            val small = style.copy(fontSize = minSize, lineHeight = TextUnit.Unspecified)
            (room.size downTo 2).firstOrNull { !measurer.measure(room.take(it).joinToString(PART), small, softWrap = maxLines > 1, maxLines = maxLines, constraints = Constraints(maxWidth = constraints.maxWidth)).hasVisualOverflow } ?: 1
        }
        FitText(parts.take(count).joinToString(PART), style, color = color, minSize = minSize, maxLines = maxLines, textAlign = textAlign)
    }
}

private const val PART = " · "

/** [text] with its numbers as wide as they get, so that the next part doesn't come and go with a digit more or less. */
internal fun widest(text: String): String = NUMBER.replace(text) { "0".repeat(maxOf(it.groupValues[1].length, 3)) + it.groupValues[2] }

private val NUMBER = Regex("([-\u2212]?\\d+)([.,]\\d+)?")

/** The largest size at which all of the text fits with its words in one piece, else the one nearest [min] that keeps them so. */
private data class WholeWords(private val min: TextUnit, private val max: TextUnit) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        var size = max.value
        while (size >= min.value - BELOW_MIN) {
            val laidOut = performLayout(constraints, text, size.sp)
            val last = laidOut.lineCount - 1
            val fits = !laidOut.hasVisualOverflow && (last < 0 || !laidOut.isLineEllipsized(last))
            if ((fits || size <= min.value) && (0 until last).none { splitsWord(text.text, laidOut.getLineEnd(it)) }) return size.sp
            size -= 1f
        }
        return min
    }
}

/** How much smaller than the smallest size a text may get for a long word. */
private const val BELOW_MIN = 3f

/** Whether a line that ends before [end] ends inside a word, or before the mark after it: neither a space nor a hyphen is there. */
internal fun splitsWord(text: String, end: Int): Boolean {
    if (end !in 1 until text.length) return false
    val before = text[end - 1]
    return !before.isWhitespace() && !text[end].isWhitespace() && before !in "-\u2010\u2013\u2014/" && Character.UnicodeScript.of(before.code) !in NO_SPACES
}

/** They are written without spaces, a line may end anywhere. */
private val NO_SPACES = setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
    Character.UnicodeScript.THAI, Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR)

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
