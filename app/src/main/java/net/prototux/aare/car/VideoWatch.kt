package net.prototux.aare.car

/**
 * What the session does about a car screen that may be black, decided apart from the session so
 * it can be tested: asking again for the video focus the car didn't answer, and redrawing a
 * projected screen whose encoder went quiet. The session keeps the timers and does what is
 * returned.
 *
 * The focus part is for one thread (main). [frameAt] is for any thread. Times are from one
 * monotonic clock (ms).
 */
class VideoWatch(
    private val focusRetries: Int = 3,
    /** How long to wait for the car's answer, after the video's start and after each ask. */
    val focusRetryMs: Long = 3_000L,
    /** A projected screen with no new frame for longer than this gets redrawn. */
    private val stallMs: Long = 1_000L,
    /** How often to look for a stall, while there is a projection. */
    val stallCheckMs: Long = 500L,
) {
    sealed interface FocusAction {
        /** Nothing to do, and nothing more to wait for. */
        data object None : FocusAction

        /** Ask the car again (the [n]th time of [of]), then look again in [focusRetryMs]. */
        data class AskFocus(val n: Int, val of: Int) : FocusAction {
            val line: String get() = "video focus: no answer from the car, asking again ($n/$of)"
        }

        /** The car never answered: no more asking. The session may start the video anyway. */
        data object GaveUp : FocusAction {
            fun line(startedAnyway: Boolean): String =
                if (startedAnyway) "video focus: the car never answered, starting the video anyway"
                else "video focus: the car never answered"
        }
    }

    sealed interface StallAction {
        data object None : StallAction

        /** Redraw the car screen. [line] is for the log, at the first redraw of a stall only. */
        data class Redraw(val quietMs: Long, val first: Boolean) : StallAction {
            val line: String?
                get() = if (first) "video: no frame from the encoder for $quietMs ms; redrawing the car screen" else null
        }
    }

    private var focusAsks = 0
    private var gaveUp = false

    /** The video started (again): the asks count from zero. */
    fun onVideoStart() {
        focusAsks = 0
        gaveUp = false
    }

    /** [focusRetryMs] after the video's start or the last ask. [focusHeard]: the car said anything about the focus. */
    fun onFocusTick(focusHeard: Boolean): FocusAction {
        if (focusHeard || gaveUp) return FocusAction.None
        if (focusAsks >= focusRetries) {
            gaveUp = true
            return FocusAction.GaveUp
        }
        focusAsks++
        return FocusAction.AskFocus(focusAsks, focusRetries)
    }

    /** When the encoder last produced a frame, or when its silence started to count. */
    @Volatile private var lastFrameMs = 0L
    private var stalled = false

    /**
     * A frame came out of the encoder. Also where the count starts: the projection shown, or the
     * car's focus answer (the encoder is paused while the car shows its own screen). Any thread.
     */
    fun frameAt(nowMs: Long) { lastFrameMs = nowMs }

    /** Every [stallCheckMs]. [focused]: the car shows the projection. */
    fun onStallTick(nowMs: Long, focused: Boolean): StallAction {
        val quiet = nowMs - lastFrameMs
        if (focused && quiet > stallMs) {
            val first = !stalled
            stalled = true
            return StallAction.Redraw(quiet, first)
        }
        // A screen the car doesn't show keeps its stall: frames end it, not the focus going away.
        if (quiet <= stallMs) stalled = false
        return StallAction.None
    }
}
