package net.prototux.aare.ui.car

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/** A number (or letter) on a scale, at [value]. */
internal data class GaugeMark(val value: Float, val text: String)

/** What a gauge shows: from [min] to [max], numbered at [marks], [minor] ticks to each step, red from [redFrom]. */
internal data class GaugeScale(val min: Float, val max: Float, val marks: List<GaugeMark>, val minor: Int = 5, val redFrom: Float? = null) {
    /** Where [value] is on the scale, 0 to 1. */
    fun fraction(value: Float): Float = if (max <= min) 0f else ((value - min) / (max - min)).coerceIn(0f, 1f)
}

/** A round step (1, 2, 2.5 or 5 times a power of ten) that cuts [span] into at most [steps]. */
internal fun niceStep(span: Float, steps: Int = 8): Float {
    if (span <= 0f || steps <= 0) return 1f
    val raw = span / steps
    val power = 10f.pow(floor(log10(raw)))
    return power * (listOf(1f, 2f, 2.5f, 5f, 10f).firstOrNull { it * power >= raw * 0.999f } ?: 10f)
}

private fun number(v: Float): String = if (v == v.roundToInt().toFloat()) v.roundToInt().toString() else "%.1f".format(v)

/** A scale numbered every [step] from [min]; [divisor] makes the numbers short (thousands of revs). */
internal fun steppedScale(min: Float, max: Float, step: Float, minor: Int = 5, redFrom: Float? = null, divisor: Float = 1f): GaugeScale {
    val count = ((max - min) / step + 0.001f).toInt().coerceAtLeast(1)
    return GaugeScale(min, max, (0..count).map { min + it * step }.map { GaugeMark(it, number(it / divisor)) }, minor, redFrom?.takeIf { it < max })
}

private const val SPEED_STEP = 20f

/** The speedometer: to 220 km/h or 140 mph, further only for a car that goes faster. The last part is red. */
internal fun speedScale(miles: Boolean, value: Float?): GaugeScale {
    val usual = if (miles) 140f else 220f
    val reached = if (value == null || value <= usual) usual else usual + ceil((value - usual) / (2 * SPEED_STEP)) * 2 * SPEED_STEP
    // Labels stay readable: a step twice as wide once there would be too many.
    val step = if (reached / SPEED_STEP > 12) 2 * SPEED_STEP else SPEED_STEP
    // The scale ends on a number, so the ticks are evenly spaced.
    val max = ceil(reached / step) * step
    return steppedScale(0f, max, step, minor = 4, redFrom = max - 2 * SPEED_STEP)
}

/** The rev counter, in thousands, to [rpmMax] and red from [redline]. */
internal fun revScale(rpmMax: Float, redline: Float?): GaugeScale {
    val reached = rpmMax.coerceAtLeast(1000f)
    val step = if (reached > 10_000f) 2000f else 1000f
    val max = ceil(reached / step) * step
    return steppedScale(0f, max, step, redFrom = redline, divisor = 1000f)
}

/** Fuel or battery, from empty to full. */
internal fun fuelScale(): GaugeScale = GaugeScale(0f, 100f, listOf(GaugeMark(0f, "E"), GaugeMark(50f, "½"), GaugeMark(100f, "F")), minor = 4)

/** A share from 0 to 100, such as engine load. */
internal fun percentScale(): GaugeScale = steppedScale(0f, 100f, 25f)

/** The coolant's temperature, in the unit shown. */
internal fun coolantScale(fahrenheit: Boolean): GaugeScale =
    if (fahrenheit) steppedScale(100f, 280f, 90f, minor = 6, redFrom = 230f) else steppedScale(50f, 130f, 40f, minor = 4, redFrom = 110f)

/** Boost, in bar or psi. */
internal fun boostScale(psi: Boolean): GaugeScale =
    if (psi) steppedScale(-15f, 30f, 15f, redFrom = 23f) else steppedScale(-1f, 2f, 1f, redFrom = 1.6f)

/** Range has no known full: a scale that holds what most tanks do, longer for a longer one. */
internal fun rangeScale(miles: Boolean, value: Float?): GaugeScale {
    val usual = if (miles) 400f else 600f
    val max = if (value == null) usual else maxOf(usual, ceil(value / 200f) * 200f)
    return steppedScale(0f, max, max / 4)
}

/** The needle's place, moved only where that is at least a pixel at [radius] over [sweep] degrees. */
internal fun needleStep(fraction: Float, radius: Float, sweep: Float = DIAL_SWEEP): Float {
    val steps = ceil(radius * sweep * PI.toFloat() / 180f).toInt().coerceAtLeast(1)
    return (fraction * steps).roundToInt() / steps.toFloat()
}

/** A dial's scale runs this many degrees, open at the bottom. */
internal const val DIAL_SWEEP = 270f

/** As many blocks as [width] holds at their size, between [MIN_BLOCKS] and [MAX_BLOCKS]. */
internal fun blockCount(width: Float, block: Float, gap: Float): Int = ((width + gap) / (block + gap)).toInt().coerceIn(MIN_BLOCKS, MAX_BLOCKS)

internal const val MIN_BLOCKS = 8
internal const val MAX_BLOCKS = 44

/** How many of [count] blocks are lit. */
internal fun litBlocks(fraction: Float, count: Int): Int = (fraction * count).roundToInt().coerceIn(0, count)

/** The height of the block at [position] (0 to 1) of a rising row, as a share of the tallest. */
internal fun blockHeight(position: Float): Float = 0.25f + 0.75f * position.coerceIn(0f, 1f).pow(1.5f)

internal enum class BlockZone { NORMAL, AMBER, RED }

/** The colour of the block at [position]: red past [redFrom] of the scale, amber just before; without a red end, neither. */
internal fun blockZone(position: Float, redFrom: Float?): BlockZone = when {
    redFrom == null -> BlockZone.NORMAL
    position >= redFrom -> BlockZone.RED
    position >= redFrom - AMBER_PART -> BlockZone.AMBER
    else -> BlockZone.NORMAL
}

private const val AMBER_PART = 0.18f
