package net.prototux.aare.audio

/**
 * What the session does when a capture ended by itself ([CarAudioOut.Ended]). Pure, so every case
 * is tested (CaptureRecoveryTest); CarSession carries the answer out.
 */
object CaptureRecovery {
    sealed interface Action {
        /**
         * Leave the method for the rest of the session and start the next best one. With
         * [moveOther], the other channel moves too (see [CaptureOrder.FAILURE_MOVES_BOTH]).
         */
        data class NextMethod(val moveOther: Boolean) : Action
        /**
         * Start the same method again, as [attempt] says. With [both], on the other channel too:
         * the split methods run both channels on one helper, so one restart covers both.
         */
        data class Restart(val attempt: CaptureRestartLimiter.Attempt, val both: Boolean) : Action
        /** A restart of the method is already waiting, and it covers this channel: nothing more to do. */
        data object Wait : Action
        /**
         * Leave the method for the rest of the session, when it is the forced one. The session
         * carries it out as [NextMethod]; the forced setting is what leaves no other method to
         * take, so the driver is told. [moveOther] as for [NextMethod].
         */
        data class GiveUp(val moveOther: Boolean) : Action
    }

    data class Decision(
        val action: Action,
        /** Keep the failure as this phone's refusal of the method, for the car audio screen. */
        val rememberRefusal: Boolean,
    )

    /**
     * [method] ended as [ended]. [hadWorked]: its source has started in this session, on either
     * channel; always true for [CarAudioOut.Ended.DIED] (the capture that died had started).
     * [forced]: the user forced a method. [restart]: the restart the method's limiter still
     * allows, null when it allows none. [restartPending]: a restart of the method is waiting.
     *
     * A method that died after it worked is started again (its helper died; a new one usually
     * works) and isn't held against it. Once the limiter says no, and for every refusal, it is
     * left and the refusal remembered. A forced method that died after it worked ends in [Action.GiveUp],
     * not in the next method; one refused at its start gets what it got before restarts.
     */
    fun decide(method: CaptureMethod, ended: CarAudioOut.Ended, hadWorked: Boolean, forced: Boolean,
        restart: CaptureRestartLimiter.Attempt?, restartPending: Boolean): Decision {
        val split = method in CaptureOrder.FAILURE_MOVES_BOTH
        val diedAfterWorking = ended == CarAudioOut.Ended.DIED && hadWorked
        return when {
            !diedAfterWorking -> Decision(Action.NextMethod(moveOther = split), rememberRefusal = true)
            restartPending -> Decision(Action.Wait, rememberRefusal = false)
            restart != null -> Decision(Action.Restart(restart, both = split), rememberRefusal = false)
            forced -> Decision(Action.GiveUp(moveOther = split), rememberRefusal = true)
            else -> Decision(Action.NextMethod(moveOther = split), rememberRefusal = true)
        }
    }
}
