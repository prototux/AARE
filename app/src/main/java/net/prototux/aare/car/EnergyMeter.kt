package net.prototux.aare.car

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What an electric car uses, as far as its battery's level tells. [powerW]: now, below 0 while it takes
 * energy in; null until the level has moved twice. [usedWh] over [drivenM], both since the car was connected,
 * without what it charged standing still. [stepWh]: the steps the level comes in where they are large, or 0;
 * the power is then the average of some minutes.
 */
data class EnergyUse(val powerW: Float?, val usedWh: Int, val drivenM: Float, val stepWh: Int = 0) {
    /** kWh per 100 km; null for so short a drive that it says little, or one that gave more back than it took. */
    val per100Km: Float? get() = if (drivenM >= SHORTEST_M && usedWh > 0 && usedWh >= FEWEST_STEPS * stepWh) usedWh * 100f / drivenM else null

    private companion object {
        const val SHORTEST_M = 2_000f
        const val FEWEST_STEPS = 5
    }
}

/**
 * Works out [EnergyUse] from the battery's level and the speed: cars send the energy that is left, and no
 * power. The level is counted from one change to another, never from in between, so it comes out right for a car
 * that counts in single Wh as for one that counts in hundreds, only later. Times in ms, any clock.
 *
 * Some cars know their level only to half a percent, 560 Wh in a Ford F-150 Lightning, and send that as Wh of
 * whatever a full battery holds just then. It wavers by a step, and climbs by a few in the first minutes on
 * the road: that is neither charging nor braking. Those are counted in steps ([HalfPercents]).
 */
internal class EnergyMeter {
    private val byWh = SingleWh()
    private val byHalfPercent = HalfPercents()
    /** Every level so far was a whole number of half percents. */
    private var halves = true
    private var drivenM = 0f
    private var speed = 0f
    private var speedAt: Long? = null
    private var movedAt = Long.MIN_VALUE

    /** Below 0 in reverse. */
    fun speed(metersPerSecond: Float, at: Long) {
        drive(at)
        speed = abs(metersPerSecond)
        if (speed > STANDING) movedAt = at
    }

    /** [capacityWh]: what the battery holds when full, as the car has it. */
    fun level(newWh: Int, at: Long, capacityWh: Int? = null) {
        drive(at)
        byWh.level(newWh, at)
        val step = (capacityWh ?: 0) / 200f
        val steps = if (step > 0) (newWh / step).roundToInt() else 0
        // Both are rounded to whole Wh.
        if (step <= 0 || abs(newWh - steps * step) > 1.1f) halves = false
        if (halves) byHalfPercent.level(steps, step, at)
    }

    fun use(now: Long) = if (halves) byHalfPercent.use(now) else byWh.use(now)

    /** The way since the last call, at the speed the car had: it may send that only when it changes. */
    private fun drive(at: Long) {
        speedAt?.let { drivenM += speed * (at - it).coerceIn(0, LONGEST_MS) / 1000f }
        speedAt = at
        if (speed > STANDING) movedAt = at
    }

    private class Change(val at: Long, val level: Int)

    private inner class SingleWh {
        private var wh: Int? = null
        /** The latest changes of the level, oldest first. */
        private val changes = ArrayDeque<Change>()
        private var usedWh = 0

        fun level(newWh: Int, at: Long) {
            val before = wh
            wh = newWh
            if (before == null || before == newWh) return
            // More than before while it stands is a charger's doing; on the road the brakes gave it back.
            if (newWh < before || speed > STANDING) usedWh += before - newWh
            if (changes.isNotEmpty() && at - changes.last().at !in 0..GAP_MS) changes.clear()
            changes.addLast(Change(at, newWh))
            while (changes.size > 2 && changes[1].at <= at - WINDOW_MS) changes.removeFirst()
        }

        fun use(now: Long) = EnergyUse(power(now), usedWh, drivenM)

        private fun power(now: Long): Float? {
            if (changes.size < 2) return null
            val (from, to) = changes.first() to changes.last()
            val span = to.at - from.at
            if (span < SHORTEST_MS) return null
            // No change for much longer than they were apart: next to nothing is used any more.
            if (now - to.at > maxOf(QUIET_MS, 3 * span / (changes.size - 1))) return 0f
            return (from.level - to.level) * WH_PER_MS / span
        }
    }

    private inner class HalfPercents {
        private var level: Int? = null
        private var stepWh = 0f
        /** When the level got a step further than ever since it last turned, oldest first. */
        private val further = ArrayDeque<Change>()
        private var falling = true
        /** The highest level of this drive, and the way there: what was used before it doesn't show. */
        private var highest = Int.MIN_VALUE
        private var highestM = 0f
        /** The level now without its wavering, and the way there. */
        private var steady = Int.MIN_VALUE
        private var steadyM = 0f

        fun level(new: Int, step: Float, at: Long) {
            stepWh = step
            val before = level
            level = new
            if (new > highest) from(new)
            if (before == null || before == new) return
            val falls = new < before
            val last = further.lastOrNull()
            when {
                last == null -> turned(falls, at, new)
                falls == falling -> if (if (falling) new < last.level else new > last.level) { further.addLast(Change(at, new)); steady(new) }
                // One step back is only the level wavering.
                abs(new - last.level) >= 2 -> turned(falls, at, new)
            }
            while (further.size > 2 && abs(further[1].level - new) >= WINDOW_STEPS) further.removeFirst()
            if (charging) from(new)
        }

        fun use(now: Long) = EnergyUse(power(now), ((highest - steady) * stepWh).roundToInt(), steadyM - highestM, stepWh.roundToInt())

        private fun from(level: Int) { highest = level; highestM = drivenM; steady(level) }

        private fun steady(level: Int) { steady = level; steadyM = drivenM }

        private fun turned(falls: Boolean, at: Long, level: Int) {
            falling = falls
            further.clear()
            further.addLast(Change(at, level))
            steady(level)
        }

        /** It has risen by two steps at least while the car stood. */
        private val charging: Boolean get() = !falling && enough && movedAt < further.first().at
        private val enough: Boolean get() = further.size >= 2 && abs(further.first().level - further.last().level) >= 2

        private fun power(now: Long): Float? {
            if (!enough || !falling && !charging) return null
            val (from, to) = further.first() to further.last()
            val average = abs(from.level - to.level) * stepWh * WH_PER_MS / (to.at - from.at).coerceAtLeast(1)
            // The next step is due, and it isn't there: it can't be more than a step in all that time.
            val most = stepWh * WH_PER_MS / (now - to.at).coerceAtLeast(1)
            return minOf(average, most) * if (falling) 1 else -1
        }
    }

    private companion object {
        /** Wh in a ms, as W. */
        const val WH_PER_MS = 3_600_000f
        /** Long enough to be steady, short enough to follow the foot. */
        const val WINDOW_MS = 20_000L
        const val SHORTEST_MS = 5_000L
        const val QUIET_MS = 60_000L
        /** What was before a gap like this says nothing of now. */
        const val GAP_MS = 10 * 60_000L
        const val LONGEST_MS = 30_000L
        const val STANDING = 0.5f
        /** How many half percents a power is taken over: enough for one of them not to matter much. */
        const val WINDOW_STEPS = 3
    }
}
