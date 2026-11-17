package net.prototux.aare.car

import kotlin.math.abs

/**
 * A mapping from the head unit's raw touch coordinates to the video frame's pixels, learnt from the
 * driver touching four targets on the car screen: `frame = raw * scale + offset`, per axis.
 *
 * Head units report touches in their own panel's resolution and not every one declares it correctly
 * (a wrong or missing touch panel size, a scaled panel…), so taps land away from where the driver
 * pressed. [TouchMapper] guesses from the declared panel; this replaces the guess with what the car
 * actually reported. Stored per head unit (see [net.prototux.aare.Settings]).
 */
data class TouchCalibration(
    val xScale: Float,
    val xOffset: Float,
    val yScale: Float,
    val yOffset: Float,
) {
    fun frameX(raw: Int): Float = raw * xScale + xOffset
    fun frameY(raw: Int): Float = raw * yScale + yOffset

    /** `xScale,xOffset,yScale,yOffset`, for the settings. */
    fun encode(): String = "$xScale,$xOffset,$yScale,$yOffset"

    companion object {
        /** Parses [encode]'s output; null when it is missing or malformed. */
        fun decode(text: String?): TouchCalibration? {
            val parts = text?.split(',') ?: return null
            if (parts.size != 4) return null
            val v = parts.map { it.toFloatOrNull() ?: return null }
            if (v.any { !it.isFinite() }) return null
            return TouchCalibration(v[0], v[1], v[2], v[3])
        }

        /**
         * Fits the mapping from taps: [raw] is what the car reported and [expected] where the target
         * was drawn, in the same order. Least squares per axis, so one slightly crooked tap does not
         * spoil the result. Null when the taps cannot define a usable mapping (all in one column or
         * row, or a tap so far from its target that the fit is nonsense): the caller asks again.
         */
        fun fit(raw: List<Pair<Int, Int>>, expected: List<Pair<Float, Float>>, maxError: Float): TouchCalibration? {
            if (raw.size < 2 || raw.size != expected.size) return null
            fun axis(r: (Int) -> Float, e: (Int) -> Float): Pair<Float, Float>? {
                val n = raw.size.toDouble()
                var sr = 0.0
                var se = 0.0
                var srr = 0.0
                var sre = 0.0
                for (i in raw.indices) {
                    val rv = r(i).toDouble()
                    val ev = e(i).toDouble()
                    sr += rv; se += ev; srr += rv * rv; sre += rv * ev
                }
                val den = n * srr - sr * sr
                if (abs(den) < 1e-6) return null
                val a = (n * sre - sr * se) / den
                val b = (se - a * sr) / n
                // A panel never maps to the frame with a negative or absurd scale: that is a bad tap.
                if (!a.isFinite() || !b.isFinite() || a <= 0.0 || a > 1000.0) return null
                return a.toFloat() to b.toFloat()
            }
            val xs = axis({ raw[it].first.toFloat() }, { expected[it].first }) ?: return null
            val ys = axis({ raw[it].second.toFloat() }, { expected[it].second }) ?: return null
            val calibration = TouchCalibration(xs.first, xs.second, ys.first, ys.second)
            for (i in raw.indices) {
                if (abs(calibration.frameX(raw[i].first) - expected[i].first) > maxError) return null
                if (abs(calibration.frameY(raw[i].second) - expected[i].second) > maxError) return null
            }
            return calibration
        }
    }
}
