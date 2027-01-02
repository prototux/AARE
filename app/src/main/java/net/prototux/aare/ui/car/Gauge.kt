package net.prototux.aare.ui.car

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import net.prototux.aare.ui.theme.LocalCarColors
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.Numbers
import net.prototux.aare.ui.theme.digits
import net.prototux.aare.ui.theme.running
import net.prototux.aare.ui.theme.warning
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A dial smaller than this can't be read at a glance: the plain number then. */
internal val MIN_DIAL = 110.dp

internal fun dialFits(width: Dp, height: Dp): Boolean = width >= MIN_DIAL && height >= MIN_DIAL

internal fun blocksFit(width: Dp, height: Dp): Boolean = width >= 150.dp && height >= 80.dp

/** Where the angle of [fraction] of a dial's scale points, [radius] from [centre]. */
private fun onDial(centre: Offset, radius: Float, fraction: Float): Offset {
    val a = (135f + DIAL_SWEEP * fraction) * PI.toFloat() / 180f
    return Offset(centre.x + radius * cos(a), centre.y + radius * sin(a))
}

/** The gauge's number: segments or the theme's font, [size] high. */
@Composable
internal fun GaugeDigits(text: String, size: Dp, modifier: Modifier = Modifier, color: Color = LocalCarColors.current.digits) {
    val sp = with(LocalDensity.current) { size.toSp() }
    val style = MaterialTheme.typography.displaySmall.copy(fontSize = sp, fontWeight = FontWeight.SemiBold)
    if (LocalCarSkin.current.numbers == Numbers.SEGMENTS) SegmentText(text, style, modifier, color = color, minSize = sp * 0.4f, maxSize = sp)
    else Text(text, modifier, color = color, style = style.copy(lineHeight = TextUnit.Unspecified), maxLines = 1, softWrap = false)
}

/**
 * A round dial with ticks, numbers, a needle and a red end, what it reads also as a number inside.
 * [value] null: no needle, and [digits] says it is missing. The face is kept in a layer of its own,
 * and the needle is drawn again only when it moves by a pixel.
 */
@Composable
internal fun NeedleDial(value: Float?, scale: GaugeScale, digits: String, unit: String, modifier: Modifier = Modifier, peak: Float? = null) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth, maxHeight)
        val radius = with(LocalDensity.current) { side.toPx() / 2 }
        Box(Modifier.size(side)) {
            DialFace(scale, Modifier.fillMaxSize())
            Needle(value?.let { needleStep(scale.fraction(it), radius) }, peak?.let { needleStep(scale.fraction(it), radius) }, Modifier.fillMaxSize())
            // Below the hub, as on a dashboard: the number, then what it counts.
            Column(Modifier.align(Alignment.TopCenter).offset(y = side * 0.63f).width(side * 0.52f), horizontalAlignment = Alignment.CenterHorizontally) {
                val colors = LocalCarColors.current
                GaugeDigits(digits, side * 0.13f, color = colors.display ?: colors.dialInk ?: colors.digits)
                Text(unit, fontSize = with(LocalDensity.current) { (side * 0.06f).toSp() }, color = colors.dialInk ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun DialFace(scale: GaugeScale, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val face = LocalCarColors.current.dial ?: scheme.surfaceContainerLowest
    val ring = scheme.outline
    val ink = LocalCarColors.current.dialInk ?: scheme.onSurface
    val red = LocalCarColors.current.warning
    val measurer = rememberTextMeasurer(scale.marks.size + 1)
    val font = MaterialTheme.typography.labelMedium.fontFamily
    Spacer(
        modifier.graphicsLayer { }.drawWithCache {
            val r = size.minDimension / 2
            val centre = Offset(size.width / 2, size.height / 2)
            val redAt = scale.redFrom?.let(scale::fraction)
            val textSize = (r * if (scale.marks.size > 9) 0.12f else 0.15f).toSp()
            val labels = scale.marks.map { mark ->
                val at = scale.fraction(mark.value)
                val color = if (redAt != null && at >= redAt - 0.001f) red else ink
                // Numbers whatever the font size setting: they have their places on the dial.
                measurer.measure(mark.text, TextStyle(color = color, fontSize = textSize, fontWeight = FontWeight.Bold, fontFamily = font)) to
                    onDial(centre, r * 0.64f, at)
            }
            val ticks = (scale.marks.size - 1).coerceAtLeast(1) * scale.minor
            val ringStroke = Stroke(r * 0.03f)
            val redStroke = Stroke(r * 0.055f)
            onDrawBehind {
                drawCircle(face, r - 1, centre)
                drawCircle(ring, r - ringStroke.width / 2, centre, style = ringStroke)
                if (redAt != null) drawArc(red, 135f + DIAL_SWEEP * redAt, DIAL_SWEEP * (1 - redAt), false,
                    Offset(centre.x - r * 0.88f, centre.y - r * 0.88f), Size(r * 1.76f, r * 1.76f), style = redStroke)
                for (i in 0..ticks) {
                    val at = i / ticks.toFloat()
                    val major = i % scale.minor == 0
                    drawLine(if (redAt != null && at >= redAt - 0.001f) red else ink, onDial(centre, r * 0.91f, at),
                        onDial(centre, r * if (major) 0.79f else 0.85f, at), strokeWidth = r * if (major) 0.026f else 0.012f)
                }
                for ((label, at) in labels) drawText(label, topLeft = Offset(at.x - label.size.width / 2f, at.y - label.size.height / 2f))
            }
        },
    )
}

@Composable
private fun Needle(fraction: Float?, peak: Float?, modifier: Modifier) {
    val red = LocalCarColors.current.warning
    val hub = MaterialTheme.colorScheme.surfaceContainerHighest
    val edge = MaterialTheme.colorScheme.outline
    Canvas(modifier) {
        val r = size.minDimension / 2
        val centre = Offset(size.width / 2, size.height / 2)
        if (peak != null) drawLine(red, onDial(centre, r * 0.80f, peak), onDial(centre, r * 0.95f, peak), strokeWidth = r * 0.03f)
        if (fraction != null) {
            val tip = onDial(centre, r * 0.80f, fraction)
            // The short end past the hub.
            val tail = Offset(centre.x - (tip.x - centre.x) * 0.22f, centre.y - (tip.y - centre.y) * 0.22f)
            drawLine(red, tail, tip, strokeWidth = r * 0.04f, cap = StrokeCap.Round)
        }
        drawCircle(hub, r * 0.1f, centre)
        drawCircle(edge, r * 0.1f, centre, style = Stroke(r * 0.015f))
        if (fraction != null) drawCircle(red, r * 0.04f, centre)
    }
}

/**
 * A rising row of blocks with amber and red at the end, and the scale's numbers under it where
 * there is the height. Redrawn only when another block lights.
 */
@Composable
internal fun BlockGauge(value: Float?, scale: GaugeScale, modifier: Modifier = Modifier, numbers: Boolean = true) {
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val width = with(density) { maxWidth.toPx() }
        val count = blockCount(width, with(density) { 12.dp.toPx() }, with(density) { 5.dp.toPx() })
        val labelled = numbers && maxHeight >= 44.dp
        val label = 16.dp
        Column(Modifier.fillMaxSize()) {
            Blocks(value?.let { litBlocks(scale.fraction(it), count) } ?: 0, count, scale.redFrom?.let(scale::fraction), Modifier.fillMaxWidth().weight(1f))
            if (labelled) BlockNumbers(scale, Modifier.fillMaxWidth().height(label))
        }
    }
}

@Composable
private fun Blocks(lit: Int, count: Int, redAt: Float?, modifier: Modifier) {
    val normal = LocalCarColors.current.running
    val amber = LocalCarColors.current.yellow
    val red = LocalCarColors.current.warning
    Canvas(modifier) {
        val gap = size.width / count * 0.25f
        val width = (size.width - gap * (count - 1)) / count
        for (i in 0 until count) {
            val position = i / count.toFloat()
            val color = when (blockZone(position, redAt)) { BlockZone.NORMAL -> normal; BlockZone.AMBER -> amber; BlockZone.RED -> red }
            val height = size.height * blockHeight((i + 1f) / count)
            drawRect(if (i < lit) color else color.copy(alpha = 0.18f), Offset(i * (width + gap), size.height - height), Size(width, height))
        }
    }
}

/** The numbers of [scale], each under its place in the row. */
@Composable
private fun BlockNumbers(scale: GaugeScale, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val red = LocalCarColors.current.warning
    val measurer = rememberTextMeasurer(scale.marks.size + 1)
    val font = MaterialTheme.typography.labelMedium.fontFamily
    Spacer(
        modifier.drawWithCache {
            val textSize = (size.height * 0.75f).toSp()
            val labels = scale.marks.map { mark ->
                val at = scale.fraction(mark.value)
                val tone = if (scale.redFrom != null && mark.value >= scale.redFrom) red else color
                val text = measurer.measure(mark.text, TextStyle(color = tone, fontSize = textSize, fontFamily = font))
                text to (at * size.width - text.size.width / 2f).coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f))
            }
            onDrawBehind {
                // Only those that don't run into the one before.
                var free = 0f
                for ((text, x) in labels) if (x >= free) { drawText(text, topLeft = Offset(x, 0f)); free = x + text.size.width + 4.dp.toPx() }
            }
        },
    )
}
