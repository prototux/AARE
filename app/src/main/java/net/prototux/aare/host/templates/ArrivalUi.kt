package net.prototux.aare.host.templates

import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import androidx.car.app.model.CarText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import net.prototux.aare.ui.theme.LocalCarColors
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.Numbers
import net.prototux.aare.ui.theme.SegmentFont
import net.prototux.aare.ui.theme.TurnColor

// How the turn card and the trip estimate follow the theme's TurnLook, numbers and capitals.

/** Whether the turn card takes the colour the navigation app asks for ([appAsks]), rather than the theme's. */
internal fun turnCardUsesApp(color: TurnColor, appAsks: Boolean): Boolean = appAsks && color == TurnColor.APP

/** Whether a card [widthDp] wide on a map [heightDp] high has room for the large turn, at [fontScale]. */
internal fun largeTurnFits(widthDp: Float, heightDp: Float, fontScale: Float): Boolean =
    widthDp >= LARGE_TURN_WIDTH * fontScale.coerceAtLeast(1f) && heightDp >= LARGE_TURN_HEIGHT

private const val LARGE_TURN_WIDTH = 340f
private const val LARGE_TURN_HEIGHT = 400f

/** [text] in capitals, if the theme writes titles so. */
internal fun titleText(text: String, capitals: Boolean): String = if (capitals) text.uppercase() else text

/** The same for an app's [CarText], keeping its spans (distances, colours, icons). */
internal fun capitalized(text: CarText?, capitals: Boolean): CarText? {
    if (!capitals || text == null || text.isEmpty) return text
    val builder = CarText.Builder(upperKeepingSpans(text.toCharSequence()))
    text.variants.forEach { builder.addVariant(upperKeepingSpans(it)) }
    return builder.build()
}

/** Char by char, so the spans still cover the same places. */
private fun upperKeepingSpans(text: CharSequence): CharSequence {
    val upper = SpannableString(String(CharArray(text.length) { text[it].uppercaseChar() }))
    if (text is Spanned) TextUtils.copySpansFrom(text, 0, text.length, Any::class.java, upper, 0)
    return upper
}

/** A piece of a distance or time: [digits] are what a segment display can show. */
internal data class NumberRun(val text: String, val digits: Boolean)

private val Digits = Regex("[0-9]+(?:[.,:][0-9]+)*")

/** [text] cut into its numbers and the rest ("1 h 5 min": 1, h, 5, min). A comma becomes a point, which segments have. */
internal fun numberRuns(text: String): List<NumberRun> {
    val runs = mutableListOf<NumberRun>()
    var end = 0
    for (match in Digits.findAll(text)) {
        if (match.range.first > end) runs += NumberRun(text.substring(end, match.range.first), false)
        runs += NumberRun(match.value.replace(',', '.'), true)
        end = match.range.last + 1
    }
    if (end < text.length) runs += NumberRun(text.substring(end), false)
    return runs
}

/** [text] with its numbers in segments; [ghost]: every segment of them and nothing else, for the unlit ones behind. */
private fun segmentString(text: String, ghost: Boolean): AnnotatedString = buildAnnotatedString {
    numberRuns(text).forEach { run ->
        val style = when {
            run.digits -> SpanStyle(fontFamily = SegmentFont, fontSize = SEGMENT_SIZE.em, fontWeight = FontWeight.Normal)
            ghost -> SpanStyle(color = Color.Transparent)
            else -> SpanStyle()
        }
        withStyle(style) {
            append(if (ghost && run.digits) run.text.map { if (it.isDigit()) '8' else it }.joinToString("") else run.text)
        }
    }
}

/** Segments stand the full height of the font, taller than its other digits. */
private const val SEGMENT_SIZE = 0.85f
private const val UNLIT = 0.14f

/** What [NumberText] draws, to measure. */
internal fun numberString(text: String, numbers: Numbers): AnnotatedString =
    if (numbers == Numbers.SEGMENTS) segmentString(text, ghost = false) else AnnotatedString(text)

/** A distance or a time in the theme's digits. [digits]: the colour of lit segments. */
@Composable
internal fun NumberText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    digits: Color = color,
    softWrap: Boolean = true,
) {
    if (LocalCarSkin.current.numbers != Numbers.SEGMENTS) {
        Text(text, modifier, style = style, color = color, maxLines = 1, softWrap = softWrap)
        return
    }
    val lit = remember(text) { segmentString(text, ghost = false) }
    val unlit = remember(text) { segmentString(text, ghost = true) }
    Box(modifier) {
        Text(unlit, style = style, color = digits.copy(alpha = digits.alpha * UNLIT), maxLines = 1, softWrap = false)
        Text(lit, style = style, color = digits, maxLines = 1, softWrap = false)
    }
}

/** The lit segments' colour for a number that would otherwise be [color]: the theme's display colour, if it has one. */
@Composable
internal fun displayDigits(color: Color): Color = LocalCarColors.current.display ?: color

/** One column of the trip: the number above, what it is below. */
internal data class ArrivalValue(val value: String, val name: String, val color: Color)

/** "4.8 km" as 4.8 over km; what doesn't end in a word has [fallback] below it. Not for clock times ("2:32 PM"). */
internal fun splitValue(text: String, fallback: String): Pair<String, String> {
    val at = text.lastIndexOf(' ')
    val tail = text.substring(at + 1)
    return if (at > 0 && tail.isNotEmpty() && tail.none(Char::isDigit)) text.substring(0, at) to tail else text to fallback
}

/**
 * The trip in columns, as many of [values] (most important first) as fit whole in [room]; none: nothing at all.
 * [spread] over the whole width, else as wide as they are.
 */
@Composable
internal fun ArrivalColumns(values: List<ArrivalValue>, valueStyle: TextStyle, room: Dp, spread: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val nameStyle = MaterialTheme.typography.labelMedium
    val numbers = LocalCarSkin.current.numbers
    val measurer = rememberTextMeasurer()
    val fitting = with(LocalDensity.current) {
        val widths = values.map {
            maxOf(
                measurer.measure(numberString(it.value, numbers), valueStyle, maxLines = 1, softWrap = false).size.width,
                measurer.measure(it.name, nameStyle, maxLines = 1, softWrap = false).size.width,
            ).toFloat()
        }
        valuesThatFit(widths, ColumnGap.toPx(), room.toPx())
    }
    if (fitting == 0) return
    Row(
        modifier,
        horizontalArrangement = if (spread) Arrangement.SpaceEvenly else Arrangement.spacedBy(ColumnGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        values.take(fitting).forEach {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                NumberText(it.value, valueStyle, it.color, digits = displayDigits(it.color))
                Text(it.name, style = nameStyle, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
            }
        }
    }
}

private val ColumnGap = 20.dp
