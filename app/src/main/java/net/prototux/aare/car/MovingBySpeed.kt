package net.prototux.aare.car

import kotlin.math.abs

/**
 * Whether the car is moving, from whatever tells its speed: some cars never say it's being driven,
 * or always say "unrestricted", and the driving limits must come on all the same.
 *
 * The best source with a recent reading counts, the others are ignored: a phone's GPS drifts a
 * little while the wheels say the car stands still. It counts as moving until [HOLD_MS] after the
 * last reading above the source's limit, so the screen doesn't flip in stop-and-go traffic.
 * Times are elapsedRealtime. One thread.
 */
internal class MovingBySpeed {
    /** Best first, with the speed (m/s) from which it means moving. */
    enum class Source(val limit: Float) { WHEELS(0.5f), CAR_GPS(1.5f), PHONE_GPS(1.5f) }

    private val readAt = arrayOfNulls<Long>(Source.entries.size)
    private var movedAt: Long? = null

    fun reading(source: Source, metresPerSecond: Float, now: Long) {
        if (!metresPerSecond.isFinite()) return
        readAt[source.ordinal] = now
        if (Source.entries.any { it < source && fresh(it, now) }) return
        // Negative: some cars report reversing so.
        if (abs(metresPerSecond) >= source.limit) movedAt = now
    }

    fun moving(now: Long): Boolean = movedAt?.let { now - it < HOLD_MS } == true

    /** The car itself gives no speed, or stopped: only the phone's GPS can tell. */
    fun needsPhoneGps(now: Long): Boolean = !fresh(Source.WHEELS, now) && !fresh(Source.CAR_GPS, now)

    private fun fresh(source: Source, now: Long): Boolean = readAt[source.ordinal]?.let { now - it < FRESH_MS } == true

    companion object {
        const val FRESH_MS = 5_000L
        /** Longer than [FRESH_MS]: when the car's readings stop, the phone's GPS has time to take over. */
        const val HOLD_MS = 10_000L
    }
}
