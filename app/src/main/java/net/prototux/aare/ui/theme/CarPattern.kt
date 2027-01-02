package net.prototux.aare.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** [Pattern.CURVES] made from colours that aren't the theme's background: only a tint of each. */
internal const val CURVES_TINT = 0.07f

/** [Pattern.CURVES] made from the theme's own backdrop colours, which its text is made to read on. */
internal const val CURVES_BACKDROP = 0.55f

/** How strong each pattern is: a few percent, so text on it reads as on the plain colour. */
internal fun patternAlpha(pattern: Pattern): Float = when (pattern) {
    Pattern.NONE -> 0f
    Pattern.CONTOURS -> 0.055f // thin lines, few pixels
    Pattern.WEAVE -> 0.03f // half of all pixels
    Pattern.BRUSHED -> 0.045f // one pixel rows
    Pattern.CURVES -> CURVES_TINT
}

/** Light marks on a dark colour, dark ones on a light one. */
internal fun patternInk(base: Color): Color = if (base.luminance() > 0.35f) Color.Black else Color.White

/** The height lines: closed, wobbly rings around two places, [spacing] apart, up to [MAX_RINGS] around each. */
internal fun contourRings(width: Float, height: Float, spacing: Float): List<List<Offset>> {
    if (width <= 0f || height <= 0f || spacing <= 0f) return emptyList()
    val reach = hypot(width, height) * 0.6f
    val count = (reach / spacing).toInt().coerceIn(1, MAX_RINGS)
    val step = max(spacing, reach / MAX_RINGS)
    return listOf(Offset(width * 0.18f, height * 0.28f) to 0.0, Offset(width * 0.86f, height * 0.82f) to 2.1).flatMap { (centre, phase) ->
        (1..count).map { ring ->
            val radius = ring * step
            List(RING_POINTS) { i ->
                val a = i * 2 * PI / RING_POINTS
                val r = radius * (1 + 0.10 * sin(3 * a + phase + ring * 0.35) + 0.05 * sin(5 * a - phase))
                Offset(centre.x + (r * cos(a)).toFloat(), centre.y + (r * sin(a)).toFloat())
            }
        }
    }
}

internal const val MAX_RINGS = 12
private const val RING_POINTS = 64

/**
 * [pattern] behind the content, over a surface of colour [base]. [tones] and [toneAlpha] are for the
 * curves only. Made once for a size: the paths, the tile and the brushes are kept by the draw cache.
 */
internal fun Modifier.carPattern(pattern: Pattern, base: Color, tones: List<Color> = emptyList(), toneAlpha: Float = CURVES_TINT): Modifier {
    if (pattern == Pattern.NONE) return this
    val ink = patternInk(base).copy(alpha = patternAlpha(pattern))
    return drawWithCache {
        when (pattern) {
            Pattern.CONTOURS -> contours(ink)
            Pattern.WEAVE -> weave(ink)
            Pattern.BRUSHED -> brushed(ink)
            else -> curves(tones.ifEmpty { listOf(patternInk(base)) }, toneAlpha)
        }
    }
}

private fun CacheDrawScope.contours(ink: Color): DrawResult {
    val path = Path()
    for (ring in contourRings(size.width, size.height, 44.dp.toPx())) {
        path.moveTo(ring[0].x, ring[0].y)
        for (i in 1 until ring.size) path.lineTo(ring[i].x, ring[i].y)
        path.close()
    }
    val stroke = Stroke(1.dp.toPx())
    return onDrawBehind { drawPath(path, ink, style = stroke) }
}

private fun tile(width: Int, height: Int, draw: (Canvas) -> Unit): Brush {
    val image = ImageBitmap(width, height)
    draw(Canvas(image))
    return ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
}

private fun CacheDrawScope.weave(ink: Color): DrawResult {
    val half = 6.dp.toPx().roundToInt().coerceAtLeast(2)
    val paint = Paint().apply { color = ink }
    val brush = tile(half * 2, half * 2) {
        val h = half.toFloat()
        it.drawRect(0f, 0f, h, h, paint)
        it.drawRect(h, h, h * 2, h * 2, paint)
    }
    return onDrawBehind { drawRect(brush) }
}

private fun CacheDrawScope.brushed(ink: Color): DrawResult {
    val unit = 1.dp.toPx().coerceAtLeast(1f)
    val paint = Paint().apply { color = ink }
    val brush = tile((90 * unit).roundToInt(), (7 * unit).roundToInt()) {
        it.drawRect(0f, unit, 62 * unit, 2 * unit, paint)
        it.drawRect(24 * unit, 4 * unit, 90 * unit, 5 * unit, paint)
    }
    return onDrawBehind { drawRect(brush) }
}

private fun CacheDrawScope.curves(tones: List<Color>, alpha: Float): DrawResult {
    val spots = listOf(Offset(0.22f, 0.20f) to 0.55f, Offset(0.80f, 0.78f) to 0.60f, Offset(0.88f, 0.08f) to 0.40f, Offset(0.08f, 0.95f) to 0.45f)
    val reach = max(size.width, size.height)
    val blobs = spots.mapIndexed { i, (at, r) ->
        val centre = Offset(at.x * size.width, at.y * size.height)
        val radius = (r * reach).coerceAtLeast(1f)
        // The backdrop's first colour is what is already there: start with the next one.
        val tone = tones[(i + 1) % tones.size].copy(alpha = alpha)
        Brush.radialGradient(listOf(tone, tone.copy(alpha = alpha * 0.6f), tone.copy(alpha = 0f)), centre, radius) to (centre to radius)
    }
    return onDrawBehind {
        for ((brush, place) in blobs) drawOval(brush, Offset(place.first.x - place.second, place.first.y - place.second), Size(place.second * 2, place.second * 2))
    }
}
