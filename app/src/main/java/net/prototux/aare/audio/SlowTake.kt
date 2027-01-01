package net.prototux.aare.audio

/**
 * Notices a car that takes the sound far slower than it plays. It still answers, so its stream
 * looks alive, while most of the sound never gets to it and the driver hears next to nothing.
 *
 * Seen on a Ford F-150 Lightning (SYNC 4): a music stream that starts within 2.4 s of the end of the
 * last one is taken at a sixth of its speed (3.9 messages a second where 23.4 are due) until it
 * ends, however long that is. After 5.7 s and more, never.
 *
 * Two windows in a row, each with some answers but less than half, and no room at its end: a Wi-Fi
 * link that stalls gives none at all and then all of them at once. Capture thread.
 *
 * Only for the connection log: the stream goes on as it is.
 *
 * @param chunkMs the length of one message's sound.
 */
internal class SlowTake(chunkMs: Double) {
    /** How many messages a window has, in real time. */
    val due = (WINDOW_MS / chunkMs).toInt()
    /** How many of them the car took in the last window. */
    var taken = 0
        private set
    private var windowStart = 0L
    private var ackedThen = 0
    private var slowWindows = 0
    private var found = false

    /** A stream starts, at [now] (ms). */
    fun started(now: Long) {
        windowStart = now
        ackedThen = 0
        slowWindows = 0
        found = false
    }

    /**
     * Each message: how many messages of this stream the car has [acked] so far, and whether it has
     * no room for more ([full]). True once per stream, when it is too slow.
     */
    fun tooSlow(now: Long, acked: Int, full: Boolean): Boolean {
        if (found || now - windowStart < WINDOW_MS) return false
        taken = acked - ackedThen
        windowStart = now
        ackedThen = acked
        slowWindows = if (full && taken > 0 && taken < due / 2) slowWindows + 1 else 0
        found = slowWindows == WINDOWS
        return found
    }

    companion object {
        const val WINDOW_MS = 3_000L
        private const val WINDOWS = 2
    }
}
