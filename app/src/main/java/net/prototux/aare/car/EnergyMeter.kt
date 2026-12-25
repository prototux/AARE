package net.prototux.aare.car

/**
 * What an electric car uses, as far as its battery's level tells. [powerW]: now, below 0 while it takes
 * energy in; null until the level has moved twice. [usedWh] over [drivenM], both since the car was connected,
 * without what it charged standing still.
 */
data class EnergyUse(val powerW: Float?, val usedWh: Int, val drivenM: Float) {
    /** kWh per 100 km; null for so short a drive that it says little, or one that gave more back than it took. */
    val per100Km: Float? get() = if (drivenM >= SHORTEST_M && usedWh > 0) usedWh * 100f / drivenM else null

    private companion object {
        const val SHORTEST_M = 2_000f
    }
}

/**
 * Works out [EnergyUse] from the battery's level and the speed: cars send the energy that is left, and no
 * power. The level is counted from one change to another, never from in between, so it comes out right for a car
 * that counts in single Wh as for one that counts in hundreds, only later. Times in ms, any clock.
 */
internal class EnergyMeter {
    private class Change(val at: Long, val wh: Int)

    private var wh: Int? = null
    /** The latest changes of the level, oldest first. */
    private val changes = ArrayDeque<Change>()
    private var usedWh = 0
    private var drivenM = 0f
    private var speed = 0f
    private var speedAt: Long? = null

    fun speed(metersPerSecond: Float, at: Long) {
        drive(at)
        speed = metersPerSecond
    }

    fun level(newWh: Int, at: Long) {
        drive(at)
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
        return (from.wh - to.wh) * 3_600_000f / span
    }

    /** The way since the last call, at the speed the car had: it may send that only when it changes. */
    private fun drive(at: Long) {
        speedAt?.let { drivenM += speed * (at - it).coerceIn(0, LONGEST_MS) / 1000f }
        speedAt = at
    }

    private companion object {
        /** Long enough to be steady, short enough to follow the foot. */
        const val WINDOW_MS = 20_000L
        const val SHORTEST_MS = 5_000L
        const val QUIET_MS = 60_000L
        /** What was before a gap like this says nothing of now. */
        const val GAP_MS = 10 * 60_000L
        const val LONGEST_MS = 30_000L
        const val STANDING = 0.5f
    }
}
