package net.prototux.aare.audio

/**
 * Whether the session plans its capture again when what the phone offers, or a car audio setting,
 * changed during a drive: Shizuku started or allowed AARE, root was granted, the screen-capture
 * consent arrived, "Car audio" was switched on, another method was forced. Pure, so every case is
 * tested (CaptureReplanTest); CarSession carries the answer out.
 *
 * Only a silent media channel is started: a running stream is never swapped for a better method
 * mid-drive, and switching "Car audio" off doesn't stop one (that waits for the next connection).
 */
object CaptureReplan {
    data class Decision(
        /** Start the capture now, with what's best. */
        val plan: Boolean,
        /** Failed methods to try again: what they need arrived since they failed. */
        val clear: Set<CaptureMethod> = emptySet(),
        /** What changed, for the connection log; null without [plan]. */
        val what: String? = null,
    )

    private val NOTHING = Decision(plan = false)

    /**
     * [nothingPlaying]: the car's media channel is set up and nothing feeds it or is about to (no
     * capture, no waiting restart, not the video player). [envBefore] and [forcedBefore]: what the
     * phone offered and the forced method at the last call; [envNow] and [forcedNow]: the same now.
     * [failed]: the methods that failed in this session.
     *
     * A failed method stays excluded unless something it needs arrived since (Shizuku absent then
     * present): the same phone would refuse it the same way.
     */
    fun decide(closed: Boolean, nothingPlaying: Boolean, envBefore: CaptureOrder.Env, envNow: CaptureOrder.Env,
        carAudioOn: Boolean, forcedBefore: CaptureMethod?, forcedNow: CaptureMethod?, failed: Set<CaptureMethod>): Decision {
        if (closed || !carAudioOn || !nothingPlaying) return NOTHING
        val clear = failed.filterTo(HashSet()) { gained(envBefore, envNow, it) }
        if (CaptureOrder.best(envNow, failed - clear, forcedNow) == null) return Decision(plan = false, clear = clear)
        return Decision(plan = true, clear = clear, what = what(envBefore, envNow, forcedBefore, forcedNow))
    }

    /** What [method] records with: any one of them arriving makes it worth another try. */
    private fun means(env: CaptureOrder.Env, method: CaptureMethod): List<Boolean> = when (method) {
        CaptureMethod.AUDIO_POLICY -> listOf(env.privileged)
        CaptureMethod.ROOT_POLICY -> listOf(env.root)
        CaptureMethod.SHIZUKU_POLICY -> listOf(env.shizuku)
        CaptureMethod.SHIZUKU -> listOf(env.root, env.shizuku)
        CaptureMethod.PLAYBACK_CAPTURE -> listOf(env.playbackCapture)
    }

    private fun gained(before: CaptureOrder.Env, now: CaptureOrder.Env, method: CaptureMethod): Boolean =
        means(before, method).zip(means(now, method)).any { (was, isNow) -> !was && isNow }

    private fun what(before: CaptureOrder.Env, now: CaptureOrder.Env, forcedBefore: CaptureMethod?, forcedNow: CaptureMethod?): String = when {
        forcedBefore != forcedNow -> "the capture method was changed"
        !before.shizuku && now.shizuku -> "Shizuku is available now"
        !before.root && now.root -> "root is available now"
        !before.privileged && now.privileged -> "system audio routing is available now"
        !before.playbackCapture && now.playbackCapture -> "the screen-capture consent is there now"
        // Nothing the phone offers changed: the setting did.
        else -> "switched on"
    }
}
