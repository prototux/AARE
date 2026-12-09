package net.prototux.aare.car

/**
 * At connection a car can answer that it shows its own screen (its reverse camera is up), then
 * switch to the projection without saying so: black until the driver goes to the car's own screen
 * and back. Asked again, it hands the screen over (vehicles.json `askProjectionSeconds`).
 *
 * Until the session's first projected focus, and for [windowMs] from the video's start, this says
 * when to ask again. Not after the driver asked for the car's own screen. Times are one clock (ms).
 */
class StartFocusAsk(private val windowMs: Long = 60_000L, val everyMs: Long = 5_000L) {
    private var startMs = -1L
    @Volatile private var done = false

    /** The video started: the window opens. A later restart in the same session doesn't reopen it. */
    fun videoStarted(nowMs: Long) { if (startMs < 0) startMs = nowMs }

    /** The car showed the projection, or the driver asked for the car's own screen: no more asking. Any thread. */
    fun stop() { done = true }

    val stopped: Boolean get() = done

    /** Whether the video has started; before it, there is nothing to ask about yet. */
    val started: Boolean get() = startMs >= 0

    /** Whether to ask now, the car having said it shows its own screen. */
    fun shouldAsk(nowMs: Long): Boolean = !done && startMs >= 0 && nowMs - startMs < windowMs

    fun secondsIn(nowMs: Long): Long = (nowMs - startMs).coerceAtLeast(0) / 1000

    val windowSeconds: Long get() = windowMs / 1000
}
