package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import net.prototux.aare.ui.theme.LocalCarColors
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.Numbers
import net.prototux.aare.ui.theme.SegmentFont
import net.prototux.aare.ui.theme.digits

/** A piece of a text: [segments] where the seven-segment font draws it. */
internal data class DigitRun(val text: String, val segments: Boolean)

/**
 * [text] cut into what the segment font can show (digits, the separators between them, a lone dash
 * for a missing value) and the rest, which stays in the theme's font.
 */
internal fun digitRuns(text: String): List<DigitRun> {
    val runs = ArrayList<DigitRun>()
    val current = StringBuilder()
    var segments = false
    fun flush() {
        if (current.isNotEmpty()) runs += DigitRun(current.toString(), segments)
        current.clear()
    }
    val lone = text.isNotEmpty() && text.all { it == '-' || it == '–' }
    text.forEachIndexed { i, c ->
        val digit = c in '0'..'9'
        val between = (c == ':' || c == '.' || c == ',') && i > 0 && text[i - 1] in '0'..'9' && text.getOrNull(i + 1)?.let { it in '0'..'9' } == true
        val minus = c == '-' && text.getOrNull(i + 1)?.let { it in '0'..'9' } == true && (i == 0 || text[i - 1] == ' ')
        // "!" is the font's digit-wide blank.
        val now = digit || between || minus || c == '!' || lone
        if (now != segments) { flush(); segments = now }
        // The font has no comma.
        current.append(if (now && c == ',') '.' else if (now && c == '–') '-' else c)
    }
    flush()
    return runs
}

/** What lies unlit behind a run of segments: every digit's place an 8. */
internal fun unlit(run: String): String = run.map { if (it in '0'..'9' || it == '!' || it == '-') '8' else it }.joinToString("")

/** Whether [text] is drawn in segments: the theme says so and there is something to show that way. */
internal fun inSegments(numbers: Numbers, text: String): Boolean = numbers == Numbers.SEGMENTS && digitRuns(text).any { it.segments }

private fun annotate(runs: List<DigitRun>, ghost: Boolean, unit: Color): AnnotatedString = buildAnnotatedString {
    for (run in runs) {
        if (run.segments) withStyle(SpanStyle(fontFamily = SegmentFont)) { append(if (ghost) unlit(run.text) else run.text) }
        // The units hold their place in the unlit layer without being drawn twice.
        else withStyle(SpanStyle(fontSize = UNIT_SIZE, color = if (ghost) Color.Transparent else unit)) { append(run.text) }
    }
}

/** The segments fill their line, letters only about two thirds of it: this makes a unit a good half as high as the digits. */
private val UNIT_SIZE = 0.85.em

/**
 * A number on a seven-segment display, the unlit segments faintly behind, shrinking from [maxSize]
 * to [minSize] to fit. Units and words in [text] stay in the style's own font, beside the digits.
 */
@Composable
internal fun SegmentText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = LocalCarColors.current.digits,
    unitColor: Color = color,
    minSize: TextUnit = 11.sp,
    maxSize: TextUnit = style.fontSize,
) {
    val runs = remember(text) { digitRuns(text) }
    val max = if (maxSize.isSpecified && maxSize.value < minSize.value) minSize else maxSize
    val base = style.copy(lineHeight = TextUnit.Unspecified, letterSpacing = 0.sp)
    val size = TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = if (max.isSpecified) max else 112.sp, stepSize = 1.sp)
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(remember(runs, unitColor) { annotate(runs, ghost = true, unitColor) }, style = base.copy(shadow = null),
            color = color.copy(alpha = UNLIT), maxLines = 1, softWrap = false, autoSize = size)
        Text(remember(runs, unitColor) { annotate(runs, ghost = false, unitColor) }, style = base, color = color, maxLines = 1, softWrap = false, autoSize = size)
    }
}

private const val UNLIT = 0.12f

/**
 * [FitText] for a number: in segments where the theme's digits are, in [segmentColor] then, else
 * exactly the plain text.
 */
@Composable
internal fun SkinText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    minSize: TextUnit = 11.sp,
    maxSize: TextUnit = style.fontSize,
    textAlign: TextAlign? = null,
    segmentColor: Color = LocalCarColors.current.digits,
) {
    if (inSegments(LocalCarSkin.current.numbers, text)) SegmentText(text, style, modifier, color = segmentColor, minSize = minSize, maxSize = maxSize)
    else FitText(text, style, modifier, color = color, minSize = minSize, maxSize = maxSize, textAlign = textAlign)
}
