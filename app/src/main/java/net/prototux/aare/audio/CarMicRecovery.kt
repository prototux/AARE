package net.prototux.aare.audio

/**
 * What the car's mic for phone apps does once its helper is gone ([CarMicForApps]). Pure, so every
 * case is tested (CarMicRecoveryTest).
 */
object CarMicRecovery {
    sealed interface Action {
        /** Bind the helper again, as [attempt] says. */
        data class Rebind(val attempt: CaptureRestartLimiter.Attempt) : Action
        /** Leave phone apps the phone's mic, until the feature is turned on again or the next session. */
        data object Off : Action
    }

    /**
     * [enabled]: the feature is still wanted. [died]: the helper went by itself, not because it was
     * let go. [attempt]: the rebind the limiter still allows, null when it allows none.
     */
    fun decide(enabled: Boolean, died: Boolean, attempt: CaptureRestartLimiter.Attempt?): Action =
        if (enabled && died && attempt != null) Action.Rebind(attempt) else Action.Off
}

/**
 * The one waiting rebind of [CarMicForApps], under the limits a dying capture has
 * ([CaptureRestartLimiter]). [postDelayed] and [remove] are its handler's, so [rebind] runs on the
 * thread that calls this: not thread-safe, that one thread only. [now] is elapsedRealtime.
 */
internal class CarMicRebinder(
    now: () -> Long,
    private val postDelayed: (Runnable, Long) -> Unit,
    private val remove: (Runnable) -> Unit,
    private val rebind: () -> Unit,
) {
    private val limiter = CaptureRestartLimiter(now)
    private val task = Runnable { pending = false; rebind() }

    /** A rebind waits for its delay. */
    var pending = false
        private set

    /** The helper died: schedules the rebind [CarMicRecovery] allows, and returns it. */
    fun onHelperDied(enabled: Boolean): CarMicRecovery.Action {
        val action = CarMicRecovery.decide(enabled, died = true, attempt = limiter.next())
        if (action is CarMicRecovery.Action.Rebind) {
            limiter.record()
            remove(task)
            postDelayed(task, action.attempt.delayMs)
            pending = true
        }
        return action
    }

    /** Drops the waiting rebind, if any: the feature was turned off, or the session ended. */
    fun cancel() {
        remove(task)
        pending = false
    }
}
