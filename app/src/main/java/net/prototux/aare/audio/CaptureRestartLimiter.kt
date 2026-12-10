package net.prototux.aare.audio

/**
 * Caps the restarts of one capture method that keeps dying, or the rebinds of the car mic for phone
 * apps ([CarMicRebinder]): at most [MAX] in any [WINDOW_MS], each after a longer wait, so a helper
 * that can't stay up ends in the next method (or off) instead of a loop.
 * Pure ([now] is elapsedRealtime in the session). Not thread-safe: one thread per instance.
 */
class CaptureRestartLimiter(private val now: () -> Long) {
    /** The [number]th restart of the window (from 1), to start after [delayMs]. */
    data class Attempt(val number: Int, val delayMs: Long)

    private val times = ArrayDeque<Long>()

    /** The restart [record] would count, or null when the window is full. Counts nothing itself. */
    fun next(): Attempt? {
        val t = now()
        while (times.isNotEmpty() && t - times.first() >= WINDOW_MS) times.removeFirst()
        return DELAYS_MS.getOrNull(times.size)?.let { Attempt(times.size + 1, it) }
    }

    /** Counts a restart decided now. */
    fun record() { times.addLast(now()) }

    companion object {
        const val WINDOW_MS = 60_000L
        /** The wait before each restart of a window; its size is the cap. */
        val DELAYS_MS = listOf(500L, 1_000L, 2_000L)
        val MAX = DELAYS_MS.size
    }
}
