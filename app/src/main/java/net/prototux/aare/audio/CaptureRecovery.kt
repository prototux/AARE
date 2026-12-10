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
        /** Start the same method again. Not returned yet. */
        data object Restart : Action
        /** Leave the channel silent. Not returned yet. */
        data object GiveUp : Action
    }

    data class Decision(
        val action: Action,
        /** Keep the failure as this phone's refusal of the method, for the car audio screen. */
        val rememberRefusal: Boolean,
    )

    /**
     * [method] ended as [ended]. [hadWorked]: its source has started in this session, on either
     * channel; always true for [CarAudioOut.Ended.DIED] (the capture that died had started), so it
     * only tells refusals apart. [forced]: the user forced a method. [restartsAllowed]: it may
     * still be started again.
     *
     * Every end is treated alike for now, whatever the last four say: the next method, and a
     * refusal remembered.
     */
    @Suppress("UNUSED_PARAMETER")
    fun decide(method: CaptureMethod, ended: CarAudioOut.Ended, hadWorked: Boolean, forced: Boolean, restartsAllowed: Boolean): Decision =
        Decision(Action.NextMethod(moveOther = method in CaptureOrder.FAILURE_MOVES_BOTH), rememberRefusal = true)
}
