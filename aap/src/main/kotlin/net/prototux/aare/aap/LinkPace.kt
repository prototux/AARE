package net.prototux.aare.aap

/**
 * How well a wireless link takes what the phone sends, for the log: the pings' round trips, and how long writes were held
 * up because Android's send buffer was full. Together they tell a slow link from a buffer that hides one: what waits in
 * it delays the sound and the picture alike. Any thread.
 */
class LinkPace(private val nanoClock: () -> Long = System::nanoTime) {
    private var lastPingMs: Long? = null
    private var worstPingMs = 0L
    private var heldUpNs = 0L
    /** When the write that is under way began, null between two. */
    private var writingSinceNs: Long? = null

    @Synchronized fun pingAnswered(roundTripMs: Long) {
        lastPingMs = roundTripMs
        worstPingMs = maxOf(worstPingMs, roundTripMs)
    }

    @Synchronized fun writeBegins() { writingSinceNs = nanoClock() }

    @Synchronized fun writeEnded() {
        count(nanoClock())
        writingSinceNs = null
    }

    /**
     * The line for the time since the last call, null when nothing was off in it. [unansweredMs]: how long the oldest ping
     * without an answer waits by now, 0 without one.
     */
    @Synchronized fun line(unansweredMs: Long): String? {
        // A write that hangs right now counts up to here, and from here on for the next line.
        writingSinceNs?.let { val now = nanoClock(); count(now); writingSinceNs = now }
        val worst = maxOf(worstPingMs, unansweredMs)
        val heldUpMs = heldUpNs / 1_000_000
        worstPingMs = 0
        heldUpNs = 0
        if (worst <= SLOW_PING_MS && heldUpMs <= HELD_UP_MS) return null
        return "link: last ping ${lastPingMs?.let { "$it ms" } ?: "unanswered"}, worst $worst ms, " +
            "writes held up $heldUpMs ms in ${EVERY_MS / 1000} s"
    }

    /** A write that returns at once only copied its bytes, however many of them there are. */
    private fun count(now: Long) {
        val took = now - (writingSinceNs ?: return)
        if (took >= AT_ONCE_NS) heldUpNs += took
    }

    companion object {
        const val EVERY_MS = 10_000L
        /** Worth a line above these. */
        const val SLOW_PING_MS = 300L
        const val HELD_UP_MS = 200L
        private const val AT_ONCE_NS = 2_000_000L
    }
}
