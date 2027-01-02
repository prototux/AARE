package net.prototux.aare.aap.wireless

/**
 * Our own WifiStartRequest, to a head unit that sends none after the version exchange: when it goes out, and until
 * when its answer is worth keeping the link for. The rules only; [WirelessBootstrap] sends and hangs up. Times are in
 * ms on the caller's clock.
 */
internal class PhoneStart(
    /** When the head unit's version was answered. */
    private val answeredAt: Long,
    /** How long it gets to start by itself; 0: it isn't asked. */
    delayMs: Long,
    private val retryMs: Long,
    private val limitMs: Long,
    /** A head unit that takes this long to answer isn't going to: a new link is the better try. */
    private val unansweredMs: Long,
    /**
     * Whether a "not yet" is waited out, [limitMs] at most. Otherwise asking keeps the link no longer than not asking
     * would: what helps a head unit that is stuck may be a new link, which then mustn't come any later.
     */
    private val patient: Boolean,
) {
    /** When the next one goes out; [NEVER] for none. */
    var dueAt: Long = if (delayMs > 0) answeredAt + delayMs else NEVER
        private set
    private var firstAt: Long? = null
    private var lastAt = 0L
    private var notYet = false

    val asked: Boolean get() = firstAt != null

    /** Until when the link is kept for it, whatever else came or didn't; 0 for no longer than usual. */
    val worthUntil: Long
        get() {
            val first = firstAt ?: return 0
            return when {
                !patient -> 0
                notYet -> first + limitMs
                else -> lastAt + unansweredMs
            }
        }

    fun sent(now: Long) {
        firstAt = firstAt ?: now
        lastAt = now
        notYet = false
        dueAt = NEVER
    }

    /** The head unit says it can't start yet. Whether it's asked again. */
    fun notYet(now: Long): Boolean {
        val first = firstAt ?: return false
        notYet = true
        val again = now - first <= limitMs
        dueAt = if (again) now + retryMs else NEVER
        return again
    }

    /** The head unit started by itself. */
    fun notNeeded() {
        dueAt = NEVER
    }

    fun waitedMs(now: Long): Long = now - answeredAt

    companion object {
        const val NEVER = Long.MAX_VALUE
    }
}
