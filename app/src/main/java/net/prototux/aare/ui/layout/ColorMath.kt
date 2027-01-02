package net.prototux.aare.ui.layout

import kotlin.math.abs
import kotlin.math.roundToInt
import net.prototux.aare.ui.car.CARD_SWATCHES
import net.prototux.aare.ui.car.opacityOf
import net.prototux.aare.ui.car.withOpacity

/** Picks [swatchArgb] while keeping the current non-zero opacity (or 100 % when starting fresh / invisible). */
internal fun pickSwatchColor(currentArgb: Int?, swatchArgb: Int): Int {
    val pct = currentArgb?.let(::opacityOf)?.takeIf { it > 0 } ?: 100
    return withOpacity(swatchArgb, pct)
}

/** True when [argb] is set and its RGB does not match any preset in [swatches]. */
internal fun isCustomCardColor(argb: Int?, swatches: List<Int> = CARD_SWATCHES): Boolean =
    argb != null && swatches.none { (it and 0x00FFFFFF) == (argb and 0x00FFFFFF) }

/** Hue (0..360), saturation (0..1) and value/brightness (0..1) for the phone custom colour picker. */
internal data class HsvColor(val hue: Float, val saturation: Float, val value: Float)

internal fun argbToHsv(argb: Int): HsvColor {
    val r = ((argb ushr 16) and 0xFF) / 255f
    val g = ((argb ushr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val d = max - min
    val h = when {
        d == 0f -> 0f
        max == r -> 60f * (((g - b) / d) % 6f)
        max == g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val s = if (max == 0f) 0f else d / max
    return HsvColor(h, s, max)
}

internal fun hsvToArgb(hue: Float, saturation: Float, value: Float, opacityPercent: Int = 100): Int {
    val h = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)
    val c = v * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = v - c
    val (rf, gf, bf) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val r = ((rf + m) * 255f).roundToInt().coerceIn(0, 255)
    val g = ((gf + m) * 255f).roundToInt().coerceIn(0, 255)
    val b = ((bf + m) * 255f).roundToInt().coerceIn(0, 255)
    return withOpacity((r shl 16) or (g shl 8) or b, opacityPercent)
}
