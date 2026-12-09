package net.prototux.aare.car

/**
 * When to ask the car again for an audio focus it didn't answer: [firstWaitMs] after the request,
 * then every [retryEveryMs], at most [maxRetries] times. Any answer, or the request being
 * withdrawn, stops it. Not thread-safe; times are from one monotonic clock.
 */
class FocusRetry(
    private val firstWaitMs: Long = 1_000,
    private val retryEveryMs: Long = 2_000,
    private val maxRetries: Int = 15,
    private val refusedWaitMs: Long = 2_000,
    private val maxRefusals: Int = 3,
) {
    sealed interface Action {
        data object None : Action
        /** Ask again, the same way. */
        data object Ask : Action
        /** Release, then ask again. */
        data object Rearm : Action
        /** No answer after [asked] requests: stop asking. */
        data class GiveUp(val asked: Int) : Action
    }

    private var nextAtMs: Long? = null
    private var retries = 0
    private var refusals = 0
    /** A [Action.Rearm]'s RELEASE is out: its LOSS answer isn't a refusal. */
    private var rearmRelease = false

    /** [withRelease]: a RELEASE went out just before the request, so a LOSS may answer it, not refuse. */
    fun onRequested(nowMs: Long, withRelease: Boolean = false) {
        // refusals stay: they count for the whole request, until it's granted or withdrawn.
        retries = 0
        rearmRelease = withRelease
        nextAtMs = nowMs + firstWaitMs
    }

    /** A request is out without an answer yet. */
    val awaitingAnswer: Boolean get() = nextAtMs != null

    /** The car granted the focus: later refusals count from zero again. */
    fun onGranted() { refusals = 0 }

    /** Whether a LOSS now answers a [Action.Rearm]'s RELEASE (once). */
    fun takeRearmRelease(): Boolean = rearmRelease.also { rearmRelease = false }

    /**
     * The car answered a request still wanted with a plain LOSS: right after the phone's mic closed
     * (voice typing) the Mazda sometimes refuses once, and the music would play into silence. Ask
     * again after [refusedWaitMs], at most [maxRefusals] times per request (asking again while it's still wanted doesn't start
     * the count over; a grant or a withdrawal does). After [onAnswered].
     * Returns whether it will ask again.
     */
    fun onRefused(nowMs: Long): Boolean {
        if (refusals >= maxRefusals) return false
        refusals++
        retries = 0
        nextAtMs = nowMs + refusedWaitMs
        return true
    }

    /** Stops asking. Returns how many requests it took, when it took more than one. */
    fun onAnswered(): Int? {
        val asked = if (nextAtMs != null && retries > 0) retries + 1 else null
        nextAtMs = null
        rearmRelease = false
        return asked
    }

    fun onWithdrawn() { nextAtMs = null; rearmRelease = false; refusals = 0 }

    /** Not now: check again in [retryEveryMs], without counting it as a retry. */
    fun postpone(nowMs: Long) {
        if (nextAtMs != null) nextAtMs = nowMs + retryEveryMs
    }

    fun due(nowMs: Long): Action {
        val at = nextAtMs ?: return Action.None
        if (nowMs < at) return Action.None
        if (retries >= maxRetries) {
            nextAtMs = null
            return Action.GiveUp(asked = retries + 1)
        }
        retries++
        nextAtMs = nowMs + retryEveryMs
        if (retries > 1) rearmRelease = true
        return if (retries == 1) Action.Ask else Action.Rearm
    }

    /** When [due] can next have something to do, or null when there's nothing to wait for. */
    fun nextCheckAtMs(): Long? = nextAtMs
}
